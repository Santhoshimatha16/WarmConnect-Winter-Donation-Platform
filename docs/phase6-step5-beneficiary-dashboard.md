# WarmConnect Phase 6, Step 5 — Beneficiary Dashboard

## Features

The existing React/Vite frontend now includes a responsive `/beneficiary` dashboard restricted to the `BENEFICIARY` role. It greets the signed-in user and summarizes total, pending, approved, fulfilled, rejected, and cancelled requests.

Beneficiaries can submit requests for `BLANKET`, `JACKET`, or `SWEATER`, with quantity from 1 through 1,000, required delivery location up to 300 characters, and urgency `LOW`, `MEDIUM`, or `HIGH`. Requests are listed with ID, item, quantity, urgency, status, submission date, and matching information. Request details are loaded from the own-request detail endpoint. A request can be cancelled only while `PENDING` or `APPROVED` and not matched to a donation; the UI confirms cancellation before submitting.

## API integration

All calls use `src/services/beneficiaryRequestService.js` and the existing shared `apiRequest` helper, which attaches the current JWT bearer token:

| Action | Request |
|---|---|
| Create request | `POST /api/beneficiary/requests` |
| List own requests | `GET /api/beneficiary/requests` |
| Load request details | `GET /api/beneficiary/requests/{requestId}` |
| Cancel an eligible request | `PATCH /api/beneficiary/requests/{requestId}/cancel` |

Creation sends exactly `itemType`, `quantity`, `deliveryLocation`, and `urgency`. Beneficiary identity is derived by the backend from the JWT; no beneficiary ID is sent. The frontend does not call admin approval, rejection, matching, or fulfillment endpoints. Backend ownership checks and lifecycle validation remain authoritative, and API errors are displayed.

## Routing and verification

Only authenticated `BENEFICIARY` sessions can access `/beneficiary`. Login and already-authenticated guest-route redirects send beneficiaries there; donor and volunteer routes and redirects are retained.

Checks run from `frontend/`:

```powershell
npm run lint
npm run build -- --outDir <temporary-directory> --emptyOutDir
```

Lint passed with no warnings. The production build passed with output directed to a temporary directory, leaving generated `frontend/dist` unchanged. `git diff --check` passed. The UI has not been validated against a running backend or through browser-based end-to-end tests.
