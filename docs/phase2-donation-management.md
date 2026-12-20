# Phase 2 - Donation Management

Phase 2 introduced the donation API and status lifecycle. Its persistence and transition behavior remains, with access control and donor ownership added in Phase 6 Step 2.

## Endpoints

| Method and path | Success | Missing ID | Purpose |
|---|---:|---:|---|
| `GET /api/donations/{id}` | `200 OK` | `404 Not Found` | Retrieve by `donationId` |
| `PUT /api/donations/{id}` | `200 OK` | `404 Not Found` | Replace editable details |
| `PATCH /api/donations/{id}/status` | `200 OK` | `404 Not Found` | Apply an allowed status transition |
| `POST /api/donations/{id}/cancel` | `200 OK` | `404 Not Found` | Owner cancels an available donation |

Donation creation and update use `DonationRequest`: `itemType`, `quantity`, and `pickupLocation`. Identity and donor name are not accepted from the client: `donorId` is the validated JWT subject, and `donorName` is read from the stored user profile at creation. `PUT` changes only item type, quantity, and pickup location, and only while a donation is unmatched and `AVAILABLE`.

The status body uses `DonationStatusRequest`. `status` is enum-typed, so unsupported strings fail request deserialization with `400 Bad Request`. Assignment also requires a nonblank `volunteerId`:

```json
{"status":"ASSIGNED","volunteerId":"volunteer-123"}
```

For other transitions, omit `volunteerId`; the existing assignment is preserved or cleared according to the transition rules.

## Status Lifecycle

| Current status | Allowed next status |
|---|---|
| `AVAILABLE` | `ASSIGNED`, `CANCELLED` |
| `ASSIGNED` | `PICKED_UP`, `AVAILABLE`, `CANCELLED` |
| `PICKED_UP` | `DISTRIBUTED` |
| `DISTRIBUTED` | None |
| `CANCELLED` | None |

Self-transitions and all unlisted transitions are rejected with `409 Conflict`. `AVAILABLE -> ASSIGNED` requires a nonblank volunteer ID. `ASSIGNED -> AVAILABLE` clears the volunteer ID. Every other allowed transition preserves it.

## Persistence and Concurrency

- `DynamoDBDonationRepository` remains the default; `InMemoryDonationRepository` is only used with the `local` profile.
- Detail changes use DynamoDB `UpdateItem`, set only the four editable attributes, return the updated item, and require the key to exist. This avoids replacing protected attributes or accidentally creating a missing item.
- Status changes use `UpdateItem` with a condition requiring the item to exist and its stored status to equal the status read by the service. Competing transitions cannot both succeed from the same state. A failed condition is re-read and returned as `404` if deleted or `409` if concurrently changed.
- Status and volunteer assignment changes are the only status-update attributes written. Releasing an assignment removes `volunteerId`; other transitions do not write it.
- Donor updates and cancellations use conditional writes to verify the owner and current state. The cancellation endpoint only permits an owner's unmatched `AVAILABLE -> CANCELLED` transition; the general status endpoint remains ADMIN-only and follows the existing volunteer-capacity-aware lifecycle service.
- The in-memory implementation applies updates atomically per donation ID and enforces the same transition rules.

Donor-owned reads require the manually provisioned `donorId-index` GSI on `WarmConnectDonations` (partition key `donorId`, `ALL` projection). Existing records without `donorId` remain unowned and are not backfilled. The runtime needs `dynamodb:Query` on that index ARN. No AWS table, index, IAM policy, or dependency was created or changed. Unit and controller tests use in-memory objects or mocked `DynamoDbClient`; they do not call live AWS or create donation records.

## Verification

From `backend/`, run:

```powershell
.\mvnw.cmd clean verify
```

Automated coverage includes status transitions and request validation, detail-field preservation, default/local repository selection, DynamoDB update expressions and conditional failures, controller success/validation/not-found responses, and the pre-existing API application-context check.
