# Phase 7 Step 1B: Frontend Pickup Scheduling

## Implementation

The existing ADMIN dashboard now includes a Pickup Schedule section. Admins can schedule eligible assigned donations with a future, minute-aligned date and time, review schedule status and pickup details from the existing donations response, and handle scheduling conflicts reported by the backend.

The VOLUNTEER dashboard now lists the authenticated volunteer's pickup schedules and supports the backend workflow `SCHEDULED -> IN_PROGRESS -> COMPLETED`. Successful updates refresh the schedule and assigned-donation history. The legacy direct-pickup action is hidden for active scheduled donations.

Both dashboards use the shared authenticated API helper through `pickupScheduleService.js`; existing role-protected routes continue to enforce ADMIN and VOLUNTEER access.

## Backend API contracts used

| Role | Method and path | Request | Use |
|---|---|---|---|
| ADMIN | `POST /api/admin/donations/{donationId}/pickup-schedule` | `{ "scheduledAt": "<ISO-8601 offset date-time>" }` | Schedule an eligible assigned donation |
| VOLUNTEER | `GET /api/volunteers/me/pickup-schedule` | None | List the authenticated volunteer's schedules |
| VOLUNTEER | `PATCH /api/volunteers/me/pickup-schedule/{donationId}/status` | `{ "status": "IN_PROGRESS" }` or `{ "status": "COMPLETED" }` | Progress an assigned schedule |

Schedule responses provide the donation ID, item type, quantity, pickup location, volunteer ID, donation status, scheduled time, and schedule status. The admin view uses the existing ADMIN donations list to display schedules; no separate admin schedule-list endpoint is defined.

There is no standalone schedule-cancellation API. The admin UI uses the existing donation status endpoint to return a scheduled donation to `AVAILABLE` (or cancel the donation where allowed); the backend owns the corresponding schedule-state change and validates lifecycle conditions. Volunteers cannot cancel schedules.

## Verification

- `npm run lint` — passed.
- `npm run build -- --outDir <temporary directory> --emptyOutDir` — passed; output is outside `frontend/dist`.
- `git diff --check` — passed.
- Development server startup and root-page HTTP response were verified. A mocked dashboard API/browser workflow did not complete because the browser received an API `502`; end-to-end integration against a running backend is therefore not verified here.

## Limitations

- Actual scheduling, volunteer status transitions, and backend conflict behavior require the backend to be running with a local/test profile. No live AWS writes or infrastructure changes were performed.
- The admin schedule view derives schedule information from the existing donations response because the backend has no separate admin schedule-list endpoint.
- Assigned volunteer information is displayed from the schedule response's `volunteerId`; the API does not include a separate volunteer display name in that response.
