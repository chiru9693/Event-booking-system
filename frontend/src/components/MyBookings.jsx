
import React from 'react';

function formatRemaining(expiresAtIso, nowMs) {
  const diffSec = Math.max(
    0,
    Math.floor((new Date(expiresAtIso).getTime() - nowMs) / 1000)
  );

  const mins = String(Math.floor(diffSec / 60)).padStart(2, '0');
  const secs = String(diffSec % 60).padStart(2, '0');

  return { diffSec, label: `${mins}:${secs}` };
}

export default function MyBookings({
  holds,
  bookings,
  nowMs,
  idempotencyKeys,
  busyActionId,
  onConfirmHold,
  onCancelHold,
  onCancelBooking,
  onRefresh,
  refreshing,
}) {
  return (
    <div>
      <div className="section-header">
        <div>
          <h2>My Holds &amp; Bookings</h2>
          <p className="muted" style={{ margin: '0.2rem 0 0' }}>
            Confirm active holds before their TTL expires, retry confirms safely with the same idempotency key, or cancel to release seats.
          </p>
        </div>

        <button
          type="button"
          className="btn btn-secondary"
          onClick={onRefresh}
          disabled={refreshing}
        >
          {refreshing ? 'Refreshing...' : 'Refresh'}
        </button>
      </div>

      <h3 style={{ margin: '1rem 0 0.6rem' }}>
        Seat Holds ({holds.length})
      </h3>

      {holds.length === 0 ? (
        <div className="card" style={{ marginBottom: '1.5rem' }}>
          <p className="muted" style={{ margin: 0 }}>
            You have not placed any holds yet.
          </p>
        </div>
      ) : (
        <div className="grid-cards" style={{ marginBottom: '1.75rem' }}>
          {holds.map((h) => {
            const { diffSec, label } = formatRemaining(h.expiresAt, nowMs);
            const isActive = h.status === 'ACTIVE' && diffSec > 0;
            const idemKey = idempotencyKeys[h.id];

            return (
              <div className="card" key={h.id}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.5rem' }}>
                  <strong>{h.eventName}</strong>
                  <span className={`pill pill-${h.status.toLowerCase()}`}>
                    {h.status}
                  </span>
                </div>

                <div className="muted" style={{ marginTop: '0.45rem' }}>
                  Hold #{h.id} &middot; <strong>{h.seats}</strong> seat(s)
                </div>

                {h.status === 'ACTIVE' && (
                  <div style={{ marginTop: '0.45rem', fontWeight: 600, color: diffSec > 15 ? 'var(--warning)' : 'var(--danger)' }}>
                    {diffSec > 0 ? `Expires in ${label}` : 'TTL elapsed — releasing seats...'}
                  </div>
                )}

                {idemKey && (
                  <div className="ledger-box mono" style={{ wordBreak: 'break-all' }}>
                    Idempotency-Key: {idemKey}
                  </div>
                )}

                <div style={{ display: 'flex', gap: '0.5rem', marginTop: '0.85rem', flexWrap: 'wrap' }}>
                  {isActive && (
                    <>
                      <button
                        type="button"
                        className="btn btn-success"
                        disabled={busyActionId === `confirm-${h.id}`}
                        onClick={() => onConfirmHold(h.id)}
                      >
                        {busyActionId === `confirm-${h.id}` ? 'Confirming...' : 'Confirm Booking'}
                      </button>

                      <button
                        type="button"
                        className="btn btn-danger"
                        disabled={busyActionId === `cancel-hold-${h.id}`}
                        onClick={() => onCancelHold(h.id)}
                      >
                        Cancel Hold
                      </button>
                    </>
                  )}

                  {h.status === 'CONFIRMED' && idemKey && (
                    <button
                      type="button"
                      className="btn btn-secondary"
                      disabled={busyActionId === `confirm-${h.id}`}
                      onClick={() => onConfirmHold(h.id)}
                      title="Tests G3 idempotency by replaying the exact same Idempotency-Key"
                    >
                      {busyActionId === `confirm-${h.id}`
                        ? 'Retrying...'
                        : 'Retry Confirm (Same Key)'}
                    </button>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      )}

      <h3 style={{ margin: '1rem 0 0.6rem' }}>
        Bookings ({bookings.length})
      </h3>

      {bookings.length === 0 ? (
        <div className="card">
          <p className="muted" style={{ margin: 0 }}>
            No confirmed bookings yet.
          </p>
        </div>
      ) : (
        <div className="grid-cards">
          {bookings.map((b) => (
            <div className="card" key={b.id}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '0.5rem' }}>
                <strong>{b.eventName}</strong>
                <span className={`pill pill-${b.status.toLowerCase()}`}>
                  {b.status}
                </span>
              </div>

              <div className="muted" style={{ marginTop: '0.45rem' }}>
                Booking #{b.id} (from Hold #{b.holdId}) &middot; <strong>{b.seats}</strong> seat(s)
              </div>

              <div className="muted" style={{ fontSize: '0.82rem', marginTop: '0.25rem' }}>
                Confirmed: {new Date(b.confirmedAt).toLocaleString()}
              </div>

              {b.cancelledAt && (
                <div className="muted" style={{ fontSize: '0.82rem' }}>
                  Cancelled: {new Date(b.cancelledAt).toLocaleString()}
                </div>
              )}

              <div className="ledger-box mono" style={{ wordBreak: 'break-all' }}>
                Idempotency-Key: {b.idempotencyKey}
              </div>

              {b.status === 'CONFIRMED' && (
                <div style={{ marginTop: '0.85rem' }}>
                  <button
                    type="button"
                    className="btn btn-danger"
                    disabled={busyActionId === `cancel-booking-${b.id}`}
                    onClick={() => onCancelBooking(b.id)}
                  >
                    {busyActionId === `cancel-booking-${b.id}`
                      ? 'Cancelling...'
                      : 'Cancel Booking'}
                  </button>
                </div>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
