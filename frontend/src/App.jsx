
import React, { useCallback, useEffect, useState } from 'react';
import { api, clearStoredAuth, getStoredAuth, setStoredAuth } from './api';
import AuthPanel from './components/AuthPanel';
import WorkshopList from './components/WorkshopList';
import CreateWorkshopForm from './components/CreateWorkshopForm';
import MyBookings from './components/MyBookings';

const IDEM_STORAGE_KEY = 'cohortseat_idem_keys';

function loadIdempotencyMap() {
  try {
    return JSON.parse(sessionStorage.getItem(IDEM_STORAGE_KEY) || '{}');
  } catch {
    return {};
  }
}

export default function App() {
  const [auth, setAuth] = useState(() => getStoredAuth());
  const [tab, setTab] = useState('workshops');
  const [events, setEvents] = useState([]);
  const [myHolds, setMyHolds] = useState([]);
  const [myBookings, setMyBookings] = useState([]);
  const [idempotencyKeys, setIdempotencyKeys] = useState(() => loadIdempotencyMap());
  const [nowMs, setNowMs] = useState(() => Date.now());
  const [busyEventId, setBusyEventId] = useState(null);
  const [busyActionId, setBusyActionId] = useState(null);
  const [manualRefreshing, setManualRefreshing] = useState(false);
  const [banner, setBanner] = useState(null);

  const token = auth?.token || null;

  const rememberIdempotencyKey = useCallback((holdId) => {
    setIdempotencyKeys((prev) => {
      if (prev[holdId]) return prev;

      const next = {
        ...prev,
        [holdId]: crypto.randomUUID(),
      };

      sessionStorage.setItem(IDEM_STORAGE_KEY, JSON.stringify(next));
      return next;
    });
  }, []);

  const handleAuthError = useCallback((err) => {
    if (err.status === 401) {
      clearStoredAuth();
      setAuth(null);
      return true;
    }
    return false;
  }, []);

  // Refresh workshops, holds and bookings
  const refreshData = useCallback(async () => {
    if (!token) return false;

    try {
      const [evList, mine] = await Promise.all([
        api.listEvents(token),
        api.myBookings(token),
      ]);

      setEvents(evList);
      setMyHolds(mine.holds);
      setMyBookings(mine.bookings);

      // Keep original backend idempotency keys
      const bookingKeys = {};

      mine.bookings.forEach((booking) => {
        if (booking.holdId && booking.idempotencyKey) {
          bookingKeys[booking.holdId] = booking.idempotencyKey;
        }
      });

      setIdempotencyKeys((prev) => {
        const next = { ...prev, ...bookingKeys };
        sessionStorage.setItem(IDEM_STORAGE_KEY, JSON.stringify(next));
        return next;
      });

      // Generate keys only for active holds without a booking
      mine.holds.forEach((hold) => {
        if (hold.status === 'ACTIVE' && !bookingKeys[hold.id]) {
          rememberIdempotencyKey(hold.id);
        }
      });

      return true;
    } catch (err) {
      if (!handleAuthError(err)) {
        setBanner({ type: 'error', text: err.message || 'Unable to refresh data.' });
      }
      return false;
    }
  }, [token, handleAuthError, rememberIdempotencyKey]);

  // Manual refresh with visible feedback
  const handleManualRefresh = async () => {
    if (manualRefreshing) return;

    setManualRefreshing(true);
    setBanner(null);

    try {
      const success = await refreshData();

      if (success) {
        setBanner({
          type: 'success',
          text: 'Data refreshed successfully!',
        });
      }
    } finally {
      setManualRefreshing(false);
    }
  };

  useEffect(() => {
    if (token) {
      refreshData();
    }
  }, [token, refreshData]);

  // Live clock and automatic background refresh
  useEffect(() => {
    if (!token) return;

    const clockTimer = setInterval(() => {
      setNowMs(Date.now());
    }, 1000);

    const pollTimer = setInterval(() => {
      refreshData();
    }, 5000);

    return () => {
      clearInterval(clockTimer);
      clearInterval(pollTimer);
    };
  }, [token, refreshData]);

  function handleAuthenticated(nextAuth) {
    setStoredAuth(nextAuth);
    setAuth(nextAuth);
    setBanner(null);
  }

  function handleLogout() {
    clearStoredAuth();
    setAuth(null);
    setEvents([]);
    setMyHolds([]);
    setMyBookings([]);
    setBanner(null);
  }

  async function handlePlaceHold(eventId, seats) {
    setBusyEventId(eventId);
    setBanner(null);

    try {
      const hold = await api.placeHold(token, eventId, seats);

      rememberIdempotencyKey(hold.id);
      await refreshData();

      setBanner({
        type: 'info',
        text: `Hold #${hold.id} placed for ${hold.seats} seat(s) on "${hold.eventName}". Confirm before TTL expires.`,
      });
    } catch (err) {
      if (!handleAuthError(err)) {
        setBanner({ type: 'error', text: err.message });
      }
    } finally {
      setBusyEventId(null);
    }
  }

  // Confirm or retry with the original idempotency key
  async function handleConfirmHold(holdId) {
    setBusyActionId(`confirm-${holdId}`);
    setBanner(null);

    const existingBooking = myBookings.find(
      (booking) =>
        Number(booking.holdId) === Number(holdId) &&
        booking.idempotencyKey
    );

    const key =
      existingBooking?.idempotencyKey ||
      idempotencyKeys[holdId] ||
      crypto.randomUUID();

    if (!existingBooking && !idempotencyKeys[holdId]) {
      setIdempotencyKeys((prev) => {
        const next = { ...prev, [holdId]: key };
        sessionStorage.setItem(IDEM_STORAGE_KEY, JSON.stringify(next));
        return next;
      });
    }

    try {
      const booking = await api.confirmHold(token, holdId, key);
      await refreshData();

      setBanner({
        type: 'success',
        text: `Booking #${booking.id} confirmed with Idempotency-Key ${key}.`,
      });
    } catch (err) {
      if (!handleAuthError(err)) {
        setBanner({ type: 'error', text: err.message });
        await refreshData();
      }
    } finally {
      setBusyActionId(null);
    }
  }

  async function handleCancelHold(holdId) {
    setBusyActionId(`cancel-hold-${holdId}`);
    setBanner(null);

    try {
      const hold = await api.cancelHold(token, holdId);
      await refreshData();

      setBanner({
        type: 'info',
        text: `Hold #${hold.id} cancelled. ${hold.seats} seat(s) returned to inventory.`,
      });
    } catch (err) {
      if (!handleAuthError(err)) {
        setBanner({ type: 'error', text: err.message });
      }
    } finally {
      setBusyActionId(null);
    }
  }

  async function handleCancelBooking(bookingId) {
    setBusyActionId(`cancel-booking-${bookingId}`);
    setBanner(null);

    try {
      const booking = await api.cancelBooking(token, bookingId);
      await refreshData();

      setBanner({
        type: 'info',
        text: `Booking #${booking.id} cancelled. ${booking.seats} seat(s) returned to inventory.`,
      });
    } catch (err) {
      if (!handleAuthError(err)) {
        setBanner({ type: 'error', text: err.message });
      }
    } finally {
      setBusyActionId(null);
    }
  }

  if (!auth) {
    return (
      <div className="app-shell">
        <div className="main-content">
          <AuthPanel onAuthenticated={handleAuthenticated} />
        </div>
      </div>
    );
  }

  const activeHoldCount = myHolds.filter(
    (h) => h.status === 'ACTIVE'
  ).length;

  const confirmedCount = myBookings.filter(
    (b) => b.status === 'CONFIRMED'
  ).length;

  const displayIdempotencyKeys = { ...idempotencyKeys };

  myBookings.forEach((booking) => {
    if (booking.holdId && booking.idempotencyKey) {
      displayIdempotencyKeys[booking.holdId] = booking.idempotencyKey;
    }
  });

  const activeHold = myHolds.find(
    (h) =>
      h.status === 'ACTIVE' &&
      new Date(h.expiresAt).getTime() > nowMs
  );

  const activeHoldRemainingSec = activeHold
    ? Math.max(
        0,
        Math.floor(
          (new Date(activeHold.expiresAt).getTime() - nowMs) / 1000
        )
      )
    : 0;

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="topbar-inner">
          <div className="brand">
            <span>CohortSeat</span>
            <span className="brand-badge">Workshops</span>
          </div>

          <nav className="nav-tabs">
            <button
              type="button"
              className={`tab-btn ${tab === 'workshops' ? 'active' : ''}`}
              onClick={() => setTab('workshops')}
            >
              Workshops ({events.length})
            </button>

            <button
              type="button"
              className={`tab-btn ${tab === 'create' ? 'active' : ''}`}
              onClick={() => setTab('create')}
            >
              Host Workshop
            </button>

            <button
              type="button"
              className={`tab-btn ${tab === 'bookings' ? 'active' : ''}`}
              onClick={() => setTab('bookings')}
            >
              My Bookings ({confirmedCount} / {activeHoldCount} active)
            </button>
          </nav>

          <div className="user-bar">
            <span>{auth.user.name}</span>
            <button
              type="button"
              className="btn btn-secondary"
              onClick={handleLogout}
            >
              Log Out
            </button>
          </div>
        </div>
      </header>

      <main className="main-content">
        {banner && (
          <div className={`alert alert-${banner.type}`}>
            <span>{banner.text}</span>
            <button
              type="button"
              className="btn btn-secondary"
              style={{ padding: '0.2rem 0.55rem' }}
              onClick={() => setBanner(null)}
            >
              Dismiss
            </button>
          </div>
        )}

        {activeHold && tab !== 'bookings' && (
          <div className="alert alert-info" style={{ flexWrap: 'wrap' }}>
            <div>
              <strong>Active Hold #{activeHold.id}:</strong>{' '}
              {activeHold.seats} seat(s) on{' '}
              <strong>{activeHold.eventName}</strong> &middot; expires in{' '}
              <strong>
                {String(Math.floor(activeHoldRemainingSec / 60)).padStart(2, '0')}
                :
                {String(activeHoldRemainingSec % 60).padStart(2, '0')}
              </strong>
            </div>

            <div style={{ display: 'flex', gap: '0.5rem' }}>
              <button
                type="button"
                className="btn btn-success"
                disabled={busyActionId === `confirm-${activeHold.id}`}
                onClick={() => handleConfirmHold(activeHold.id)}
              >
                {busyActionId === `confirm-${activeHold.id}`
                  ? 'Confirming...'
                  : 'Confirm Now'}
              </button>

              <button
                type="button"
                className="btn btn-danger"
                disabled={busyActionId === `cancel-hold-${activeHold.id}`}
                onClick={() => handleCancelHold(activeHold.id)}
              >
                Release Hold
              </button>
            </div>
          </div>
        )}

        {tab === 'workshops' && (
          <WorkshopList
            token={token}
            events={events}
            onPlaceHold={handlePlaceHold}
            onRefresh={handleManualRefresh}
            refreshing={manualRefreshing}
            busyEventId={busyEventId}
          />
        )}

        {tab === 'create' && (
          <CreateWorkshopForm
            token={token}
            onCreated={async (created) => {
              await refreshData();
              setTab('workshops');

              setBanner({
                type: 'success',
                text: `Workshop "${created.name}" created with ${created.capacity} seats.`,
              });
            }}
          />
        )}

        {tab === 'bookings' && (
          <MyBookings
            holds={myHolds}
            bookings={myBookings}
            nowMs={nowMs}
            idempotencyKeys={displayIdempotencyKeys}
            busyActionId={busyActionId}
            onConfirmHold={handleConfirmHold}
            onCancelHold={handleCancelHold}
            onCancelBooking={handleCancelBooking}
            onRefresh={handleManualRefresh}
            refreshing={manualRefreshing}
          />
        )}
      </main>
    </div>
  );
}
