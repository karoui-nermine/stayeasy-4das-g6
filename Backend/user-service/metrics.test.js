const test = require('node:test');
const assert = require('node:assert/strict');
const { EventEmitter } = require('node:events');
const { measure, render } = require('./metrics');
const openapi = require('./openapi.json');

const call = (path, statusCode) => {
  const res = Object.assign(new EventEmitter(), { statusCode });
  measure({ path, method: 'GET' }, res, () => {});
  res.emit('finish');
};

test('les requêtes sont comptées par code, sans celles de Prometheus', () => {
  call('/api/users/1', 200);
  call('/api/users/1', 200);
  call('/api/users/9', 404);
  call('/metrics', 200);
  assert.match(render(), /_count\{method="GET",status="200"\} 2\n/);
  assert.match(render(), /_count\{method="GET",status="404"\} 1\n/);
});

test('la documentation demande un jeton partout, sauf pour se connecter', () => {
  for (const [path, operations] of Object.entries(openapi.paths)) {
    for (const operation of Object.values(operations)) {
      assert.equal(Array.isArray(operation.security), path.startsWith('/api/auth/'), path);
    }
  }
});
