# Phase 7 Step 1: Pickup Scheduling

## Scope and implementation

Pickup scheduling is implemented in the existing Spring Boot backend. ADMIN schedules an already assigned donation; the assigned VOLUNTEER views the schedule and progresses it. The donation's existing `pickupLocation` is the schedule location, so schedule requests cannot substitute a location or volunteer.

The schedule state flow is `SCHEDULED -> IN_PROGRESS -> COMPLETED`. Completion also moves the donation from `ASSIGNED` to `PICKED_UP`. An ADMIN unassigning or cancelling an assigned donation cancels its active schedule. The existing volunteer pickup endpoint remains valid for unscheduled donations and may complete a schedule only after it has moved to `IN_PROGRESS`.

All scheduled windows are one hour. `scheduledAt` must be a future ISO-8601 offset date-time with zero seconds and nanoseconds. The schedule time is stored as a UTC `Instant`.

## API

| Method and path | Access | Contract |
|---|---|---|
| `POST /api/admin/donations/{donationId}/pickup-schedule` | ADMIN | Body: `{"scheduledAt":"<future ISO-8601 offset date-time>"}`. Returns `201` and `PickupScheduleResponse`. |
| `GET /api/volunteers/me/pickup-schedule` | VOLUNTEER | Returns the authenticated volunteer's non-cancelled schedules, ordered by scheduled time. |
| `PATCH /api/volunteers/me/pickup-schedule/{donationId}/status` | Assigned VOLUNTEER | Body: `{"status":"IN_PROGRESS"}` or `{"status":"COMPLETED"}` according to the current schedule state. Returns the updated `PickupScheduleResponse`. |

`PickupScheduleResponse` contains `donationId`, `itemType`, `quantity`, `pickupLocation`, `volunteerId`, `donationStatus`, `scheduledAt`, and `pickupScheduleStatus`. It does not expose donor identity. Invalid input returns `400`; missing or non-owned volunteer records return `404`; ineligible donations, overlapping windows, or invalid/stale transitions return `409`. Authentication and role failures return `401` or `403`.

## Persistence and concurrency

No AWS resource or IAM policy is created or changed by the implementation.

- The existing donation item stores `pickupScheduledAt` and `pickupScheduleStatus`.
- The existing volunteer profile item stores `pickupScheduleSlots`, a DynamoDB String Set. A schedule reserves 60 consecutive UTC epoch-minute tokens.
- A `TransactWriteItems` operation conditionally updates the donation and reserves the volunteer's time-slot tokens together. Any occupied token rejects the complete operation, preventing concurrent overlapping schedules for a volunteer.
- Completing a schedule or ADMIN unassignment/cancellation transactionally removes its tokens. Schedule state and donation lifecycle changes are condition-checked.
- The `local` profile applies the same one-hour overlap checks and status transitions while synchronizing operations in memory.
- The existing `volunteerId-index` GSI with `ALL` projection supports reading assigned donations and their schedule fields; no additional GSI is required.

### Deployment prerequisites

Use the existing donation and volunteer tables and indexes. The runtime role must retain `UpdateItem` access to both tables and `TransactWriteItems` access scoped to both table ARNs, as already needed for assignment and capacity updates. Review these permissions in the target account before deployment; no live AWS requests or writes were performed. Existing volunteer profile items need no migration; the String Set attribute is added when a schedule is reserved. Deploy the new version to all instances before enabling schedules so older instances do not transition donations without releasing reserved slots. Operators should reconcile manually altered or stale slot sets before enabling scheduling.

## Tests and verification

The automated tests cover one-hour overlap rejection, concurrent in-memory reservations, completion and slot release, DynamoDB transaction conditions and slot-set updates using a mocked client, and local-profile API authorization, date validation, ownership, duplicate/conflicting schedules, valid and invalid progress transitions, and compatibility with the existing volunteer pickup route.

Verification:

- `.\mvnw.cmd clean verify` from `backend/`: **passed**, 122 tests, 0 failures, 0 errors, 0 skipped.
- `git diff --check`: **passed**.
- Tests use local repositories or mocked DynamoDB clients. No live AWS writes or infrastructure changes were performed.
