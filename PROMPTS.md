# PROMPTS.md

## AI-assisted development notes

This file records the prompts, troubleshooting, mistakes, and corrections from the development and deployment of CohortSeat – Event Booking System. It is a development log, not a claim that every AI suggestion was correct.

### 1. Workshop capacity update

**Prompt / goal:** Increase the capacity of the existing `Java Full Stack Workshop` from 10 seats to 100 without losing existing booking data.

**AI-assisted implementation:**
- Added a capacity setter to `WorkshopEvent` with validation so capacity cannot be below 1 or below the number of held plus confirmed seats.
- Added an event repository lookup by workshop name and organizer.
- Added a transactional service method to update the organizer's workshop capacity.
- Added an authenticated `PATCH /api/events/capacity` endpoint accepting the workshop name and new capacity.

**What needed correction / verification:**
- The first backend restart failed because the previous Spring Boot Java process was still using the H2 database file.
- We checked the process listening on port 8080, identified PID 3760 as the old Java process, stopped it, and restarted the backend.
- The restart then succeeded and H2 connected to the existing `workshopdb` file. The database was not deleted.
- The authenticated capacity request returned HTTP 200. After refreshing the dashboard, the workshop showed capacity 100 and available seats 100.

### 2. CORS and browser authentication

**Issue encountered:** The browser initially returned `Invalid CORS request` / HTTP 403 for the login request.

**Resolution:** The CORS configuration was updated to allow localhost and 127.0.0.1 development origins on arbitrary ports, the required HTTP methods and headers, and credentials. Login was then successful.

**AI interaction note:** The AI initially suggested using the browser developer console to make the authenticated capacity request. Chrome blocked pasting until the user enabled console pasting with the exact `allow pasting` phrase. An initial typo (`allowing pasting`) caused a syntax error; the exact phrase fixed it.

### 3. GitHub version control

- Verified the repository remote was `https://github.com/chiru9693/Event-booking-system.git`.
- Checked whitespace with `git diff --check`. Git displayed LF-to-CRLF warnings on Windows; these were line-ending warnings, not whitespace errors.
- Verified `backend/data` had no tracked files, so the local H2 database was not staged.
- Staged the application source changes and `package-lock.json`.
- Committed as `7c09175` with message `Update workshop booking and capacity management`.
- Successfully pushed `main` to `origin/main`.

### 4. Production frontend API configuration

**Issue encountered:** After deployment, frontend API requests were being sent to the Vercel frontend origin instead of the Render backend.

**AI-assisted correction:**
- Updated `frontend/src/api.js` to use `VITE_API_BASE_URL` when configured and the deployed Render API URL as a fallback: `https://cohortseat-backend-7rlu.onrender.com`.
- Committed the fix as `fb53c68` (`Fix production API base URL`) and pushed it to GitHub.

**Verification:** The deployed frontend subsequently reached the Render backend for authentication and API requests.

### 5. JWT authentication filter and 403 responses

**Issue encountered:** Login succeeded, and the browser sent an Authorization Bearer header, but protected endpoints such as `/api/events` and `/api/bookings` returned HTTP 403.

**What the investigation found:**
- `JwtAuthenticationFilter` was a Spring component, but it had not been explicitly added to the Spring Security filter chain in `SecurityConfig`.
- CORS response headers were present and the request included an Authorization header, so the issue was not simply a missing frontend token.

**AI-assisted correction:**
- Injected `JwtAuthenticationFilter` into `SecurityConfig`.
- Registered it before `UsernamePasswordAuthenticationFilter` using `addFilterBefore`.
- Disabled its separate servlet-container registration with a `FilterRegistrationBean` so it runs through the Spring Security chain rather than being applied twice.

**Build and deployment:**
- The user first tried `mvn clean package`, but PowerShell reported that `mvn` was not recognized because Maven was not available on PATH.
- The project build was subsequently completed successfully using the available project build setup.
- Committed the SecurityConfig change as `7034bbc` (`Register JWT authentication filter`) and pushed it to `main`.
- The correct Render service was `cohortseat-backend-7rlu`, not the similarly named failed service `cohortseat-backend-7llt`.
- The correct service was manually deployed from commit `7034bbc`; Render showed `Deploy succeeded | Live`.

**Verification:** After deployment, the user reopened the Vercel app and confirmed that workshops, bookings, booking confirmation, seat availability, and the other tested app flows were working.

### 6. Deployment and service selection lesson

There were multiple similarly named Render services. An earlier instruction initially pointed to the wrong service. The dashboard showed `cohortseat-backend-7llt` as a failed deployment and `cohortseat-backend-7rlu` as the deployed service. We checked the service URL and deployment source commit before proceeding.

- Frontend: `https://event-booking-system-973x.vercel.app/`
- Backend: `https://cohortseat-backend-7rlu.onrender.com`

### 7. Remaining submission checks

- Confirm GitHub repository visibility matches the hackathon rule: keep it private until the deadline, then make it public.
- Add this `PROMPTS.md` file at the repository root and push it.
- Complete the hackathon submission form on the official submission site.
- Before submitting, open the public frontend link in a fresh browser session and confirm the app loads.

## Reflection

The main lesson was to verify each layer independently instead of assuming a successful local build or Git push meant the whole deployment was working. We checked browser Network requests, confirmed the Authorization header, inspected Spring Security filter registration, identified the correct Render service, verified the deployment commit, and finally tested the live application flows. Some AI suggestions needed correction: the initial production API base URL was wrong for deployment, the JWT filter was missing from the security chain, the first Maven command did not work in PowerShell, and one Render service name was confused with the correct one. Each issue was resolved by checking actual code, terminal output, browser requests, and deployment status.
