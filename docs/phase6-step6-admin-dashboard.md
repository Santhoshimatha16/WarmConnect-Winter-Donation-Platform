# WarmConnect Phase 6, Step 6 — Admin Dashboard

## Features

The existing React/Vite frontend now provides a responsive `/admin` workspace for `ADMIN` accounts. A sidebar switches between Overview, Donations, Volunteers, and Beneficiary requests. Summary metrics are calculated from the existing admin donation, volunteer-profile, and beneficiary-request list responses; no statistics or aggregate endpoint are invented.

Administrators can search and filter donations, load donation details, review assigned volunteer IDs, update donation state through valid lifecycle transitions, and request eligible volunteers for available donations. Volunteer management lists profile availability, service areas, and assignment capacity; provisions volunteer accounts and edits profiles using the backend DTO fields. Beneficiary-request management supports pending-request approval/rejection, viewing full details, loading available donation matches, matching, and fulfillment once the matched donation is reported as `DISTRIBUTED`.

Sensitive mutations ask for confirmation. Provisioned passwords are submitted to the backend and cleared from the form after success; they are not logged or displayed. Loading, empty, success, and API error states are shown, and successful operations refresh dashboard data.

## API integration

All requests use `src/services/adminDashboardService.js` and the existing shared JWT-aware `apiRequest` helper.

| Area | Methods and paths |
|---|---|
| Donations | `GET /api/donations`; `GET /api/donations/{id}`; `PATCH /api/donations/{id}/status` with `{ status }` |
| Eligible volunteers and assignment | `GET /api/admin/volunteers/eligible?pickupLocation=...`; `POST /api/admin/donations/{donationId}/assignment` with `{ volunteerId }` |
| Volunteer profiles | `GET /api/admin/volunteers`; `POST /api/admin/volunteers`; `PUT /api/admin/volunteers/{volunteerId}/profile` |
| Beneficiary requests | `GET /api/admin/beneficiary-requests`; `POST /api/admin/beneficiary-requests/{requestId}/approve`; `POST /api/admin/beneficiary-requests/{requestId}/reject` with `{ reason }`; `GET /api/admin/beneficiary-requests/{requestId}/matches`; `PUT /api/admin/beneficiary-requests/{requestId}/match` with `{ donationId }`; `POST /api/admin/beneficiary-requests/{requestId}/fulfill` |

Volunteer provisioning sends `fullName`, `email`, `phone`, `password`, `serviceAreas`, and `maxActiveAssignments`. Profile updates send `available`, `serviceAreas`, and `maxActiveAssignments`. Rejection reasons are limited to 500 characters. Donation assignment uses the dedicated assignment endpoint; it does not bypass volunteer eligibility or capacity checks. Admin status changes follow the backend donation lifecycle, and terminal statuses have no further action buttons.

The frontend restricts `/admin` to authenticated `ADMIN` sessions. The backend remains the authorization and validation boundary for all admin APIs.

## Data and API limitations

The dashboard derives counts from unpaginated list endpoints. The volunteer list response contains profile IDs and capacity fields, but not account names, email addresses, or phone numbers, so the UI displays volunteer IDs. Donation JSON omits `matchedRequestId`; an attempted cancellation of a donation reserved for a beneficiary request can therefore be rejected by the backend with a conflict, which the UI displays. Fulfillment visibility is based on the loaded donation list; the backend remains authoritative and may reject stale actions.

## Verification

Checks are run from `frontend/`:

```powershell
npm run lint
npm run build -- --outDir <temporary-directory> --emptyOutDir
```

Lint passed with no warnings. The production build passed with output directed to a temporary directory, leaving generated `frontend/dist` unchanged. `git diff --check` passed. The dashboard has not been validated against a running backend or through browser-based end-to-end tests.
