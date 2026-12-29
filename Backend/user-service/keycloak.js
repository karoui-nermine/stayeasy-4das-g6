const { createPublicKey, verify } = require('node:crypto');

// Keycloak (cours « Sécurisation avec Keycloak ») : realm stayeasy, client apiGateway.
// Il garde les mots de passe et les rôles, et signe les jetons. Ce service lui délègue la connexion.
const BASE = (process.env.KEYCLOAK_URL || 'http://localhost:8180').replace(/\/$/, '');
const REALM = 'stayeasy';
const ISSUER = process.env.KEYCLOAK_ISSUER || `${BASE}/realms/${REALM}`;
const OIDC = `${BASE}/realms/${REALM}/protocol/openid-connect`;
const ADMIN = `${BASE}/admin/realms/${REALM}`;
const CLIENT_ID = 'apiGateway';
const AUDIENCE = 'stayeasy-api';
// Valeurs par défaut pour le développement local uniquement (les mêmes que dans stayeasy-realm.json).
const CLIENT_SECRET = process.env.KEYCLOAK_CLIENT_SECRET || 'stayeasy-gateway-local-secret-change-me';
const ADMIN_CLIENT_SECRET = process.env.KEYCLOAK_ADMIN_CLIENT_SECRET || 'stayeasy-user-service-local-secret-change-me';
const APP_ROLES = ['VOYAGEUR_ETUDIANT', 'PROPRIETAIRE', 'EQUIPE_TECHNIQUE', 'ADMIN'];

class KeycloakUnavailable extends Error {}

async function call(url, options = {}) {
  try {
    return await fetch(url, { ...options, signal: AbortSignal.timeout(8000) });
  } catch (error) {
    throw new KeycloakUnavailable(`Keycloak ne répond pas (${BASE}) : ${error.message}`);
  }
}

const form = values => ({
  method: 'POST',
  headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
  body: new URLSearchParams(values),
});

/** grant_type=password : renvoie la réponse de Keycloak, ou null si l'identifiant ou le mot de passe est faux. */
async function passwordToken(username, password) {
  const response = await call(`${OIDC}/token`, form({
    grant_type: 'password', client_id: CLIENT_ID, client_secret: CLIENT_SECRET, username, password,
  }));
  const body = await response.json().catch(() => ({}));
  if (response.ok) return body;
  if (body.error === 'invalid_grant') return null;
  throw new KeycloakUnavailable(`Keycloak refuse le client ${CLIENT_ID} : ${response.status} ${body.error ?? ''}`);
}

/** Standard flow : échange le code reçu après la page de connexion de Keycloak. Null si le code est faux ou expiré. */
async function codeToken(code, redirectUri, codeVerifier) {
  const response = await call(`${OIDC}/token`, form({
    grant_type: 'authorization_code', client_id: CLIENT_ID, client_secret: CLIENT_SECRET,
    code, redirect_uri: redirectUri, code_verifier: codeVerifier, scope: 'openid',
  }));
  return response.ok ? response.json() : null;
}

/** Nouveau jeton de la même session : il contient les derniers rôles et le dernier numéro StayEasy. */
async function refreshToken(token) {
  const response = await call(`${OIDC}/token`, form({
    grant_type: 'refresh_token', client_id: CLIENT_ID, client_secret: CLIENT_SECRET, refresh_token: token.refresh_token,
  }));
  if (!response.ok) throw new Error(`Keycloak refuse de renouveler le jeton : ${response.status}`);
  return response.json();
}

// ---------- Vérification du jeton (signature RS256 avec les clés publiques JWKS) ----------
let keys = new Map();
let keysReadAt = 0;

async function publicKey(kid) {
  // Relit les clés si le « kid » est inconnu, au plus une fois toutes les 10 secondes.
  if (!keys.has(kid) && Date.now() - keysReadAt > 10_000) {
    const response = await call(`${OIDC}/certs`);
    if (!response.ok) throw new KeycloakUnavailable(`Clés Keycloak illisibles : ${response.status}`);
    const jwks = await response.json();
    keys = new Map(jwks.keys.filter(k => k.use === 'sig' && k.kty === 'RSA')
      .map(k => [k.kid, createPublicKey({ key: k, format: 'jwk' })]));
    keysReadAt = Date.now();
  }
  return keys.get(kid);
}

const decode = part => JSON.parse(Buffer.from(part, 'base64url').toString('utf8'));

function checkToken(token, key, issuer = ISSUER, nowSeconds = Date.now() / 1000) {
  const [header, payload, signature, extra] = String(token ?? '').split('.');
  if (!signature || extra !== undefined) throw new Error('Jeton invalide.');
  if (decode(header).alg !== 'RS256' || !key) throw new Error('Algorithme ou clé invalide.');
  if (!verify('RSA-SHA256', Buffer.from(`${header}.${payload}`), key, Buffer.from(signature, 'base64url'))) {
    throw new Error('Signature invalide.');
  }
  const claims = decode(payload);
  if (claims.iss !== issuer) throw new Error('Émetteur invalide.');
  if (![claims.aud].flat().includes(AUDIENCE)) throw new Error('Audience invalide.');
  if (typeof claims.exp !== 'number' || claims.exp <= nowSeconds) throw new Error('Jeton expiré.');
  if (typeof claims.sub !== 'string' || !claims.sub) throw new Error('Sujet invalide.');
  return claims;
}

async function verifyToken(token) {
  const header = decode(String(token ?? '').split('.')[0]);
  return checkToken(token, await publicKey(header.kid));
}

/** resource_access → apiGateway → roles, comme dans le cours. */
const rolesOf = claims => claims?.resource_access?.[CLIENT_ID]?.roles ?? [];

// ---------- Gestion des comptes (compte de service du client user-service) ----------
let adminToken = null;
let adminTokenUntil = 0;
let clientUuid = null;

async function admin(method, path, body, retry = true) {
  if (!adminToken || Date.now() > adminTokenUntil) {
    const response = await call(`${OIDC}/token`, form({
      grant_type: 'client_credentials', client_id: 'user-service', client_secret: ADMIN_CLIENT_SECRET,
    }));
    if (!response.ok) throw new KeycloakUnavailable(`Keycloak refuse le client user-service : ${response.status}`);
    const result = await response.json();
    adminToken = result.access_token;
    adminTokenUntil = Date.now() + (result.expires_in - 30) * 1000;
  }
  const response = await call(ADMIN + path, {
    method,
    headers: { Authorization: `Bearer ${adminToken}`, 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (response.status === 401 && retry) {
    // Keycloak a été réinstallé ou réimporté : l'ancien jeton et l'ancien identifiant du client ne valent plus rien.
    adminToken = null;
    clientUuid = null;
    return admin(method, path, body, false);
  }
  if (!response.ok && response.status !== 409) {
    throw new Error(`Keycloak ${method} ${path.split('?')[0]} : ${response.status}`);
  }
  return response;
}

const adminJson = async path => (await admin('GET', path)).json();

async function setRole(keycloakId, role) {
  clientUuid ??= (await adminJson(`/clients?clientId=${CLIENT_ID}`))[0].id;
  const path = `/users/${keycloakId}/role-mappings/clients/${clientUuid}`;
  const current = (await adminJson(path)).filter(r => APP_ROLES.includes(r.name));
  const extra = current.filter(r => r.name !== role);
  if (extra.length) await admin('DELETE', path, extra);
  if (!current.some(r => r.name === role)) {
    await admin('POST', path, [await adminJson(`/clients/${clientUuid}/roles/${role}`)]);
  }
}

const profile = user => ({
  username: user.email,
  email: user.email,
  firstName: user.prenom ?? '',
  lastName: user.nom ?? '',
  enabled: user.statut === 'ACTIF',
});

async function findIdByEmail(email) {
  return (await adminJson(`/users?exact=true&email=${encodeURIComponent(email)}`))[0]?.id ?? null;
}

/** Crée le compte dans Keycloak et renvoie son identifiant, ou null si l'e-mail y existe déjà. */
async function createUser(user, password) {
  const response = await admin('POST', '/users', {
    ...profile(user),
    emailVerified: false,
    attributes: { stayeasy_id: [String(user.id)] },
    credentials: [{ type: 'password', value: password, temporary: false }],
  });
  if (response.status === 409) return null;
  const id = response.headers.get('location').split('/').pop();
  try {
    await setRole(id, user.role);
  } catch (error) {
    await deleteUser(id);
    throw error;
  }
  return id;
}

async function setPassword(keycloakId, password) {
  await admin('PUT', `/users/${keycloakId}/reset-password`, { type: 'password', value: password, temporary: false });
}

/** Relie le compte Keycloak au compte StayEasy : son numéro devient le « sub » des prochains jetons. */
async function linkUser(keycloakId, userId) {
  const current = await adminJson(`/users/${keycloakId}`);
  await admin('PUT', `/users/${keycloakId}`, {
    ...current, attributes: { ...current.attributes, stayeasy_id: [String(userId)] },
  });
}

/** Recopie dans Keycloak un profil, un statut ou un rôle modifié. Faux si l'e-mail y est déjà pris. */
async function updateUser(user) {
  const current = await adminJson(`/users/${user.keycloak_id}`);
  // Keycloak interdit de changer le nom d'utilisateur d'un compte existant ; l'e-mail suffit pour se connecter.
  const response = await admin('PUT', `/users/${user.keycloak_id}`, { ...current, ...profile(user), username: current.username });
  if (response.status === 409) return false;
  await setRole(user.keycloak_id, user.role);
  return true;
}

const deleteUser = keycloakId => admin('DELETE', `/users/${keycloakId}`);

module.exports = {
  APP_ROLES, KeycloakUnavailable, checkToken, codeToken, createUser, deleteUser, findIdByEmail, linkUser,
  passwordToken, refreshToken, rolesOf, setPassword, setRole, updateUser, verifyToken,
};
