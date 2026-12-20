# Data Model and DynamoDB Design

The application has donation, user, volunteer-profile, beneficiary-request, and notification models with separate DynamoDB repositories selected by default. The `local` Spring profile uses in-memory repositories instead. DynamoDB resources and IAM permissions described here are implementation prerequisites only; this project does not create or alter them.

## Database Configuration

| Service / module | DB type | Profile | Driver / client | Connection | Migration tool |
|---|---|---|---|---|---|
| Backend default profile | DynamoDB | Default | AWS SDK for Java 2.x DynamoDB client, version 2.31.54 | `aws.region` and `aws.dynamodb.table-name` configure the owner-reported table `WarmConnectDonations` in `ap-south-1` | None found |
| Backend default profile | DynamoDB | Default | AWS SDK for Java 2.x DynamoDB client | `aws.dynamodb.users-table-name` configures `WarmConnectUsers`; `aws.dynamodb.users-email-index-name` configures `email-index` | None found |
| Backend default profile | DynamoDB | Default | AWS SDK for Java 2.x DynamoDB client | Volunteer settings configure `WarmConnectVolunteers`, its `availability-index`, and `volunteerId-index` on `WarmConnectDonations` | None found |
| Backend default profile | DynamoDB | Default | AWS SDK for Java 2.x DynamoDB client | Beneficiary request settings configure `WarmConnectBeneficiaryRequests`, `beneficiaryId-index`, and `status-index` | None found |
| Backend default profile | DynamoDB | Default | AWS SDK for Java 2.x DynamoDB client | `aws.dynamodb.notifications-table-name` configures `WarmConnectNotifications` | None found |
| Backend `local` profile | In-memory Java map | `local` | `ConcurrentHashMap`; no database driver | Process memory | None |

`DynamoDBConfig` builds a `DynamoDbClient` with the configured region and AWS SDK `DefaultCredentialsProvider`. Credentials are supplied outside source control by the SDK provider chain. No schema migration or seed data was found.

## Data Ownership per Service

| Service | Tables / entities owned | ORM framework | Caching | Notes |
|---|---|---|---|---|
| Backend | `Donation`, `User`, `VolunteerProfile`, `BeneficiaryRequest`, and `Notification` models; configured DynamoDB tables by default | None | None | DynamoDB repositories are default; in-memory repositories are local-profile only |
| Frontend | None | None | None | Uses the shared API client; no client-side database or persistent notification cache |
| Beneficiary request workflow | `BeneficiaryRequest` | None | None | DynamoDB by default; local in-memory implementation under `local` |

## Entity Model

The `Donation`, `User`, `VolunteerProfile`, `BeneficiaryRequest`, and `Notification` fields below are present in source. Relationships in this diagram are logical references; DynamoDB does not enforce foreign keys.

<!-- mermaid-checked: every attribute is `<type> <name> [<key>] ["<description>"]` with at most one of PK/FK/UK, no \n in descriptions, no {} in descriptions, every relationship label is double-quoted -->
```mermaid
erDiagram
    Donation {
        string donationId PK
        string donorId FK "authenticated donor user ID; absent on legacy items"
        string donorName
        string itemType
        int quantity
        string pickupLocation
        string volunteerId FK "assigned volunteer user ID"
        string status
        string createdAt
        string pickupScheduledAt
        string pickupScheduleStatus
        string beneficiaryRequestId FK "exclusive whole-donation reservation"
        string imageKey "private S3 object reference; omitted from JSON"
    }
    User {
        string userId PK
        string fullName
        string email UK
        string passwordHash
        string phone
        string role
        boolean enabled
        string createdAt
    }
    VolunteerProfile {
        string volunteerId PK "also FK to User"
        boolean available
        string serviceAreas
        int maxActiveAssignments
        int activeAssignments
        string pickupScheduleSlots "DynamoDB string set of active minute tokens"
    }
    BeneficiaryRequest {
        string requestId PK
        string beneficiaryId FK
        string itemType
        int quantity
        string deliveryLocation
        string urgency
        string status
        string createdAt
        string updatedAt
        string reviewedBy FK
        string reviewedAt
        string rejectionReason
        string matchedDonationId FK
        string fulfilledBy FK
        string fulfilledAt
        string imageKey "private S3 object reference; omitted from JSON"
    }
    Notification {
        string recipientId PK "authenticated recipient user ID"
        string notificationId PK "deterministic event and recipient identifier"
        string type
        string title
        string message
        string referenceType
        string referenceId
        string createdAt
        string readAt
    }
    User ||--o| VolunteerProfile : "has volunteer profile"
    User ||--o{ Donation : "donates"
    User ||--o{ Donation : "volunteer assignment"
    User ||--o{ BeneficiaryRequest : "submits"
    User ||--o{ Notification : "receives"
    BeneficiaryRequest ||--o| Donation : "reserves"
```

`Donation`, `User`, and `BeneficiaryRequest` are plain mutable Java classes; low-level DynamoDB repositories map their fields explicitly. Each newly created donation stores the authenticated donor `userId` in `donorId`; `donorName` is a snapshot from that user's stored `fullName`. The user password field stores a BCrypt hash and is excluded from JSON serialization. `UserRole` supports `DONOR`, `VOLUNTEER`, `BENEFICIARY`, and `ADMIN`. Request identity is the authenticated beneficiary user ID; DynamoDB references are logical and are not enforced as foreign keys.

`VolunteerProfile` is keyed by the corresponding VOLUNTEER user's ID. It stores availability, normalized service areas, maximum active assignments, and the current active count. The repository also writes an ISO timestamp to each stored profile item; it is not currently exposed as a model field. A profile is a separate DynamoDB item and has no enforced database foreign key to `WarmConnectUsers`.

Donation and beneficiary-request records may contain an optional `imageKey` string referencing a private S3 object. The object bytes are never stored in DynamoDB, and API responses expose only `imageAvailable`; object keys are excluded from JSON. The S3 bucket and its encryption, public-access blocking, logging, and IAM configuration are deployment prerequisites and are not created by this application.

## Notification Table and Access Patterns

`WarmConnectNotifications` is configured with `AWS_DYNAMODB_NOTIFICATIONS_TABLE` (default `WarmConnectNotifications`). Create the table with string partition key `recipientId` and string sort key `notificationId`; no GSI is required. Each notification stores its type, title, message, optional entity reference, creation timestamp, and optional read timestamp. Neither user identifiers nor notification content are accepted from notification API request bodies.

User notification lists and unread counts query the `recipientId` partition. Mark-read updates are conditioned on both key attributes and the absence of `readAt`; mark-all-read applies the same conditional update per unread item. Stable event/recipient-derived IDs plus conditional puts prevent duplicate event records where possible. The local profile stores copies in a concurrent in-memory map.

The application role needs `dynamodb:PutItem`, `dynamodb:Query`, `dynamodb:GetItem`, and `dynamodb:UpdateItem` on the notification table ARN. New donation and beneficiary-request alerts are also delivered to enabled admins; resolving those recipients currently uses a paginated `Scan` of the users table, so `dynamodb:Scan` on the configured users table ARN is an additional deployment prerequisite. Scope both resource permissions to the specific table ARNs and do not grant them to browser clients. No table is created and no live AWS writes or IAM changes are part of this implementation.

Unread counts use DynamoDB Query filter expressions and consume reads proportional to the recipient's notification history. The list API is unpaginated, and admin recipient discovery scans the user table per submission event; for larger deployments, add pagination/retention and a dedicated admin-recipient index or event-driven fan-out before notification volume grows.

## User Table and Email Uniqueness

`WarmConnectUsers` is a separate table; the application does not create it. Its required table partition key is `userId` (String), with no sort key. Create the `email-index` GSI with `email` (String) as its partition key and `KEYS_ONLY` projection. The repository obtains `userId` from the index and then performs a strongly consistent base-table read, keeping password hashes and profile data out of the index.

User items have `recordType=USER`. To enforce case-insensitive unique email under concurrent registrations (a GSI itself is not unique), the repository also conditionally writes an `EMAIL_RESERVATION` item in the same table transaction. Its `userId` is `EMAIL#` plus the SHA-256 hex digest of the normalized email, and it stores the owning user ID. Reservation items do not contain the `email` attribute, so they do not enter the email GSI. Registration succeeds only if both user and reservation keys are absent. Email lookup falls back to the strongly consistent reservation item when the GSI has not yet propagated a newly registered user.

No table, index, or IAM policy is created or modified by this implementation.

## Donation Ownership Index

The existing `WarmConnectDonations` table keeps its `donationId` (String) partition key. Configure a new `donorId-index` GSI with `donorId` (String) as its partition key, no sort key, and `ALL` projection. The application queries it for `GET /api/donations/mine`; the configured index name is `aws.dynamodb.donations-donor-index-name` and can be overridden with `AWS_DYNAMODB_DONATIONS_DONOR_INDEX`. GSI queries are eventually consistent and paginated internally.

New records persist `donorId`. Existing records without the attribute are absent from this GSI and remain unowned: they are never automatically attributed to an account, cannot appear in donor-owned results, and remain accessible only through ADMIN-authorized operations. No backfill is required or performed. The deployment must create the index and wait until it is ACTIVE before enabling donor-owned list requests. Add `dynamodb:Query` permission scoped to the `WarmConnectDonations/donorId-index` ARN to the runtime IAM policy; existing table `PutItem`, `GetItem`, `Scan`, and `UpdateItem` permissions remain required. No AWS infrastructure or IAM policy was changed.

## Volunteer Table and Assignment Indexes

The Phase 4 repository requires the following manual AWS schema; it does not provision or alter these resources:

| Resource | Key schema | Projection / stored attributes | Access pattern |
|---|---|---|---|
| `WarmConnectVolunteers` table | Partition key `volunteerId` (String); no sort key | Profile attributes include `available`, `availabilityStatus`, `serviceAreas`, `maxActiveAssignments`, `activeAssignments`, and `createdAt` | Strongly consistent profile lookup, profile write/update, and profile scan |
| `availability-index` GSI on `WarmConnectVolunteers` | Partition key `availabilityStatus` (String); no sort key | `ALL` projection required by the current query-to-profile mapping | Find available volunteers, then filter by capacity and normalized service area |
| `volunteerId-index` GSI on `WarmConnectDonations` | Partition key `volunteerId` (String); no sort key | `ALL` projection required by the current query-to-donation mapping | List each volunteer's assigned and picked-up donations |

Assignments, capacity release, and pickup-slot reservation/release use `TransactWriteItems` against the existing donations and volunteer tables. The donation condition checks its current status, assigned volunteer, and pickup location; the profile condition checks availability, current capacity, service-area membership, or absence of conflicting pickup-slot tokens as appropriate. Status transitions that release an assignment decrement the profile counter in the same transaction. On profile creation, the initial active-assignment counter is seeded with a paginated strongly consistent Scan of the donations table rather than the eventually consistent volunteer GSI. This avoids stale GSI results for legacy assignments, at the cost of O(table size) reads per new profile; profile provisioning should be infrequent and larger deployments should use a controlled counter backfill/reconciliation process. Deployments must drain older application versions that can still assign donations without requiring a volunteer profile before enabling Phase 4 assignment flows. Eligible discovery normalizes service-area phrases and pickup-location text (Unicode normalization, diacritic removal, case folding, punctuation separation, and whitespace collapse), then checks for a whole-phrase match in the location text. During assignment, the repository reads the profile to identify a matching stored service-area value and conditions the atomic capacity update on that exact value still being present, so a concurrent area edit cannot invalidate the check. No table or index changes are required.

### Pickup Schedule Storage

Pickup time and status are stored on the existing donation item as `pickupScheduledAt` (ISO-8601 UTC instant) and `pickupScheduleStatus`. The donation's existing `pickupLocation` is the schedule location; no duplicate location attribute is written. On the existing volunteer profile item, `pickupScheduleSlots` is a DynamoDB String Set containing 60 consecutive UTC epoch-minute tokens for each active one-hour schedule. The donation update and all 60 slot reservations are conditional and transactional, so overlapping schedules for the same volunteer cannot both succeed. `COMPLETED` and admin cancellation/unassignment remove the tokens transactionally. The local repository enforces the same interval overlap semantics without a separate persistence structure.

No new table, GSI, stream, or TTL is required. Deployment must ensure the runtime role can `UpdateItem` the existing donation and volunteer tables and call `TransactWriteItems` scoped to both table ARNs; these are the same table operations already needed for assignment and capacity updates. No IAM policy or AWS resource was changed. Manually altered or incomplete profile slot sets may need operator reconciliation before scheduling is re-enabled.

Required deployment permissions include `GetItem`, `PutItem`, `UpdateItem`, `Scan`, and `Query` for the volunteer table/index, `Query` for the donations volunteer GSI, and `TransactWriteItems` for both table ARNs. Existing donation operations also require their currently configured access. The IAM policy should scope index queries to the relevant table/index ARNs and should not grant table-management actions unless separately required by deployment tooling. Validate the final policy in the target account; no IAM changes were made here.

## Beneficiary Request Table and Access Patterns

The implementation uses a separate `WarmConnectBeneficiaryRequests` table; the existing donation table and its `donationId` key remain unchanged. The application does not create the request table or its indexes.

| Resource | Required key schema | Access pattern |
|---|---|---|
| `WarmConnectBeneficiaryRequests` | Partition key `requestId` (String), no sort key | Strongly consistent lookup and conditional lifecycle updates |
| `beneficiaryId-index` GSI | Partition key `beneficiaryId` (String), `ALL` projection | List a beneficiary's requests |
| `status-index` GSI | Partition key `status` (String), `ALL` projection | List requests by status for review |

Request records contain `requestId`, `beneficiaryId`, item and quantity, delivery location, urgency, status, and timestamps. Review metadata includes reviewer ID, review time, and optional rejection reason. Matching and fulfillment metadata contain the donation ID and fulfillment actor/time.

The selected matching policy is **exclusive whole-donation reservation**. A donation must be `AVAILABLE`, match the requested item type, and have quantity at least equal to the request. A DynamoDB `TransactWriteItems` operation conditionally updates both the existing donation row (`beneficiaryRequestId`) and approved request (`matchedDonationId`) atomically. The entire donation is reserved for one request; excess quantity is not reallocated. A matched donation continues through the existing volunteer assignment and distribution lifecycle. The request becomes `FULFILLED` only after the matched donation reaches `DISTRIBUTED`.

Candidate discovery uses a paginated scan of `WarmConnectDonations` because the existing table has no item-type GSI. The transaction conditions are authoritative when candidate results become stale; the scan is correct but may be inefficient at scale. Required request-table permissions include `GetItem`, `PutItem`, `UpdateItem`, `Query`, `Scan`, and `TransactWriteItems`, with transaction permission also scoped to the donation table. No table, GSI, IAM policy, or live record was created or changed.

## Key Repository Methods

| Service | Repository | Notable methods | Purpose |
|---|---|---|---|
| Backend | `DynamoDBDonationRepository` (`backend/src/main/java/com/warmconnect/repository/DynamoDBDonationRepository.java`) | `save(Donation)`, `findById(String)`, `findByDonorId(String)`, `findAll()`, `updateDetails(...)`, `cancelAvailableDonation(...)`, `updateStatus(...)` | Persist, get, query donor GSI pages, scan all pages, conditionally edit/cancel owned donations, and conditionally transition status |
| Backend | `DynamoDBUserRepository` (`backend/src/main/java/com/warmconnect/repository/DynamoDBUserRepository.java`) | `save(User)`, `findById(String)`, `findByEmail(String)` | Transactionally store user and unique-email reservation; read by partition key or email GSI |
| Backend | `DynamoDBVolunteerRepository` (`backend/src/main/java/com/warmconnect/repository/DynamoDBVolunteerRepository.java`) | `createProfile(...)`, `findProfile(...)`, `updateProfile(...)`, `findEligibleProfiles(...)`, `assignDonation(...)`, `transitionDonation(...)`, `schedulePickup(...)`, `transitionPickupSchedule(...)`, `findAssignedDonations(...)`, `findDonationsByVolunteerId(...)` | Manage volunteer profiles; query availability/assignment indexes; atomically assign donations, account for capacity, reserve/release schedule slots, and read volunteer donation history |
| Backend | `DynamoDBBeneficiaryRequestRepository` (`backend/src/main/java/com/warmconnect/repository/DynamoDBBeneficiaryRequestRepository.java`) | `findByBeneficiaryId(...)`, `findAll(...)`, `approve(...)`, `reject(...)`, `cancel(...)`, `matchDonation(...)`, `fulfill(...)` | Query beneficiary/status indexes; conditionally review/cancel/fulfill; atomically reserve a donation (treats both `ConditionalCheckFailed` and `TransactionConflict` as conflicts) |
| Backend | `DynamoDBNotificationRepository` (`backend/src/main/java/com/warmconnect/repository/DynamoDBNotificationRepository.java`) | `createIfAbsent(...)`, `findByRecipientId(...)`, `markRead(...)`, `countUnread(...)` | Write deduplicated events and query/update only a recipient's partition |

> **Phase 8 parity update:** `DynamoDBVolunteerRepository.toDonation` now maps `beneficiaryRequestId` (`matchedRequestId`) and `imageKey` (`isImageAvailable()`) from DynamoDB items so post-transition responses and beneficiary `DONATION_DISTRIBUTED` notifications stay consistent with the `local` profile. `InMemoryNotificationRepository.markRead` now returns `Optional.empty()` when already read, matching DynamoDB conditional updates.

## Statistics and Data Access

Statistics are computed from existing donation, beneficiary-request, user, and volunteer repositories at request time. There is no statistics entity, table, GSI, cache, or scheduled materialization. Donor and beneficiary totals query their existing owner indexes; volunteer history queries the existing donations `volunteerId-index` without excluding completed/distributed records. The admin endpoint reads all donation and beneficiary-request pages and counts enabled volunteer IDs from the existing user repository.

The admin endpoint requires existing paginated `Scan` access to the donations, beneficiary-request, and users tables. The volunteer endpoint requires `Query` access to the donations `volunteerId-index`. These access patterns reuse current tables/indexes; no AWS resource or IAM change is made by this feature. Scans read data proportional to the table contents, so platform-wide counts can increase DynamoDB read consumption and response latency as tables grow. For high-volume production use, consider a separately reviewed aggregation/index strategy with consistency and reconciliation requirements defined before provisioning resources.

Metric semantics: donation item-type breakdowns count donation records (not summed item quantity); schedule totals count donation records with a stored schedule timestamp, representing the current/latest schedule rather than historical reschedules; completed distributions count donations with `DISTRIBUTED` status. Volunteer completed pickups count records marked schedule `COMPLETED` or whose donation status is `PICKED_UP`/`DISTRIBUTED`, covering scheduled and unscheduled pickup flows. Upcoming pickups count only `SCHEDULED` records whose timestamp is in the future. Admin volunteer totals count enabled VOLUNTEER user accounts. Empty known status/item buckets return zero.

The donation repository uses a donorId GSI query for donor-owned lists; `findAll()` and available-donation discovery use paginated DynamoDB scans. The HTTP list APIs currently return all results in one response. Detail updates require the donation to exist, be `AVAILABLE`, be unmatched, and, for donor calls, still have the expected `donorId`; only item type, quantity, and pickup location are changed. Donor cancellation conditionally checks owner, `AVAILABLE` status, and unmatched state in the same update. Status updates condition on expected state, preventing stale concurrent transitions. The user repository queries `email-index`, then performs a strongly consistent user-ID read; registration uses DynamoDB `TransactWriteItems` for atomic user and email-reservation creation. The volunteer repository uses transactions for assignment, capacity-release, and schedule-slot consistency; it uses paginated GSI queries for eligible profiles and volunteer-owned donations, and a paginated strongly consistent donations-table scan to initialize capacity when a profile is created. The request repository uses paginated GSI queries for beneficiary/status views and a transaction for cross-table donation reservation.

Donation status values and transitions are documented in [Phase 2 Donation Management](../phase2-donation-management.md). Request lifecycle and deployment details are documented in [Phase 5 Beneficiary Requests](../phase5-beneficiary-requests.md).

## Caching Strategy

No cache provider or cache annotations are configured. Under `local`, the `ConcurrentHashMap` is the repository's in-memory persistence store, not a separate cache in front of DynamoDB.

## Data Ownership Boundaries

The current application has a single backend domain and no cross-service data access. The default repository uses DynamoDB; the `local` repository is process-local. DynamoDB table existence, IAM permissions, encryption settings, and production access patterns were not checked against AWS.

### Data Classification & Sensitivity

| Entity | Sensitive fields | Classification | Controls evidenced in source |
|---|---|---|---|
| `Donation` | `donorId`, `donorName`, `pickupLocation` | PII reference / location data | Donor ownership checks for donor endpoints; collection listing and lifecycle administration are ADMIN-only; AWS encryption and masking were not verified |
| `Donation` | `volunteerId` | User-linked identifier | Volunteer workspaces return assigned donation fields only; assignment administration requires ADMIN |
| `User` | `fullName`, `email`, `phone` | PII | Password is BCrypt-hashed; transport/database encryption, masking, and field-level controls depend on deployment and were not verified |
| `User` | `passwordHash` | Authentication secret verifier | BCrypt hash only; never returned by auth APIs; direct table access must be restricted |
| `VolunteerProfile` | `volunteerId`, `serviceAreas` | User-linked identifier and location data | Volunteer endpoints require VOLUNTEER or ADMIN; AWS encryption and data retention depend on deployment and were not verified |
| `BeneficiaryRequest` | `beneficiaryId`, `deliveryLocation`, `reviewedBy`, `fulfilledBy` | PII reference and location data | Beneficiary role plus JWT-subject ownership; admin review requires ADMIN; AWS encryption and retention were not verified |

No payment-card data or health data was found in the current model. AWS-managed encryption-at-rest and IAM settings cannot be confirmed from repository files. Protect donation and request data with authorization, least-privilege access, and reviewed encryption/retention policies before production use.
