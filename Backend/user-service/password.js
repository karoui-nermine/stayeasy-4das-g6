const { randomBytes, scrypt: scryptCallback, timingSafeEqual } = require('node:crypto');
const { promisify } = require('node:util');

// Anciens mots de passe (avant Keycloak). Ils servent une dernière fois : à la première connexion,
// le compte est créé dans Keycloak et c'est Keycloak qui garde le mot de passe ensuite.
const scrypt = promisify(scryptCallback);
const PASSWORD_HASH_BYTES = 64;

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

module.exports = { hashPassword, verifyPassword };
