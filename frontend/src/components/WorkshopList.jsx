
import React, { useState } from 'react';
import { api } from '../api';

export default function WorkshopList({
  token,
  events,
  onPlaceHold,
  onRefresh,
  busyEventId,
  refreshing,
}) {
  const [seatInputs, setSeatInputs] = useState({});
  const [ledgers, setLedgers] = useState({});
  const [ledgerLoadingId, setLedgerLoadingId] = useState(null);

  function getSeatCount(eventId) {
    return seatInputs[eventId] ?? 1;
  }

  async function handleInspectLedger(eventId) {
    setLedgerLoadingId(eventId);

    try {
      const data = await api.reconcileEvent(token, eventId);
      setLedgers((prev) => ({ ...prev, [eventId]: data }));
    } catch (err) {
      console.error('Audit failed:', err);
    } finally {
      setLedgerLoadingId(null);
    }
  }

  return (
    <div>
      <div className="section-header">
        <div>
          <h2>Available Tech Workshops</h2>
          <p className="muted" style={{ margin: '0.2rem 0 0' }}>
            Live seat inventory across confirmed bookings and active temporary holds.
          </p>
        </div>

        <button
          type="button"
          className="btn btn-secondary"
          onClick={onRefresh}
          disabled={refreshing}
        >
          {refreshing ? 'Refreshing...' : 'Refresh Availability'}
        </button>
      </div>

      {events.length === 0 ? (
        <div className="card">
          <p className="muted" style={{ margin: 0 }}>
            No workshops yet. Switch to <strong>Host Workshop</strong> to create the first limited-capacity session.
          </p>
        </div>
      ) : (
        <div className="grid-cards">
          {events.map((ev) => {
            const confirmedPct =
              ev.capacity > 0 ? (ev.confirmedBookings / ev.capacity) * 100 : 0;

            const heldPct =
              ev.capacity > 0 ? (ev.activeHolds / ev.capacity) * 100 : 0;

            const ledger = ledgers[ev.id];
            const seatValue = getSeatCount(ev.id);

            return (
              <div className="card" key={ev.id}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: '0.5rem' }}>
                  <h3 style={{ margin: '0 0 0.25rem', fontSize: '1.08rem' }}>
                    {ev.name}
                  </h3>

                  <span className={`pill ${ev.available > 0 ? 'pill-confirmed' : 'pill-cancelled'}`}>
                    {ev.available > 0 ? `${ev.available} left` : 'Full'}
                  </span>
                </div>

                {ev.description && (
                  <p className="muted" style={{ margin: '0.25rem 0 0.6rem' }}>
                    {ev.description}
                  </p>
                )}

                <div className="muted" style={{ fontSize: '0.82rem', marginBottom: '0.5rem' }}>
                  {ev.instructor && (
                    <span>Instructor: <strong>{ev.instructor}</strong> &middot; </span>
                  )}
                  {ev.location && <span>{ev.location} &middot; </span>}
                  <span>Hosted by {ev.organizerName}</span>

                  {ev.scheduledAt && (
                    <div>Starts: {new Date(ev.scheduledAt).toLocaleString()}</div>
                  )}
                </div>

                <div
                  className="seat-meter"
                  title={`Confirmed: ${ev.confirmedBookings}, Held: ${ev.activeHolds}, Available: ${ev.available}`}
                >
                  <div className="meter-confirmed" style={{ width: `${confirmedPct}%` }} />
                  <div className="meter-held" style={{ width: `${heldPct}%` }} />
                </div>

                <div className="stats-row">
                  <span>Capacity: <strong>{ev.capacity}</strong></span>
                  <span>Held: <strong>{ev.activeHolds}</strong></span>
                  <span>Confirmed: <strong>{ev.confirmedBookings}</strong></span>
                  <span>Available: <strong>{ev.available}</strong></span>
                </div>

                <div className="hold-action-row">
                  <input
                    type="number"
                    min={1}
                    max={Math.max(1, ev.capacity)}
                    value={seatValue}
                    aria-label={`Seats to hold for ${ev.name}`}
                    onChange={(e) =>
                      setSeatInputs((prev) => ({
                        ...prev,
                        [ev.id]: Math.max(1, parseInt(e.target.value || '1', 10)),
                      }))
                    }
                  />

                  <button
                    type="button"
                    className="btn btn-primary"
                    style={{ flex: 1 }}
                    disabled={ev.available <= 0 || busyEventId === ev.id}
                    onClick={() => onPlaceHold(ev.id, seatValue)}
                  >
                    {busyEventId === ev.id ? 'Holding...' : 'Place 2-Min Hold'}
                  </button>

                  <button
                    type="button"
                    className="btn btn-secondary"
                    disabled={ledgerLoadingId === ev.id}
                    onClick={() => handleInspectLedger(ev.id)}
                    title="Verify capacity - active_holds - confirmed_bookings = available"
                  >
                    {ledgerLoadingId === ev.id ? '...' : 'Audit'}
                  </button>
                </div>

                {ledger && (
                  <div className="ledger-box mono">
                    cap({ledger.capacity}) - holds({ledger.sumActiveHolds}) - confirmed({ledger.sumConfirmedBookings}) = avail({ledger.available}){' '}
                    <strong>{ledger.reconciled ? '[RECONCILED]' : '[MISMATCH]'}</strong>
                  </div>
                )}
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}
