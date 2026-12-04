# PROMPTS.md

## AI-assisted development notes

This file records the AI-assisted work completed during development, including issues found, incorrect assumptions, and how they were addressed.

### 1. Workshop capacity update

**Prompt / goal:** Increase the capacity of the existing `Java Full Stack Workshop` from 10 seats to 100 without losing existing booking data.

**AI-assisted implementation:**
- Added a capacity setter to `WorkshopEvent` with validation so capacity cannot be below 1 or below the number of held plus confirmed seats.
- Added an event repository lookup by workshop name and organizer.
- Added a transactional service method to update the organizer's workshop capacity.
- Added an authenticated `PATCH /api/events/capacity` endpoint accepting the workshop name and new capacity.

**What needed correction / verification:**
- The first backend restart failed because the previous Spring Boot Java process was still using the H2 database file.
- We checked the process listening on port 8080, identified PID 3760 as the old Java process, stopped that process, and restarted the backend.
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

### 4. Important remaining submission work

- Deploy the app and verify the public URL works.
- Keep the GitHub repository private until the deadline, then make it public.
- Add this file to the repository root and push it.
- Complete the submission form on the assignment website.

## Reflection

The main lesson from this work was to verify each step rather than assume it succeeded: inspect the process before restarting a database-backed app, preserve the existing H2 database, confirm the authenticated API response, refresh the dashboard to verify persisted values, and check Git status before committing so local database files are not included.
