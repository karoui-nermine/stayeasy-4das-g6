const test = require('node:test');
const assert = require('node:assert/strict');
const { generateKeyPairSync, sign } = require('node:crypto');
const { checkToken, rolesOf } = require('./keycloak');
const { hashPassword, verifyPassword } = require('./password');

const ISSUER = 'http://localhost:8180/realms/stayeasy';
const { publicKey, privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
const other = generateKeyPairSync('rsa', { modulusLength: 2048 });
const part = value => Buffer.from(JSON.stringify(value)).toString('base64url');

function token(claims = {}, key = privateKey, alg = 'RS256') {
  const body = `${part({ alg, typ: 'JWT' })}.${part({
    iss: ISSUER, aud: ['stayeasy-api', 'account'], sub: '12', exp: 2_000,
    resource_access: { apiGateway: { roles: ['PROPRIETAIRE'] } }, ...claims,
  })}`;
  return `${body}.${sign('RSA-SHA256', Buffer.from(body), key).toString('base64url')}`;
}

test('un jeton Keycloak valide donne l\'identifiant et les rôles du client apiGateway', () => {
  const claims = checkToken(token(), publicKey, ISSUER, 1_000);
  assert.equal(claims.sub, '12');
  assert.deepEqual(rolesOf(claims), ['PROPRIETAIRE']);
  assert.deepEqual(rolesOf({ realm_access: { roles: ['ADMIN'] } }), []);
});

test('un jeton falsifié, expiré ou destiné à une autre application est refusé', () => {
  const refuse = (value, now = 1_000) => assert.throws(() => checkToken(value, publicKey, ISSUER, now));
  refuse(token({}, other.privateKey));
  refuse(token(), 2_000);
  refuse(token({ iss: 'http://autre' }));
  refuse(token({ aud: 'account' }));
  refuse(token({}, privateKey, 'none'));
  const [header, , signature] = token().split('.');
  refuse(`${header}.${part({ iss: ISSUER, aud: 'stayeasy-api', sub: '1', exp: 2_000 })}.${signature}`);
});

test('les anciens mots de passe restent vérifiables pour la première connexion', async () => {
  const hash = await hashPassword('un ancien mot de passe');
  assert.equal(await verifyPassword('un ancien mot de passe', hash), true);
  assert.equal(await verifyPassword('un autre', hash), false);
});

test('un jeton de service refusé (Keycloak réinstallé) est redemandé une fois', async t => {
  const { findIdByEmail } = require('./keycloak');
  let tokens = 0;
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url.endsWith('/token')) return Response.json({ access_token: `jeton-${++tokens}`, expires_in: 3600 });
    return options.headers.Authorization === 'Bearer jeton-2'
      ? Response.json([{ id: 'abc' }])
      : new Response('', { status: 401 });
  });
  assert.equal(await findIdByEmail('a@test.tn'), 'abc');
  assert.equal(tokens, 2);
});
