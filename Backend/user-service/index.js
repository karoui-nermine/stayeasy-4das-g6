const express = require('express');
const { timingSafeEqual } = require('node:crypto');
const { Pool } = require('pg');
const amqp = require('amqplib');
const { Eureka } = require('eureka-js-client');
const keycloak = require('./keycloak');
const { verifyPassword } = require('./password');
const metrics = require('./metrics');
const openapi = require('./openapi.json');

const PORT = 8087;
const HOST = process.env.EUREKA_INSTANCE_HOST || 'localhost';
const INTERNAL_API_TOKEN = process.env.INTERNAL_API_TOKEN || '';
const ROLES = ['VOYAGEUR_ETUDIANT', 'PROPRIETAIRE', 'EQUIPE_TECHNIQUE'];
const STATUTS = ['ACTIF', 'SUSPENDU', 'DESACTIVE'];
const pool = new Pool({ connectionString: process.env.DB_URL || 'postgresql://stayeasy:stayeasy@localhost:5432/user_db' });
// Une connexion PostgreSQL inactive coupée (veille du PC, redémarrage de la base) ne doit pas arrêter
// le service : le pool l'écarte et en ouvre une nouvelle à la prochaine requête.
pool.on('error', error => console.error('PostgreSQL : connexion inactive perdue :', error.message));
const app = express();
app.use(metrics.measure);
app.use(express.json({ limit: '16kb' }));

let channel = null;
const wrap = handler => (req, res) => handler(req, res).catch(error => {
  if (error instanceof keycloak.KeycloakUnavailable) {
    console.error(error.message);
    return res.status(503).json({ error: 'Keycloak ne répond pas. Démarrez-le (port 8180) puis réessayez.' });
  }
  if (error.code === '23505') return res.status(409).json({ error: 'Cette adresse e-mail est déjà utilisée.' });
  console.error('User-service request failed:', error);
  res.status(500).json({ error: 'Erreur interne du service utilisateur.' });
});

const one = async id => (await pool.query('SELECT * FROM users WHERE id=$1', [id])).rows[0];
/** Plusieurs écritures ensemble : tout est annulé si l'une échoue (par exemple dans Keycloak). */
async function transaction(work) {
  const client = await pool.connect();
  try {
    await client.query('BEGIN');
    const result = await work(client);
    await client.query('COMMIT');
    return result;
  } catch (error) {
    await client.query('ROLLBACK');
    throw error;
  } finally {
    client.release();
  }
}

const duplicateEmail = () => Object.assign(new Error('E-mail déjà utilisé dans Keycloak'), { code: '23505' });

const view = user => ({
  id: user.id,
  keycloakId: user.keycloak_id,
  nom: user.nom,
  prenom: user.prenom,
  email: user.email,
  telephone: user.telephone,
  role: user.role,
  statut: user.statut,
  dateInscription: user.date_inscription,
});
const hasRole = (auth, role) => auth?.roles?.includes(role) ?? false;
const ownsOrAdmin = (req, id) => req.auth?.service || req.auth?.sub === String(id) || hasRole(req.auth, 'ADMIN');

function safeEqual(left, right) {
  const a = Buffer.from(left);
  const b = Buffer.from(right);
  return a.length === b.length && timingSafeEqual(a, b);
}

async function authenticate(req, res, next) {
  const internalToken = req.get('X-Internal-Service-Token');
  if (INTERNAL_API_TOKEN && internalToken && safeEqual(internalToken, INTERNAL_API_TOKEN)) {
    req.auth = { service: true, roles: [] };
    return next();
  }

  const match = /^Bearer\s+(.+)$/i.exec(req.get('Authorization') || '');
  if (!match) return res.status(401).json({ error: 'Authentification requise.' });
  try {
    const claims = await keycloak.verifyToken(match[1]);
    req.auth = { sub: claims.sub, roles: keycloak.rolesOf(claims) };
  } catch (error) {
    if (error instanceof keycloak.KeycloakUnavailable) {
      return res.status(503).json({ error: 'Keycloak ne répond pas.' });
    }
    return res.status(401).json({ error: 'Jeton invalide ou expiré.' });
  }
  return next();
}

function requireAdmin(req, res, next) {
  if (hasRole(req.auth, 'ADMIN')) return next();
  return res.status(403).json({ error: 'Accès réservé à un administrateur.' });
}

function requireAdminOrService(req, res, next) {
  if (req.auth?.service || hasRole(req.auth, 'ADMIN')) return next();
  return res.status(403).json({ error: 'Accès réservé à un administrateur ou à un service interne.' });
}

function requireOwnerOrAdmin(req, res, next) {
  if (ownsOrAdmin(req, req.params.id)) return next();
  return res.status(403).json({ error: 'Accès interdit à ce profil.' });
}

function validEmail(value) {
  return typeof value === 'string' && value.length <= 254 && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value);
}

// RabbitMQ : si la connexion est coupée (veille du PC, redémarrage de RabbitMQ), le service
// ne s'arrête plus ; il se reconnecte tout seul toutes les 5 secondes.
let rabbitRetry = null;

function scheduleRabbitReconnect() {
  if (!rabbitRetry) rabbitRetry = setTimeout(connectRabbit, 5000);
}

async function connectRabbit() {
  rabbitRetry = null;
  let connection;
  try {
    connection = await amqp.connect(process.env.RABBIT_URL || 'amqp://guest:guest@localhost:5672');
    connection.on('error', error => console.error('RabbitMQ : connexion en erreur :', error.message));
    connection.on('close', () => {
      channel = null;
      console.warn('RabbitMQ : connexion fermée, nouvelle tentative dans 5 s');
      scheduleRabbitReconnect();
    });
    const newChannel = await connection.createChannel();
    newChannel.on('error', error => console.error('RabbitMQ : canal en erreur :', error.message));
    newChannel.on('close', () => {
      if (channel === newChannel) channel = null;
      connection.close().catch(() => {});
    });
    await newChannel.assertExchange('stayeasy.events', 'topic', { durable: true });
    channel = newChannel;
    console.log('RabbitMQ connecté');
  } catch (error) {
    console.error('RabbitMQ indisponible :', error.message);
    if (connection) connection.close().catch(() => {});
    scheduleRabbitReconnect();
  }
}

function publishRegistered(user) {
  if (!channel) {
    console.warn('user.registered event was not published because RabbitMQ is unavailable');
    return;
  }
  try {
    channel.publish(
      'stayeasy.events',
      'user.registered',
      Buffer.from(JSON.stringify({ userId: String(user.id), email: user.email, role: user.role })),
      { contentType: 'application/json' },
    );
  } catch (error) {
    console.error('Unable to publish user.registered event:', error);
  }
}

app.get('/health', (req, res) => res.json({ status: 'UP' }));
app.get('/metrics', (req, res) => res.type('text/plain').send(metrics.render()));
app.get('/v3/api-docs', (req, res) => res.json(openapi));

app.post('/api/auth/register', wrap(async (req, res) => {
  const body = req.body;
  const email = typeof body.email === 'string' ? body.email.trim().toLowerCase() : '';
  const password = typeof body.password === 'string' ? body.password : '';
  const nom = typeof body.nom === 'string' ? body.nom.trim() : '';
  const prenom = typeof body.prenom === 'string' ? body.prenom.trim() : '';
  const telephone = typeof body.telephone === 'string' ? body.telephone.trim() : '';
  // Rôle choisi dans « Créer un compte » : seulement un rôle de la liste ROLES (jamais ADMIN).
  const role = ROLES.includes(body.role) ? body.role : 'VOYAGEUR_ETUDIANT';

  if (!validEmail(email)) return res.status(400).json({ error: 'Adresse e-mail invalide.' });
  if (password.length < 10 || password.length > 128) {
    return res.status(400).json({ error: 'Le mot de passe doit contenir entre 10 et 128 caractères.' });
  }
  if (!nom || nom.length > 100 || !prenom || prenom.length > 100 || telephone.length > 30) {
    return res.status(400).json({ error: 'Vérifiez votre nom, prénom et numéro de téléphone.' });
  }

  // Le compte est créé dans la base ET dans Keycloak ; seul Keycloak connaît le mot de passe.
  let keycloakId = null;
  let user;
  try {
    user = await transaction(async client => {
      const inserted = (await client.query(
        `INSERT INTO users(nom,prenom,email,telephone,role,statut) VALUES($1,$2,$3,$4,$5,'ACTIF') RETURNING *`,
        [nom, prenom, email, telephone || null, role],
      )).rows[0];
      keycloakId = await keycloak.createUser(inserted, password);
      if (!keycloakId) throw duplicateEmail();
      return (await client.query('UPDATE users SET keycloak_id=$1 WHERE id=$2 RETURNING *', [keycloakId, inserted.id])).rows[0];
    });
  } catch (error) {
    if (keycloakId) await keycloak.deleteUser(keycloakId).catch(() => {});
    throw error;
  }
  publishRegistered(user);
  return res.status(201).json(session(await keycloak.passwordToken(email, password), user));
}));

const session = (token, user) => ({
  accessToken: token.access_token,
  tokenType: 'Bearer',
  expiresIn: token.expires_in,
  idToken: token.id_token,
  user: view(user),
});

const link = async (user, keycloakId) => (await pool.query(
  'UPDATE users SET keycloak_id=$1 WHERE id=$2 RETURNING *', [keycloakId, user.id],
)).rows[0];

app.post('/api/auth/login', wrap(async (req, res) => {
  const email = typeof req.body.email === 'string' ? req.body.email.trim().toLowerCase() : '';
  const password = typeof req.body.password === 'string' ? req.body.password : '';
  const refused = () => res.status(401).json({ error: 'Adresse e-mail ou mot de passe incorrect.' });
  if (!validEmail(email) || !password || password.length > 128) return refused();

  let user = (await pool.query('SELECT * FROM users WHERE lower(email)=lower($1) LIMIT 1', [email])).rows[0];
  if (user && user.statut !== 'ACTIF') return refused();
  let token = await keycloak.passwordToken(email, password);

  if (!token) {
    // Compte créé avant Keycloak : l'ancien mot de passe est vérifié une dernière fois, puis confié à Keycloak.
    if (!user || user.keycloak_id || !await verifyPassword(password, user.password_hash)) return refused();
    let keycloakId = await keycloak.createUser(user, password);
    if (!keycloakId) {
      keycloakId = await keycloak.findIdByEmail(email);
      if (!keycloakId) return refused();
      await keycloak.setPassword(keycloakId, password);
      await keycloak.setRole(keycloakId, user.role);
      await keycloak.linkUser(keycloakId, user.id);
    }
    user = await link(user, keycloakId);
    token = await keycloak.passwordToken(email, password);
    if (!token) return refused();
    return res.json(session(token, user));
  }

  return openSession(res, token, user, email, () => keycloak.passwordToken(email, password));
}));

/** Relie le compte Keycloak à la base StayEasy, puis renvoie le jeton au site. */
async function openSession(res, token, user, email, renew) {
  const claims = await keycloak.verifyToken(token.access_token);
  // Keycloak décide du rôle : la base suit ce qui est attribué dans sa console.
  const role = keycloak.APP_ROLES.find(name => keycloak.rolesOf(claims).includes(name));
  if (!role) return res.status(403).json({ error: 'Aucun rôle StayEasy ne vous est attribué dans Keycloak.' });

  if (!user || !user.keycloak_id) {
    // Compte créé à la main dans la console Keycloak : on lui donne un numéro StayEasy.
    const keycloakId = await keycloak.findIdByEmail(email);
    user ??= (await pool.query(
      `INSERT INTO users(nom,prenom,email,role,statut) VALUES($1,$2,$3,$4,'ACTIF') RETURNING *`,
      [claims.family_name ?? '', claims.given_name ?? '', email, role],
    )).rows[0];
    await keycloak.linkUser(keycloakId, user.id);
    user = await link(user, keycloakId);
    token = await renew();
  }
  if (user.role !== role) {
    user = (await pool.query('UPDATE users SET role=$1 WHERE id=$2 RETURNING *', [role, user.id])).rows[0];
  }
  return res.json(session(token, user));
}

// Connexion par la page de Keycloak (http://localhost:8180) : le site envoie le code reçu dans l'adresse de retour.
app.post('/api/auth/keycloak', wrap(async (req, res) => {
  const { code, redirectUri, codeVerifier } = req.body;
  if (![code, redirectUri, codeVerifier].every(value => typeof value === 'string' && value && value.length <= 2048)) {
    return res.status(400).json({ error: 'Réponse de Keycloak incomplète.' });
  }
  const token = await keycloak.codeToken(code, redirectUri, codeVerifier);
  if (!token) return res.status(401).json({ error: 'Connexion Keycloak expirée. Recommencez.' });
  const email = (await keycloak.verifyToken(token.access_token)).email?.toLowerCase();
  if (!email) return res.status(403).json({ error: 'Ce compte Keycloak n’a pas d’adresse e-mail.' });
  const user = (await pool.query('SELECT * FROM users WHERE lower(email)=lower($1) LIMIT 1', [email])).rows[0];
  if (user && user.statut !== 'ACTIF') return res.status(403).json({ error: 'Ce compte est suspendu.' });
  return openSession(res, token, user, email, async () => ({ ...token, ...await keycloak.refreshToken(token) }));
}));

app.use('/api/users', authenticate);

app.get('/api/users/me', wrap(async (req, res) => {
  if (req.auth.service) return res.status(403).json({ error: 'Un compte utilisateur est requis.' });
  const user = await one(req.auth.sub);
  return user ? res.json(view(user)) : res.status(404).json({ error: 'Utilisateur introuvable.' });
}));

app.post('/api/users', requireAdmin, wrap(async (req, res) => {
  const body = req.body;
  if (!body.keycloakId || !validEmail(body.email) || !ROLES.includes(body.role)) {
    return res.status(400).json({ error: 'Données invalides.' });
  }
  const result = await pool.query(
    `INSERT INTO users(keycloak_id,nom,prenom,email,telephone,role)
     VALUES($1,$2,$3,$4,$5,$6) RETURNING *`,
    [body.keycloakId, body.nom ?? '', body.prenom ?? '', body.email.toLowerCase(), body.telephone ?? null, body.role],
  );
  return res.status(201).json(view(result.rows[0]));
}));

app.get('/api/users/keycloak/:kid', requireAdminOrService, wrap(async (req, res) => {
  const result = await pool.query('SELECT * FROM users WHERE keycloak_id=$1', [req.params.kid]);
  return result.rows[0] ? res.json(view(result.rows[0])) : res.sendStatus(404);
}));

// Techniciens à qui confier une intervention (page Maintenance) : seulement l'id et le nom, jamais l'e-mail.
app.get('/api/users/technicians', wrap(async (req, res) => {
  const allowed = req.auth.service || ['ADMIN', 'PROPRIETAIRE', 'EQUIPE_TECHNIQUE'].some(role => hasRole(req.auth, role));
  if (!allowed) return res.status(403).json({ error: 'Accès réservé à la gestion de la maintenance.' });
  const result = await pool.query(
    "SELECT id, nom, prenom FROM users WHERE role='EQUIPE_TECHNIQUE' AND statut='ACTIF' ORDER BY prenom, nom, id",
  );
  return res.json(result.rows.map(user => ({ id: String(user.id), nom: user.nom, prenom: user.prenom })));
}));

app.get('/api/users/:id', requireOwnerOrAdmin, wrap(async (req, res) => {
  const user = await one(req.params.id);
  return user ? res.json(view(user)) : res.sendStatus(404);
}));

app.put('/api/users/:id', requireOwnerOrAdmin, wrap(async (req, res) => {
  const user = await one(req.params.id);
  if (!user) return res.sendStatus(404);
  const body = req.body;
  if (body.email !== undefined && !validEmail(body.email)) {
    return res.status(400).json({ error: 'Adresse e-mail invalide.' });
  }
  if (body.role !== undefined && (!hasRole(req.auth, 'ADMIN') || !ROLES.includes(body.role))) {
    return res.status(403).json({ error: 'Seul un administrateur peut modifier le rôle.' });
  }
  const updated = await transaction(async client => {
    const saved = (await client.query(
      `UPDATE users SET nom=$1,prenom=$2,email=$3,telephone=$4,role=$5
       WHERE id=$6 RETURNING *`,
      [
        body.nom ?? user.nom,
        body.prenom ?? user.prenom,
        body.email?.trim().toLowerCase() ?? user.email,
        body.telephone ?? user.telephone,
        body.role ?? user.role,
        user.id,
      ],
    )).rows[0];
    if (saved.keycloak_id && !await keycloak.updateUser(saved)) throw duplicateEmail();
    return saved;
  });
  return res.json(view(updated));
}));

app.get('/api/users/:id/profil', requireOwnerOrAdmin, wrap(async (req, res) => {
  const user = await one(req.params.id);
  return user
    ? res.json({ ...view(user), profilVoyageur: user.profil_voyageur, profilProprietaire: user.profil_proprietaire })
    : res.sendStatus(404);
}));

for (const [route, column] of [
  ['profil-voyageur', 'profil_voyageur'],
  ['profil-proprietaire', 'profil_proprietaire'],
]) {
  app.put(`/api/users/:id/${route}`, requireOwnerOrAdmin, wrap(async (req, res) => {
    if (!req.body || typeof req.body !== 'object' || Array.isArray(req.body)) return res.sendStatus(400);
    const result = await pool.query(
      `UPDATE users SET ${column}=$1 WHERE id=$2 RETURNING ${column}`,
      [req.body, req.params.id],
    );
    return result.rowCount ? res.json(result.rows[0][column]) : res.sendStatus(404);
  }));
}

app.put('/api/users/:id/statut', requireAdmin, wrap(async (req, res) => {
  if (!STATUTS.includes(req.body.statut)) return res.status(400).json({ error: 'Statut invalide.' });
  const updated = await transaction(async client => {
    const saved = (await client.query(
      'UPDATE users SET statut=$1 WHERE id=$2 RETURNING *',
      [req.body.statut, req.params.id],
    )).rows[0];
    // Un compte suspendu est aussi désactivé dans Keycloak : il ne peut plus obtenir de jeton.
    if (saved?.keycloak_id) await keycloak.updateUser(saved);
    return saved;
  });
  return updated ? res.json(view(updated)) : res.sendStatus(404);
}));

async function start() {
  await pool.query(`
    CREATE TABLE IF NOT EXISTS users(
      id SERIAL PRIMARY KEY,
      keycloak_id TEXT UNIQUE,
      password_hash TEXT,
      nom TEXT,
      prenom TEXT,
      email TEXT,
      telephone TEXT,
      role TEXT NOT NULL,
      statut TEXT DEFAULT 'ACTIF',
      date_inscription TIMESTAMP DEFAULT now(),
      profil_voyageur JSONB,
      profil_proprietaire JSONB
    )
  `);
  await pool.query('ALTER TABLE users ALTER COLUMN keycloak_id DROP NOT NULL');
  await pool.query('ALTER TABLE users ADD COLUMN IF NOT EXISTS password_hash TEXT');
  await pool.query('CREATE UNIQUE INDEX IF NOT EXISTS users_email_unique ON users(lower(email)) WHERE email IS NOT NULL');

  await connectRabbit();

  app.listen(PORT, () => console.log(`USER sur ${PORT}`));
  new Eureka({
    instance: {
      app: 'USER',
      instanceId: `user:${HOST}:${PORT}`,
      hostName: HOST,
      ipAddr: HOST,
      port: { $: PORT, '@enabled': true },
      vipAddress: 'user',
      statusPageUrl: `http://${HOST}:${PORT}/health`,
      healthCheckUrl: `http://${HOST}:${PORT}/health`,
      dataCenterInfo: {
        '@class': 'com.netflix.appinfo.InstanceInfo$DefaultDataCenterInfo',
        name: 'MyOwn',
      },
    },
    eureka: { host: process.env.EUREKA_HOST || 'localhost', port: 8761, servicePath: '/eureka/apps/',
      maxRetries: 20, requestRetryDelay: 500 }, // Eureka démarre parfois après nous : on réessaie pendant environ 100 secondes
  }).start();
}

start().catch(error => {
  console.error('Unable to start user-service:', error);
  process.exitCode = 1;
});
