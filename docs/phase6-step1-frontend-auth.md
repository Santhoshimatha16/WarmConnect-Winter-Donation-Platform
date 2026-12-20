# Phase 6, Step 1 — Frontend Foundation and Authentication

## Implemented scope

The existing React 19 + Vite 8 application now provides a responsive WarmConnect public landing page, shared site header/footer, reusable buttons and form controls, login and registration pages, session-backed authentication context, centralized API requests, protected guest/account routes, and role-aware account navigation.

No role dashboards or backend changes are included.

## Backend contract verified

The source of truth was the backend auth controller, request/response records, JWT service/security configuration, application properties, and [REST API contracts](./api/rest-api.md).

The backend has no `server.port` override, so Spring Boot uses its default port, `8080`. The Vite development server proxies `/api` to that address by default.

| Operation | Exact request fields | Exact response fields |
|---|---|---|
| `POST /api/auth/login` | `email`, `password` | `accessToken`, `tokenType`, `expiresIn`, `userId`, `email`, `role` |
| `POST /api/auth/register` | `fullName`, `email`, `phone`, `password`, `role` | `userId`, `email`, `role` |
| `GET /api/auth/me` | Bearer JWT | `userId`, `email`, `role` |

Registration role choices are restricted in the UI to `DONOR` and `BENEFICIARY`, matching backend public-registration rules. The backend remains the authorization authority. The frontend reflects all four authenticated roles: `DONOR`, `VOLUNTEER`, `BENEFICIARY`, and `ADMIN`.

The form mirrors the backend password rules (12 or more characters, uppercase, lowercase, number, special character, and at most 72 UTF-8 bytes) and the E.164-style phone number pattern. Server-side validation remains required.

## Frontend structure

| Directory / file | Responsibility |
|---|---|
| `src/services/api.js` | Base-URL-aware fetch wrapper, bearer header attachment, and API error handling |
| `src/services/authService.js` | Login/register calls and backend response shape validation |
| `src/services/authStorage.js` | Session-scoped token/identity persistence and expiry checks |
| `src/context/AuthContext.jsx` | Login, registration, logout, session restoration, and expiry lifecycle |
| `src/components/` | Shared header/footer, brand mark, button, fields, alerts, loading state, and protected/guest route wrappers |
| `src/pages/HomePage.jsx` | Public landing page; no dashboard functionality |
| `src/pages/auth/` | Login and registration forms |
| `src/pages/AccountPage.jsx` | Generic protected account confirmation; role-specific dashboards are deferred |
| `vite.config.js` | `/api` proxy configuration for local development |

The token is stored in browser `sessionStorage`, not local storage, and is cleared on logout or expiry. Do not store API credentials, AWS credentials, or JWT signing secrets in frontend environment variables. Any `VITE_*` value is compiled into code visible to the browser.

## Environment

Copy `frontend/.env.example` to `.env.local` for local customization:

```dotenv
VITE_API_BASE_URL=/api
VITE_BACKEND_URL=http://localhost:8080
```

The root `.gitignore` ignores local environment files while allowing the example file. When setting an absolute cross-origin API URL, configure backend CORS for the chosen frontend origin before using it.

## Verification

Commands used:

```powershell
cd frontend
npm install react-router-dom
npm run lint
npm run build -- --outDir <temporary-directory> --emptyOutDir
npm run dev -- --host 127.0.0.1 --port 5173 --strictPort
```

The backend JSON contract was inspected, and the Vite server responded with HTTP 200 at its root page. Browser route interaction could not be verified because the available Playwright browser binary is not installed. Successful login/registration against a running backend was not verified; no live AWS profile or donation/request data was used by this frontend foundation.

## Known limitations

- Role-aware navigation currently identifies the signed-in role but does not expose dashboards.
- Registration returns the user to login because the backend registration response contains no JWT.
- `sessionStorage` provides tab-scoped token persistence; the backend remains responsible for validating token signature, expiry, and role.
- No live backend authentication request was made as part of build/lint verification.

## Phase 6, Step 2 — Secure Donation Ownership and Donor APIs

The backend now associates newly created donations with `donorId` from the validated JWT subject and snapshots `donorName` from the stored user profile. The donation request body accepts only `itemType`, `quantity`, and `pickupLocation`; client-supplied owner/name fields are not used.

Implemented API access:

| Endpoint | Access |
|---|---|
| `POST /api/donations` | DONOR only |
| `GET /api/donations/mine` | DONOR only; filters by JWT subject |
| `GET /api/donations` | ADMIN only |
| `GET /api/donations/{id}` | Owner DONOR or ADMIN; non-owner is returned as 404 |
| `PUT /api/donations/{id}` | Owner DONOR or ADMIN; only unmatched `AVAILABLE` donations |
| `POST /api/donations/{id}/cancel` | Owner DONOR only; only unmatched `AVAILABLE` donations |
| `PATCH /api/donations/{id}/status` | ADMIN only; existing lifecycle and volunteer-capacity handling retained |

The default DynamoDB profile requires a manually created `donorId-index` GSI on `WarmConnectDonations` (partition key `donorId`, `ALL` projection). Its name is configurable with `AWS_DYNAMODB_DONATIONS_DONOR_INDEX` (default `donorId-index`); runtime IAM requires `dynamodb:Query` on that index ARN. No AWS changes or writes were made. Legacy donations lacking `donorId` remain unowned, are excluded from donor listings, and are not backfilled or transferred to any account. `local` uses matching in-memory owner filtering and atomic state checks.

The implementation was verified using the complete backend `clean verify` suite and local/mock-based tests; no live AWS profile or frontend changes were part of Step 2.
