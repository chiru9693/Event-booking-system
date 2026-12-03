import test from 'node:test';
import assert from 'node:assert/strict';

// Minimal localStorage mock for Node test environment
const store = new Map();
globalThis.localStorage = {
  getItem: (k) => (store.has(k) ? store.get(k) : null),
  setItem: (k, v) => store.set(k, String(v)),
  removeItem: (k) => store.delete(k),
  clear: () => store.clear(),
};

const { api, getStoredAuth, setStoredAuth, clearStoredAuth } = await import('../src/api.js');

test('auth storage helpers round-trip and clear cleanly', () => {
  localStorage.clear();
  assert.equal(getStoredAuth(), null);

  const auth = { token: 'jwt-123', user: { id: 1, name: 'Ada', email: 'ada@example.com' } };
  setStoredAuth(auth);
  assert.deepEqual(getStoredAuth(), auth);

  clearStoredAuth();
  assert.equal(getStoredAuth(), null);
});

test('api.confirmHold sends Authorization and Idempotency-Key headers', async () => {
  let capturedUrl = null;
  let capturedOpts = null;

  globalThis.fetch = async (url, opts) => {
    capturedUrl = url;
    capturedOpts = opts;
    return {
      ok: true,
      status: 200,
      text: async () => JSON.stringify({ id: 42, holdId: 7, status: 'CONFIRMED', idempotencyKey: 'idem-abc' }),
    };
  };

  const res = await api.confirmHold('my-jwt', 7, 'idem-abc');
  assert.equal(capturedUrl, '/api/holds/7/confirm');
  assert.equal(capturedOpts.method, 'POST');
  assert.equal(capturedOpts.headers.Authorization, 'Bearer my-jwt');
  assert.equal(capturedOpts.headers['Idempotency-Key'], 'idem-abc');
  assert.equal(res.id, 42);
});

test('api throws structured error with status and code on non-2xx responses', async () => {
  globalThis.fetch = async () => ({
    ok: false,
    status: 403,
    text: async () => JSON.stringify({ code: 'FORBIDDEN', message: 'You can only confirm your own hold.' }),
  });

  await assert.rejects(
    () => api.cancelHold('jwt', 99),
    (err) => err.status === 403 && err.code === 'FORBIDDEN' && /own hold/i.test(err.message)
  );
});
