const {
  createHmac,
  randomBytes,
  scrypt: scryptCallback,
  timingSafeEqual,
} = require('node:crypto');
const { promisify } = require('node:util');

const scrypt = promisify(scryptCallback);
const TOKEN_ISSUER = 'stayeasy-user-service';
const TOKEN_AUDIENCE = 'stayeasy-api';
const TOKEN_TTL_SECONDS = 60 * 60;
const PASSWORD_HASH_BYTES = 64;

function requiredSecret(secret) {
  if (typeof secret !== 'string' || Buffer.byteLength(secret, 'utf8') < 32) {
    throw new Error('JWT_SECRET doit contenir au moins 32 octets.');
  }
  return secret;
}

async function hashPassword(password) {
  const salt = randomBytes(16);
  const derivedKey = await scrypt(password, salt, PASSWORD_HASH_BYTES);
  return `scrypt$${salt.toString('base64url')}$${derivedKey.toString('base64url')}`;
}

async function verifyPassword(password, encodedHash) {
  const [algorithm, saltText, hashText, extra] = String(encodedHash ?? '').split('$');
  if (algorithm !== 'scrypt' || !saltText || !hashText || extra !== undefined) return false;

  try {
    const salt = Buffer.from(saltText, 'base64url');
    const expected = Buffer.from(hashText, 'base64url');
    if (salt.length !== 16 || expected.length !== PASSWORD_HASH_BYTES) return false;
    const actual = await scrypt(password, salt, expected.length);
    return timingSafeEqual(actual, expected);
  } catch {
    return false;
  }
}

function signAccessToken(user, secret, nowSeconds = Math.floor(Date.now() / 1000)) {
  const key = requiredSecret(secret);
  const header = { alg: 'HS256', typ: 'JWT' };
  const payload = {
    iss: TOKEN_ISSUER,
    aud: TOKEN_AUDIENCE,
    sub: String(user.id),
    preferred_username: user.email,
    email: user.email,
    given_name: user.prenom ?? '',
    family_name: user.nom ?? '',
    realm_access: { roles: [user.role] },
    iat: nowSeconds,
    exp: nowSeconds + TOKEN_TTL_SECONDS,
  };
  const encoded = `${encode(header)}.${encode(payload)}`;
  const signature = createHmac('sha256', key).update(encoded).digest('base64url');
  return `${encoded}.${signature}`;
}

function verifyAccessToken(token, secret, nowSeconds = Math.floor(Date.now() / 1000)) {
  const key = requiredSecret(secret);
  const parts = String(token ?? '').split('.');
  if (parts.length !== 3) throw new Error('Jeton invalide.');

  const unsigned = `${parts[0]}.${parts[1]}`;
  const expected = createHmac('sha256', key).update(unsigned).digest();
  const supplied = Buffer.from(parts[2], 'base64url');
  if (supplied.length !== expected.length || !timingSafeEqual(supplied, expected)) {
    throw new Error('Signature invalide.');
  }

  const header = decode(parts[0]);
  const claims = decode(parts[1]);
  if (header.alg !== 'HS256' || header.typ !== 'JWT') throw new Error('Algorithme invalide.');
  if (claims.iss !== TOKEN_ISSUER || claims.aud !== TOKEN_AUDIENCE) throw new Error('Émetteur invalide.');
  if (!Number.isInteger(claims.exp) || claims.exp <= nowSeconds) throw new Error('Jeton expiré.');
  if (typeof claims.sub !== 'string' || !claims.sub) throw new Error('Sujet invalide.');
  return claims;
}

function encode(value) {
  return Buffer.from(JSON.stringify(value)).toString('base64url');
}

function decode(value) {
  return JSON.parse(Buffer.from(value, 'base64url').toString('utf8'));
}

module.exports = {
  TOKEN_AUDIENCE,
  TOKEN_ISSUER,
  TOKEN_TTL_SECONDS,
  hashPassword,
  signAccessToken,
  verifyAccessToken,
  verifyPassword,
};
