# WarmConnect Phase 6, Step 4 — Volunteer Dashboard

## Implemented features

The existing React/Vite frontend now provides a responsive `/volunteer` workspace restricted to authenticated users with role `VOLUNTEER`. The dashboard greets the signed-in volunteer, summarizes total active assignments, assigned and picked-up donations, and profile completion, and shows the volunteer's own profile and assigned donations.

Volunteers can create or update their profile using the backend-defined fields: `available`, `serviceAreas`, and `maxActiveAssignments`. The service area editor accepts one area per line. The UI validates 1–50 non-empty areas (each at most 100 characters), an integer assignment capacity from 1–50, and prevents reducing capacity below the current active assignment count. Existing backend validation and conflict handling remain authoritative.

Donation cards display donation ID, item type, quantity, pickup location, status, and creation date. Only donations in `ASSIGNED` status offer a pickup action. The action asks for confirmation, calls the volunteer pickup API, then refreshes both the donation list and profile capacity. `PICKED_UP` donations remain visible but cannot be picked up again.

## API integration

Calls use `src/services/volunteerService.js` and the existing shared `apiRequest` helper, which attaches the current JWT bearer token:

| Action | Request |
|---|---|
| Read own profile | `GET /api/volunteers/me/profile` |
| Create own profile | `POST /api/volunteers/me/profile` |
| Update own profile | `PUT /api/volunteers/me/profile` |
| List own active assigned donations | `GET /api/volunteers/me/donations` |
| Confirm pickup | `POST /api/volunteers/me/donations/{donationId}/pickup` |

Profile create/update sends only `available`, `serviceAreas` (a JSON string array), and `maxActiveAssignments`. Donation identity and volunteer identity are not supplied by the UI. A `404` from the own-profile GET is treated as an uncreated profile and presents the create form; other API errors are displayed. No admin listing, provisioning, or assignment endpoints are used.

## Routing and authorization

The route guard allows only `VOLUNTEER` sessions at `/volunteer`; unauthenticated users are sent to login, and authenticated users with other roles are sent to `/account`. Volunteer login and already-authenticated guest-route redirects lead to `/volunteer`. The shared navigation links volunteers to “My assignments”. Existing donor routing and behavior are retained.

## Verification

Checks run from `frontend/`:

```powershell
npm run lint
npm run build -- --outDir <temporary-directory> --emptyOutDir
```

Lint passed with no warnings. The production build passed with output directed to a temporary directory, so generated `frontend/dist` was not changed. `git diff --check` passed. The frontend was not run against a live backend, so end-to-end API behavior has not been verified.
