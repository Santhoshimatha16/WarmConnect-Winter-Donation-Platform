# Phase 4 - Volunteer Management

Phase 4 adds volunteer profiles, secure volunteer provisioning, admin-controlled donation assignment, and volunteer-only assignment dashboards. It preserves the Phase 2 donation status machine and does not create or modify AWS resources.

## Features and Authorization

| Capability | Endpoint | Required role |
|---|---|---|
| Create, view, or update own profile | `POST`, `GET`, `PUT /api/volunteers/me/profile` | `VOLUNTEER` |
| View own active assignments | `GET /api/volunteers/me/donations` | `VOLUNTEER` |
| Mark own assigned donation picked up | `POST /api/volunteers/me/donations/{donationId}/pickup` | `VOLUNTEER` |
| Provision a volunteer account and profile | `POST /api/admin/volunteers` | `ADMIN` |
| List and update volunteer profiles | `GET /api/admin/volunteers`, `PUT /api/admin/volunteers/{volunteerId}/profile` | `ADMIN` |
| Find eligible volunteers | `GET /api/admin/volunteers/eligible?pickupLocation=...` | `ADMIN` |
| Assign a donation | `POST /api/admin/donations/{donationId}/assignment` | `ADMIN` |
| Perform administrative status transitions | `PATCH /api/donations/{id}/status` | `ADMIN` |

`/api/volunteers/**` is restricted to the `VOLUNTEER` role and `/api/admin/**` to `ADMIN`. Controllers derive the self-service volunteer ID from the authenticated JWT subject. The service also checks the enabled VOLUNTEER user record before serving profile or assignment operations. Public registration remains restricted to `DONOR` and `BENEFICIARY`.

Profile request JSON:

```json
{
  "available": true,
  "serviceAreas": ["North"],
  "maxActiveAssignments": 3
}
```

Admin volunteer provisioning accepts `fullName`, `email`, `phone`, `password`, `serviceAreas`, and `maxActiveAssignments`; the operation creates a VOLUNTEER user, hashes the password with BCrypt, and creates an available profile. The response contains only the profile and never returns user credentials or donor names.

Successful requests return `200 OK` or `201 Created`. Invalid input returns `400`, missing or invalid authentication returns `401`, insufficient role returns `403`, absent resources return `404`, and assignment conflicts, capacity violations, or invalid lifecycle transitions return `409`.

## Eligibility, Capacity, and Assignment Lifecycle

Eligibility requires an enabled VOLUNTEER user with a profile that is available, below its configured active-assignment limit, and serves the pickup area. Service areas and donation pickup locations are trimmed and compared case-insensitively as exact strings; location coordinates, distance calculations, and partial area matching are not implemented.

| Current donation state | Allowed next state | Capacity behavior |
|---|---|---|
| `AVAILABLE` | `ASSIGNED` | Admin assignment checks eligibility, stores the volunteer's actual `userId`, and increments active count atomically |
| `ASSIGNED` | `PICKED_UP` | Only the assigned volunteer can make this transition; count remains active |
| `ASSIGNED` | `AVAILABLE` | Admin can release the assignment; clears `volunteerId` and decrements active count |
| `ASSIGNED` | `CANCELLED` | Admin can cancel; decrements active count |
| `PICKED_UP` | `DISTRIBUTED` | Admin completes distribution; decrements active count |
| `DISTRIBUTED`, `CANCELLED` | None | Terminal states |

Admin status changes that affect assignments pass through `VolunteerManagementService`; the status endpoint is no longer a direct path to repository writes. DynamoDB transactions conditionally update both donation state and volunteer capacity. Competing assignments, a concurrent availability/capacity update, or a stale donation update fail rather than exceeding capacity. The local repository synchronizes assignment and capacity updates in-process.

Marking a volunteer unavailable blocks new assignments and leaves current assignments unchanged. On profile creation, the service counts existing active donations using a paginated, strongly consistent scan of the donations table and rejects a capacity lower than the current count. This avoids relying on the eventually consistent volunteer GSI for the initial counter. The scan is O(table size), so profile provisioning is expected to be infrequent; a larger deployment should backfill/reconcile counters through a controlled migration. Deployments must also drain older application versions that can still assign donations without requiring a volunteer profile before enabling this workflow.

Volunteer dashboards return only donations assigned to the authenticated user whose states are `ASSIGNED` or `PICKED_UP`. Responses omit donor names and volunteer IDs. Attempts to mark another volunteer's donation picked up return `404`.

## DynamoDB Deployment Prerequisites

The default profile uses AWS SDK v2 with the configured region and `DefaultCredentialsProvider`. These resources and index changes must be provisioned by the AWS owner through the normal deployment process; this phase does not call AWS to create or alter them.

| Resource | Required schema |
|---|---|
| Existing `WarmConnectDonations` table | Preserve partition key `donationId` (String); add GSI `volunteerId-index` with partition key `volunteerId` (String), `ALL` projection |
| New `WarmConnectVolunteers` table | Partition key `volunteerId` (String), no sort key |
| New `availability-index` GSI on `WarmConnectVolunteers` | Partition key `availabilityStatus` (String), `ALL` projection |

Volunteer profile items store `available`, `availabilityStatus` (`AVAILABLE` or `UNAVAILABLE`), `serviceAreas`, `maxActiveAssignments`, `activeAssignments`, and `createdAt`. The repository uses the availability GSI for admin eligibility queries and the donation volunteer GSI for dashboard queries. `ALL` projection is required by the current mapping/query implementation.

Review least-privilege IAM access for `GetItem`, `PutItem`, `UpdateItem`, `Scan`, and `Query` on the volunteer table/index, `Query` on the donations volunteer GSI, and `TransactWriteItems` on both table ARNs. Existing donation permissions must continue to support the donation operations already in use. Do not grant table/index management permissions to the runtime application unless separately justified.

Assignment transaction conditions check that the donation still exists in `AVAILABLE` state and its pickup location has not changed; the volunteer record must still be available, below capacity, and contain the pickup area. Capacity-release transitions condition on donation state/volunteer ID and a positive current counter. Profile creation also requires strongly consistent `Scan` permission on `WarmConnectDonations` to seed counts for existing assignments. Provisioning must not start until both GSIs are active, runtime IAM has been reviewed, and older assignment-writing application versions have been drained.

## Initial Administrator Bootstrap

The bootstrap runner is disabled by default. To provision a first administrator in a controlled environment, enable it explicitly and provide all values through environment configuration:

| Environment variable | Purpose |
|---|---|
| `SECURITY_BOOTSTRAP_ADMIN_ENABLED` | Must be `true` to run the bootstrap |
| `SECURITY_BOOTSTRAP_ADMIN_FULL_NAME` | Initial admin's name |
| `SECURITY_BOOTSTRAP_ADMIN_EMAIL` | Initial admin's normalized email |
| `SECURITY_BOOTSTRAP_ADMIN_PHONE` | Initial admin's phone |
| `SECURITY_BOOTSTRAP_ADMIN_PASSWORD` | Strong password; encoded with the configured BCrypt encoder |
| `JWT_SECRET` | Base64 HMAC key required by the existing JWT configuration |

The bootstrap validates the supplied identity and password, does not log secrets, and is idempotent when the email already belongs to an enabled ADMIN. It fails startup if that email belongs to a non-admin or disabled account. Disable bootstrap after initial provisioning. Never use public registration or a request parameter to grant ADMIN or VOLUNTEER roles. Admins can provision VOLUNTEER accounts through the protected endpoint.

## Local Development and Verification

Use the existing `local` profile to select in-memory repositories; no AWS writes are required. The JWT signing key must still be provided as a Base64-encoded random key of at least 32 bytes. For a local PowerShell session, generate it in memory:

```powershell
$bytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes)
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)
$env:SPRING_PROFILES_ACTIVE = "local"
Push-Location backend
.\mvnw.cmd clean verify
Pop-Location
```

Tests use the `local` profile or mocked `DynamoDbClient`; they do not call live AWS or create real donations. See [REST API contracts](api/rest-api.md), [architecture](architecture/architecture.md), and [data model](database/data-model.md) for the updated endpoint matrix and repository/index design.

## Limitations and Follow-up

- Matching uses normalized whole-phrase service-area containment in pickup-location text; it is not geospatial and does not infer distances or nearby areas.
- DynamoDB production use requires manual table/GSI creation and reviewed IAM permissions.
- Existing donations remain publicly readable/writable under the Phase 2 access policy except status PATCH, which is now ADMIN-only. Donor ownership and privacy authorization require a later data-model integration.
- Volunteer active assignment lists are unpaginated at the API boundary.
- The default admin bootstrap is intended only for controlled initial provisioning; secret rotation, audit logging, and operational break-glass procedures remain deployment responsibilities.
- Tests establish conditional transaction requests and local contention behavior, but no live AWS integration test was run.
