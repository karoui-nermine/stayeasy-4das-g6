const express = require('express');
const { timingSafeEqual } = require('node:crypto');
const { Pool } = require('pg');
const amqp = require('amqplib');
const { Eureka } = require('eureka-js-client');
const {
  TOKEN_TTL_SECONDS,
  hashPassword,
  signAccessToken,
  verifyAccessToken,
  verifyPassword,
} = require('./auth');

const PORT = 8087;
const HOST = process.env.EUREKA_INSTANCE_HOST || 'localhost';
const JWT_SECRET = process.env.JWT_SECRET;
const INTERNAL_API_TOKEN = process.env.INTERNAL_API_TOKEN || '';
const ROLES = ['VOYAGEUR_ETUDIANT', 'PROPRIETAIRE', 'EQUIPE_TECHNIQUE'];
const STATUTS = ['ACTIF', 'SUSPENDU', 'DESACTIVE'];
const pool = new Pool({ connectionString: process.env.DB_URL || 'postgresql://stayeasy:stayeasy@localhost:5432/user_db' });
// Une connexion PostgreSQL inactive coupée (veille du PC, redémarrage de la base) ne doit pas arrêter
// le service : le pool l'écarte et en ouvre une nouvelle à la prochaine requête.
pool.on('error', error => console.error('PostgreSQL : connexion inactive perdue :', error.message));
const app = express();
app.use(express.json({ limit: '16kb' }));

let channel = null;
const wrap = handler => (req, res) => handler(req, res).catch(error => {
  if (error.code === '23505') return res.status(409).json({ error: 'Cette adresse e-mail est déjà utilisée.' });
  console.error('User-service request failed:', error);
  res.status(500).json({ error: 'Erreur interne du service utilisateur.' });
});

const one = async id => (await pool.query('SELECT * FROM users WHERE id=$1', [id])).rows[0];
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

function authenticate(req, res, next) {
  const internalToken = req.get('X-Internal-Service-Token');
  if (INTERNAL_API_TOKEN && internalToken && safeEqual(internalToken, INTERNAL_API_TOKEN)) {
    req.auth = { service: true, roles: [] };
    return next();
  }

  const match = /^Bearer\s+(.+)$/i.exec(req.get('Authorization') || '');
  if (!match) return res.status(401).json({ error: 'Authentification requise.' });
  try {
    req.auth = verifyAccessToken(match[1], JWT_SECRET);
    return next();
  } catch {
    return res.status(401).json({ error: 'Jeton invalide ou expiré.' });
  }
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

  const passwordHash = await hashPassword(password);
  const result = await pool.query(
    `INSERT INTO users(keycloak_id,password_hash,nom,prenom,email,telephone,role,statut)
     VALUES(NULL,$1,$2,$3,$4,$5,$6,'ACTIF') RETURNING *`,
    [passwordHash, nom, prenom, email, telephone || null, role],
  );
  const user = result.rows[0];
  publishRegistered(user);
  return res.status(201).json({
    accessToken: signAccessToken(user, JWT_SECRET),
    tokenType: 'Bearer',
    expiresIn: TOKEN_TTL_SECONDS,
    user: view(user),
  });
}));

app.post('/api/auth/login', wrap(async (req, res) => {
  const email = typeof req.body.email === 'string' ? req.body.email.trim().toLowerCase() : '';
  const password = typeof req.body.password === 'string' ? req.body.password : '';
  if (!validEmail(email) || password.length > 128) {
    return res.status(401).json({ error: 'Adresse e-mail ou mot de passe incorrect.' });
  }

  const result = await pool.query('SELECT * FROM users WHERE lower(email)=lower($1) LIMIT 1', [email]);
  const user = result.rows[0];
  const passwordHash = user?.password_hash;
  if (!passwordHash || !await verifyPassword(password, passwordHash) || user.statut !== 'ACTIF') {
    return res.status(401).json({ error: 'Adresse e-mail ou mot de passe incorrect.' });
  }

  return res.json({
    accessToken: signAccessToken(user, JWT_SECRET),
    tokenType: 'Bearer',
    expiresIn: TOKEN_TTL_SECONDS,
    user: view(user),
  });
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
  const result = await pool.query(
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
  );
  return res.json(view(result.rows[0]));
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
  const result = await pool.query(
    'UPDATE users SET statut=$1 WHERE id=$2 RETURNING *',
    [req.body.statut, req.params.id],
  );
  return result.rowCount ? res.json(view(result.rows[0])) : res.sendStatus(404);
}));

async function start() {
  if (typeof JWT_SECRET !== 'string' || Buffer.byteLength(JWT_SECRET, 'utf8') < 32) {
    throw new Error('Configurez JWT_SECRET avec au moins 32 octets.');
  }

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
    eureka: { host: process.env.EUREKA_HOST || 'localhost', port: 8761, servicePath: '/eureka/apps/' },
  }).start();
}

start().catch(error => {
  console.error('Unable to start user-service:', error);
  process.exitCode = 1;
});
