#!/usr/bin/env node
import assert from 'node:assert/strict';
import crypto from 'node:crypto';

const BASE_URL = (process.env.BASE_URL || 'http://localhost:8080').replace(/\/+$/, '');

async function api(path, { method = 'GET', token, body, headers = {} } = {}) {
  const res = await fetch(`${BASE_URL}${path}`, {
    method,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...headers,
    },
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  let data = null;
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = { raw: text };
  }
  return { status: res.status, data };
}

async function signup(name, prefix) {
  const email = `${prefix}-${crypto.randomUUID()}@example.com`;
  const res = await api('/api/auth/register', {
    method: 'POST',
    body: { name, email, password: 'password123' },
  });
  assert.equal(res.status, 201, `Signup failed: ${JSON.stringify(res.data)}`);
  return res.data.token;
}

async function main() {
  console.log(`Testing live backend at ${BASE_URL}`);
  const health = await api('/api/health');
  assert.equal(health.status, 200, 'Health check failed');

  const orgToken = await signup('Organizer', 'org');
  const createRes = await api('/api/events', {
    method: 'POST',
    token: orgToken,
    body: { name: 'Load Test Workshop', capacity: 5, instructor: 'Test Runner' },
  });
  assert.equal(createRes.status, 201);
  const eventId = createRes.data.id;

  // G1: 20 concurrent users rushing for 5 seats
  const tokens = await Promise.all(
    Array.from({ length: 20 }, (_, i) => signup(`Racer ${i}`, `racer-${i}`))
  );
  const rushResults = await Promise.all(
    tokens.map((t) =>
      api(`/api/events/${eventId}/holds`, {
        method: 'POST',
        token: t,
        body: { seats: 1 },
      })
    )
  );
  const winners = rushResults.filter((r) => r.status === 201);
  const losers = rushResults.filter((r) => r.status === 409);
  assert.equal(winners.length, 5, `Expected 5 winners, got ${winners.length}`);
  assert.equal(losers.length, 15, `Expected 15 conflicts, got ${losers.length}`);
  console.log('PASS G1: 20 concurrent seat claims -> exactly 5 held, 15 rejected (0 oversell)');

  // G4: User 0 cannot confirm or cancel another winner's hold
  const winner0Idx = rushResults.findIndex((r) => r.status === 201);
  const winner1Idx = rushResults.findIndex((r, idx) => r.status === 201 && idx !== winner0Idx);
  const hold0 = rushResults[winner0Idx].data;
  const hold1 = rushResults[winner1Idx].data;

  const stealConfirm = await api(`/api/holds/${hold0.id}/confirm`, {
    method: 'POST',
    token: tokens[winner1Idx],
    headers: { 'Idempotency-Key': crypto.randomUUID() },
  });
  assert.equal(stealConfirm.status, 403, 'Expected 403 when confirming someone else hold');

  const stealCancel = await api(`/api/holds/${hold0.id}/cancel`, {
    method: 'POST',
    token: tokens[winner1Idx],
  });
  assert.equal(stealCancel.status, 403, 'Expected 403 when cancelling someone else hold');
  console.log('PASS G4: Cross-user hold confirm & cancel blocked with 403 Forbidden');

  // G3: Concurrent idempotent confirms on hold0 with same key
  const idemKey = crypto.randomUUID();
  const confirmCalls = await Promise.all(
    Array.from({ length: 5 }, () =>
      api(`/api/holds/${hold0.id}/confirm`, {
        method: 'POST',
        token: tokens[winner0Idx],
        headers: { 'Idempotency-Key': idemKey },
      })
    )
  );
  assert.ok(confirmCalls.every((r) => r.status === 200));
  const bookingIds = new Set(confirmCalls.map((r) => r.data.id));
  assert.equal(bookingIds.size, 1, 'Expected all idempotent confirms to return the exact same booking ID');
  console.log(`PASS G3: 5 concurrent confirm retries returned single Booking #${confirmCalls[0].data.id}`);

  // G5: Cancel hold1 and cancel booking0, verify reconciliation
  const cancelHoldRes = await api(`/api/holds/${hold1.id}/cancel`, {
    method: 'POST',
    token: tokens[winner1Idx],
  });
  assert.equal(cancelHoldRes.status, 200);

  const bookingId = confirmCalls[0].data.id;
  const cancelBookingRes = await api(`/api/bookings/${bookingId}/cancel`, {
    method: 'POST',
    token: tokens[winner0Idx],
  });
  assert.equal(cancelBookingRes.status, 200);

  const rec = await api(`/api/events/${eventId}/reconcile`, { token: orgToken });
  assert.equal(rec.status, 200);
  assert.equal(rec.data.reconciled, true);
  assert.equal(rec.data.available, 2, 'Expected 2 seats returned (hold1 + booking0)');
  console.log('PASS G5: Ledger reconciled cleanly after concurrent rush, confirm, and cancellations');

  if (process.env.TEST_TTL_EXPIRY === '1') {
    const ttlEvent = await api('/api/events', {
      method: 'POST',
      token: orgToken,
      body: { name: 'TTL Expiry Live Test', capacity: 2 },
    });
    assert.equal(ttlEvent.status, 201);
    const holdRes = await api(`/api/events/${ttlEvent.data.id}/holds`, {
      method: 'POST',
      token: tokens[0],
      body: { seats: 2 },
    });
    assert.equal(holdRes.status, 201);
    const waitMs = Number(process.env.TTL_WAIT_MS || 2500);
    await new Promise((r) => setTimeout(r, waitMs));
    const afterEv = await api(`/api/events/${ttlEvent.data.id}`, { token: tokens[1] });
    assert.equal(afterEv.status, 200);
    assert.equal(afterEv.data.available, 2, 'Expected expired hold seats to be released');
    const expiredConfirm = await api(`/api/holds/${holdRes.data.id}/confirm`, {
      method: 'POST',
      token: tokens[0],
      headers: { 'Idempotency-Key': crypto.randomUUID() },
    });
    assert.equal(expiredConfirm.status, 409, 'Expected 409 when confirming expired hold');
    console.log('PASS G2: Live TTL expiry released seats and rejected late confirm');
  }
}

main().catch((err) => {
  console.error('TEST FAILED:', err);
  process.exit(1);
});
