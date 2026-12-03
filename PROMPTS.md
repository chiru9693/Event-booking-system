# PROMPTS.md — AI Engineering Log & Mistakes Caught

This document records the key prompts, architectural decisions, and mistakes caught while building **CohortSeat** with AI assistance.

---

## 1. Catching Stack & Hosting Incompatibilities Early
- **Initial choice**: `React.js + Java Spring Boot + MySQL` with `Vercel + Neon/Supabase`.
- **Issue caught**: Vercel only hosts frontends and Node/Python/Go serverless functions (not a Java Spring Boot server), and Neon/Supabase are PostgreSQL—not MySQL.
- **Resolution**: Kept React + Java Spring Boot, aligned the database to PostgreSQL (Neon/Supabase) with a Dockerized backend deployment target (Render/Railway) and Vercel for the React frontend, while supporting local H2 in `MODE=PostgreSQL` so tests run out of the box.

## 2. Avoiding Application-Layer Race Conditions (G1)
- **Trap**: Checking `if (event.getAvailableSeats() >= seats)` in Java before saving a hold fails under concurrent traffic—two threads read `available = 1` simultaneously and both insert holds.
- **Fix**: Every seat-mutating transaction acquires a pessimistic database row lock (`SELECT ... FOR UPDATE` on `events`) first, expires stale holds, and runs a conditional `UPDATE events SET held_seats = held_seats + :seats WHERE id = :id AND (held_seats + confirmed_seats + :seats) <= capacity`, backed by a table-level `CHECK` constraint `(held_seats + confirmed_seats) <= capacity`.

## 3. JPA First-Level Cache Stale State After Bulk `@Modifying` Updates
- **Mistake caught during design**: When `findByIdForUpdate(eventId)` loads `WorkshopEvent` into Hibernate's persistence context and a subsequent `@Modifying @Query("UPDATE WorkshopEvent ...")` releases expired seats, Hibernate's in-memory entity holds stale `heldSeats` unless `clearAutomatically = true` is used—and clearing the persistence context detaches any `SeatHold` entity loaded earlier in the same transaction.
- **Fix**:
  - Added `flushAutomatically = true, clearAutomatically = true` on all `EventRepository` `@Modifying` updates.
  - Saved expired holds (`saveAllAndFlush`) *before* `releaseHeldSeats`, and re-fetched `SeatHold` / `WorkshopEvent` *after* `expireForAlreadyLockedEvent` so subsequent status checks (`ACTIVE` vs `EXPIRED`) always read the post-expiry DB state.

## 4. Idempotency Edge Cases Across Retries & TTL Expiry (G3)
- **Subtle bugs avoided**:
  1. Checking hold expiry *before* checking `(user_id, idempotency_key)` would reject a legitimate network retry if the original hold's TTL timestamp has since passed—even though the booking had already succeeded! **Fix**: Check `(user_id, idempotency_key)` first (and re-check inside the event row lock for concurrent duplicate retries).
  2. Reusing the same `Idempotency-Key` for a different `holdId` must not silently return the wrong booking. **Fix**: Verify `existing.getHoldId().equals(holdId)` and throw `409 Conflict` on mismatch.
  3. Confirming the same hold with a *new* `Idempotency-Key` must not create a second booking. **Fix**: Enforced `UNIQUE (hold_id)` and `UNIQUE (user_id, idempotency_key)` in `bookings` plus explicit status check (`HOLD_ALREADY_CONFIRMED`).

## 5. Consistent Lock Ordering Between Sweeper & Request Threads (G2 & G5)
- **Trap**: A background sweeper locking `seat_holds` first and `events` second can deadlock with request threads locking `events` first and `seat_holds` second. Also, a concurrent sweeper + lazy-expiry read could double-decrement `held_seats` if both read the same `ACTIVE` hold before either commits.
- **Fix**:
  - Every mutation (`placeHold`, `confirmHold`, `cancelHold`, `cancelBooking`, lazy expiry, and background sweeper) locks the parent `events` row `FOR UPDATE` **first** before reading/updating `seat_holds`.
  - The sweeper processes one `eventId` per short `TransactionTemplate` transaction in sorted `eventId` order, preventing multi-event deadlocks.

## 6. JPQL `SUM()` Return Type Compatibility
- **Mistake caught**: Writing `int sumActiveSeatsByEventId(...)` on a JPQL `SELECT COALESCE(SUM(h.seats), 0)` query can throw a `ClassCastException` in Hibernate because SQL/JPQL `SUM` of integer columns returns `Long`.
- **Fix**: Changed repository return types to `long` and converted explicitly in `EventService.reconcileEvent`.

## 7. Windows `mvnw.cmd` Batch Variable Expansion & Node Test Compatibility
- **Bugs caught during test verification**:
  1. In `backend/mvnw.cmd`, setting `TMP_ZIP` inside an `if not exist "%MVN_CMD%" (...)` block caused `%TMP_ZIP%` to expand to an empty string at batch parse time, failing `Invoke-WebRequest -OutFile`. **Fix**: Moved `set "TMP_ZIP=..."` before the `if` block and verified `.\mvnw.cmd test` and `.\mvnw.cmd package` end-to-end.
  2. In `frontend/src/api.js`, direct `import.meta.env.VITE_API_BASE_URL` threw when running Node unit tests outside Vite. **Fix**: Switched to optional chaining (`import.meta.env?.VITE_API_BASE_URL || ''`) so both Vite and `node --test` execute cleanly.
