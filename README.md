# CohortSeat — Limited-Capacity Tech Workshop Booking System

A full-stack workshop seat-booking platform built with **React (Vite)**, **Java 17 + Spring Boot 3.4**, and **PostgreSQL**, engineered to guarantee **zero overselling**, **automatic hold expiry**, **idempotent confirmation**, **strict server-side ownership**, and **exact seat-ledger reconciliation** under concurrent load.

---

## Architecture

- **Frontend (`frontend/`)**: React 18 + Vite SPA (ready for **Vercel**). Displays live seat availability, countdown timers on active holds, idempotency-key confirmation + replay testing, host workshop creation, and personal holds/bookings.
- **Backend (`backend/`)**: Java 17 + Spring Boot 3.4 + Spring Security (HS256 JWT + BCrypt) + Spring Data JPA (ready for **Render / Railway** via Docker).
- **Database**:
  - **Production**: PostgreSQL (**Neon** or **Supabase** via `DATABASE_URL`).
  - **Local / Tests**: File-backed H2 (`jdbc:h2:file:./data/workshopdb;MODE=PostgreSQL`) or in-memory H2 in PostgreSQL compatibility mode so anyone can clone and run immediately with zero external DB installation.

---

## How Guarantees G1–G5 Are Enforced

### G1 — No Oversell, Ever (`active_holds + confirmed_bookings <= capacity`)
Every seat reservation, confirmation, cancellation, and expiry acquires a **database row-level pessimistic write lock** on the parent workshop row (`SELECT ... FOR UPDATE` via `@Lock(LockModeType.PESSIMISTIC_WRITE)` in `EventRepository.findByIdForUpdate`), followed by a **conditional SQL update**:
```sql
UPDATE events
SET held_seats = held_seats + :seats
WHERE id = :event_id
  AND (held_seats + confirmed_seats + :seats) <= capacity
```
Additionally, the `events` table carries a **database `CHECK` constraint**:
`capacity >= 1 AND held_seats >= 0 AND confirmed_seats >= 0 AND (held_seats + confirmed_seats) <= capacity`.

### G2 — Holds Release Themselves After TTL
Holds default to a **120-second (2-minute) TTL** (`HOLD_TTL_SECONDS`):
1. **Lazy expiry inside locked transactions**: Before any hold creation, confirmation, event read, or reconciliation check, any `ACTIVE` hold with `expires_at <= NOW()` is transitioned to `EXPIRED` and its seats are returned to `events.held_seats` under the event row lock.
2. **Background sweeper**: `HoldExpiryService.sweepExpiredHolds` runs every 5 seconds (`@Scheduled`) and locks each affected event one at a time in deterministic ID order to release expired holds proactively.

### G3 — Confirm Is Idempotent
`POST /api/holds/{holdId}/confirm` requires an `Idempotency-Key` header.
- The `bookings` table enforces `UNIQUE (user_id, idempotency_key)` and `UNIQUE (hold_id)` at the database level.
- Retrying a confirm with the same `(user_id, idempotency_key)` for the same `holdId`—even concurrently or after the original hold TTL elapsed—returns the stored `Booking` (`200 OK`) without creating a second booking.
- Reusing the same `Idempotency-Key` for a *different* hold, or confirming an already-confirmed hold with a *different* key, is rejected with `409 Conflict`.

### G4 — Owners Only (Server-Side Enforcement)
`BookingService` verifies `hold.getUserId().equals(currentUser.id())` and `booking.getUserId().equals(currentUser.id())` on every confirm/cancel operation, returning `403 Forbidden` if another user supplies someone else's ID. `GET /api/my/bookings` filters strictly by the authenticated JWT user ID.

### G5 — Exact Reconciliation
Every state transition (`ACTIVE -> EXPIRED`, `ACTIVE -> CANCELLED`, `ACTIVE -> CONFIRMED`, `CONFIRMED -> CANCELLED`) executes inside a single ACID transaction holding `FOR UPDATE` on the parent `events` row and checks `status == ACTIVE` / `status == CONFIRMED` before adjusting counters, preventing double-release on repeated cancels.
`GET /api/events/{id}/reconcile` verifies `events.held_seats == SUM(ACTIVE seat_holds)`, `events.confirmed_seats == SUM(CONFIRMED bookings)`, and `available == capacity - active_holds - confirmed_bookings`.

---

## Local Setup & Running

### Prerequisites
- **Java 17+** (backend uses the included Maven Wrapper `./mvnw` / `.\mvnw.cmd`)
- **Node.js 20+** (for the React frontend and load test script)

### 1. Start the Backend (Port 8080)
From `backend/`:
```bash
# Windows PowerShell
.\mvnw.cmd spring-boot:run

# macOS / Linux / Git Bash
./mvnw spring-boot:run
```
By default this starts on `http://localhost:8080` using local H2 in PostgreSQL mode (`./data/workshopdb`).
To run against PostgreSQL locally instead, set `DATABASE_URL`:
```bash
export DATABASE_URL="postgresql://user:pass@localhost:5432/workshopdb"
./mvnw spring-boot:run
```

### 2. Start the Frontend (Port 5173)
From `frontend/`:
```bash
npm install
npm run dev
```
Open `http://localhost:5173`. Vite proxies `/api/*` to `http://localhost:8080`.

---

## Running Tests

### Backend Integration & Concurrency Test Suite (G1–G5)
From `backend/`:
```bash
# Windows PowerShell
.\mvnw.cmd test

# macOS / Linux
./mvnw test
```
`BookingGuaranteesIntegrationTest` spins up the full Spring Boot HTTP stack and verifies:
- 25 concurrent threads racing for 5 seats (`G1`)
- 10 concurrent threads racing for 2 seats each on a 5-seat event (`G1`)
- Automatic release after TTL expiry & rejection of expired confirms (`G2`)
- 6 concurrent confirm retries with the same `Idempotency-Key` (`G3`)
- Cross-user `403 Forbidden` checks (`G4`)
- Repeated cancel idempotency & full ledger reconciliation (`G5`)

### Frontend Unit Tests & Production Build
From `frontend/`:
```bash
npm test
npm run build
```

### Live HTTP Load Test Against Local or Deployed Server
With the backend running:
```bash
node scripts/concurrency-test.mjs
# To also test live TTL expiry (when running backend with HOLD_TTL_SECONDS=2):
TEST_TTL_EXPIRY=1 TTL_WAIT_MS=2500 node scripts/concurrency-test.mjs
# Or against your deployed backend:
BASE_URL=https://your-backend.onrender.com node scripts/concurrency-test.mjs
```

---

## Deployment Guide (Vercel + Render + Neon/Supabase)

1. **Database (Neon or Supabase)**:
   - Create a PostgreSQL database and copy its connection string (`postgresql://user:password@host/dbname?sslmode=require`).
2. **Backend (Render via Docker)**:
   - Push this repo to GitHub.
   - In Render, create a new **Web Service** (or use `render.yaml`) pointing to the repo with Root Directory = `backend` and Runtime = **Docker**.
   - Set environment variables:
     - `DATABASE_URL` = your Neon/Supabase PostgreSQL URI
     - `JWT_SECRET` = strong random 32+ char secret
     - `HOLD_TTL_SECONDS` = `120`
     - `CORS_ALLOWED_ORIGINS` = `https://your-app.vercel.app` (comma-separated if multiple)
3. **Frontend (Vercel)**:
   - Import the repo in Vercel with Root Directory = `frontend`, Framework = `Vite`.
   - Set environment variable `VITE_API_BASE_URL` = `https://your-backend.onrender.com`.
   - Deploy. `frontend/vercel.json` handles SPA routing automatically.

---

## Key API Endpoints

| Method | Path | Auth | Description |
|---|---|---|---|
| `GET` | `/api/health` | Public | Health check |
| `POST` | `/api/auth/register` | Public | Create user account & get JWT |
| `POST` | `/api/auth/login` | Public | Log in & get JWT |
| `GET` | `/api/auth/me` | JWT | Current user profile |
| `POST` | `/api/events` | JWT | Create workshop with fixed capacity |
| `GET` | `/api/events` | JWT | List workshops with live availability |
| `GET` | `/api/events/{id}` | JWT | Get workshop details |
| `GET` | `/api/events/{id}/reconcile` | JWT | Verify G5 seat-ledger reconciliation |
| `POST` | `/api/events/{id}/holds` | JWT | Place temporary hold (`{ "seats": N }`) |
| `POST` | `/api/holds/{id}/confirm` | JWT | Confirm hold (requires `Idempotency-Key` header) |
| `POST` | `/api/holds/{id}/cancel` | JWT | Cancel active hold & release seats |
| `POST` | `/api/bookings/{id}/cancel` | JWT | Cancel confirmed booking & release seats |
| `GET` | `/api/my/bookings` | JWT | List signed-in user's holds & bookings |
