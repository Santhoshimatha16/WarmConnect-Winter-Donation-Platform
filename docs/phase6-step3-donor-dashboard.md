# WarmConnect Phase 6, Step 3 — Donor Dashboard

## Implemented features

The existing React/Vite frontend now has a responsive `/donor` workspace for authenticated `DONOR` accounts. It welcomes the signed-in user using the email returned by the backend, summarizes the donor's donation history, supports donation creation and updates, and lists donation IDs, item types, quantities, pickup locations, statuses, and creation dates. Empty, loading, field-validation, success, and API error states are shown. Cancellation requires browser confirmation.

The dashboard reuses the existing authentication context, route guard, shared API helper, buttons, form fields, alerts, and loading indicator. The login flow directs donors to `/donor`; other roles keep their existing account/return-path behavior. A role guard redirects authenticated non-donors to `/account`.

## API integration

All donation calls use `src/services/donationService.js` and the shared `apiRequest` helper, which attaches the current bearer token:

| Action | Request |
|---|---|
| Load donor history | `GET /api/donations/mine` |
| Create donation | `POST /api/donations` |
| Update donation | `PUT /api/donations/{id}` |
| Cancel donation | `POST /api/donations/{id}/cancel` |

Creation and update send exactly `itemType`, `quantity`, and `pickupLocation`. The frontend never sends `donorId` or `donorName`, and does not call the administrative status endpoint. The backend derives the donor identity from the JWT and enforces ownership and state transitions.

After a successful create, update, or cancellation, the dashboard refreshes its history and recalculates summary cards for total, available, assigned, picked-up, distributed, and cancelled donations.

## State and matching limitation

The backend's `Donation` response intentionally omits `matchedRequestId`, so the frontend cannot independently determine whether an `AVAILABLE` donation has been reserved for an approved beneficiary request. The dashboard offers edit/cancel controls for `AVAILABLE` records; the backend's conditional writes remain authoritative and reject matched records with a conflict. The dashboard surfaces that API error without changing the donation. A future API response could expose a non-sensitive `matched` flag to let the UI hide those controls before submission.

The list endpoint returns all records in a single response, so the dashboard summary and history reflect the list returned by the backend. No frontend or backend pagination was added.

## Verification

Checks run from `frontend/`:

```powershell
npm run lint
npm run build -- --outDir <temporary-directory> --emptyOutDir
```

Both checks passed. The production build output was directed to a temporary directory, leaving generated `frontend/dist` untouched. `git diff --check` also passed. No backend code or dependencies were changed by this step. No automated frontend test script or browser-based end-to-end verification was run.
