const test = require('node:test');
const assert = require('node:assert/strict');
const {
  hashPassword,
  signAccessToken,
  verifyAccessToken,
  verifyPassword,
} = require('./auth');

const secret = 'stayeasy-test-secret-that-is-long-enough';

test('password hashes verify without storing the original password', async () => {
  const password = 'correct horse battery staple';
  const hash = await hashPassword(password);

  assert.notEqual(hash, password);
  assert.equal(await verifyPassword(password, hash), true);
  assert.equal(await verifyPassword('wrong password', hash), false);
});

test('access tokens are signed and expire', () => {
  const issuedAt = 1_800_000_000;
  const token = signAccessToken(
    { id: 12, email: 'user@example.com', prenom: 'Ada', nom: 'Lovelace', role: 'VOYAGEUR_ETUDIANT' },
    secret,
    issuedAt,
  );
  const claims = verifyAccessToken(token, secret, issuedAt + 1);

  assert.equal(claims.sub, '12');
  assert.equal(claims.email, 'user@example.com');
  assert.deepEqual(claims.realm_access.roles, ['VOYAGEUR_ETUDIANT']);
  assert.throws(() => verifyAccessToken(token, 'another-test-secret-that-is-long-enough', issuedAt + 1));
  assert.throws(() => verifyAccessToken(token, secret, issuedAt + 3600));
});
