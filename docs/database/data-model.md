# Data Model and DynamoDB Design

The application has donation, user, volunteer-profile, and beneficiary-request models with separate DynamoDB repositories selected by default. The `local` Spring profile uses in-memory repositories instead. DynamoDB resources and IAM permissions described here are implementation prerequisites only; this project does not create or alter them.

## Database Configuration

| Service / module | DB type | Profile | Driver / client | Connection | Migration tool |
|---|---|---|---|---|---|
| Backend default profile | DynamoDB | Default | AWS SDK for Java 2.x DynamoDB client, version 2.31.54 | `aws.region` and `aws.dynamodb.table-name` configure the owner-reported table `WarmConnectDonations` in `ap-south-1` | None found |
| Backend default profile | DynamoDB | Default | AWS SDK for Java 2.x DynamoDB client | `aws.dynamodb.users-table-name` configures `WarmConnectUsers`; `aws.dynamodb.users-email-index-name` configures `email-index` | None found |
| Backend default profile | DynamoDB | Default | AWS SDK for Java 2.x DynamoDB client | Volunteer settings configure `WarmConnectVolunteers`, its `availability-index`, and `volunteerId-index` on `WarmConnectDonations` | None found |
| Backend default profile | DynamoDB | Default | AWS SDK for Java 2.x DynamoDB client | Beneficiary request settings configure `WarmConnectBeneficiaryRequests`, `beneficiaryId-index`, and `status-index` | None found |
| Backend `local` profile | In-memory Java map | `local` | `ConcurrentHashMap`; no database driver | Process memory | None |

`DynamoDBConfig` builds a `DynamoDbClient` with the configured region and AWS SDK `DefaultCredentialsProvider`. Credentials are supplied outside source control by the SDK provider chain. No schema migration or seed data was found.

## Data Ownership per Service

| Service | Tables / entities owned | ORM framework | Caching | Notes |
|---|---|---|---|---|
| Backend | `Donation`, `User`, `VolunteerProfile`, and `BeneficiaryRequest` models; configured DynamoDB tables by default | None | None | DynamoDB repositories are default; in-memory repositories are local-profile only |
| Frontend | None | None | None | No persistence or API client found |
| Beneficiary request workflow | `BeneficiaryRequest` | None | None | DynamoDB by default; local in-memory implementation under `local` |

## Entity Model

The `Donation`, `User`, `VolunteerProfile`, and `BeneficiaryRequest` fields below are present in source. Relationships in this diagram are logical references; DynamoDB does not enforce foreign keys.

<!-- mermaid-checked: every attribute is `<type> <name> [<key>] ["<description>"]` with at most one of PK/FK/UK, no \n in descriptions, no {} in descriptions, every relationship label is double-quoted -->
```mermaid
erDiagram
    Donation {
        string donationId PK
        string donorName
        string itemType
        int quantity
        string pickupLocation
        string volunteerId FK "assigned volunteer user ID"
        string status
        string createdAt
        string beneficiaryRequestId FK "exclusive whole-donation reservation"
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
    }
    User ||--o| VolunteerProfile : "has volunteer profile"
    User ||--o{ Donation : "assigned to"
    User ||--o{ BeneficiaryRequest : "submits"
    BeneficiaryRequest ||--o| Donation : "reserves"
```

`Donation`, `User`, and `BeneficiaryRequest` are plain mutable Java classes; low-level DynamoDB repositories map their fields explicitly. The user password field stores a BCrypt hash and is excluded from JSON serialization. `UserRole` supports `DONOR`, `VOLUNTEER`, `BENEFICIARY`, and `ADMIN`. Request identity is the authenticated beneficiary user ID; DynamoDB references are logical and are not enforced as foreign keys.

`VolunteerProfile` is keyed by the corresponding VOLUNTEER user's ID. It stores availability, normalized service areas, maximum active assignments, and the current active count. The repository also writes an ISO timestamp to each stored profile item; it is not currently exposed as a model field. A profile is a separate DynamoDB item and has no enforced database foreign key to `WarmConnectUsers`.

## User Table and Email Uniqueness

`WarmConnectUsers` is a separate table; the application does not create it. Its required table partition key is `userId` (String), with no sort key. Create the `email-index` GSI with `email` (String) as its partition key and `KEYS_ONLY` projection. The repository obtains `userId` from the index and then performs a strongly consistent base-table read, keeping password hashes and profile data out of the index.

User items have `recordType=USER`. To enforce case-insensitive unique email under concurrent registrations (a GSI itself is not unique), the repository also conditionally writes an `EMAIL_RESERVATION` item in the same table transaction. Its `userId` is `EMAIL#` plus the SHA-256 hex digest of the normalized email, and it stores the owning user ID. Reservation items do not contain the `email` attribute, so they do not enter the email GSI. Registration succeeds only if both user and reservation keys are absent. Email lookup falls back to the strongly consistent reservation item when the GSI has not yet propagated a newly registered user.

No table, index, or IAM policy is created or modified by this implementation.

## Volunteer Table and Assignment Indexes

The Phase 4 repository requires the following manual AWS schema; it does not provision or alter these resources:

| Resource | Key schema | Projection / stored attributes | Access pattern |
|---|---|---|---|
| `WarmConnectVolunteers` table | Partition key `volunteerId` (String); no sort key | Profile attributes include `available`, `availabilityStatus`, `serviceAreas`, `maxActiveAssignments`, `activeAssignments`, and `createdAt` | Strongly consistent profile lookup, profile write/update, and profile scan |
| `availability-index` GSI on `WarmConnectVolunteers` | Partition key `availabilityStatus` (String); no sort key | `ALL` projection required by the current query-to-profile mapping | Find available volunteers, then filter by capacity and normalized service area |
| `volunteerId-index` GSI on `WarmConnectDonations` | Partition key `volunteerId` (String); no sort key | `ALL` projection required by the current query-to-donation mapping | List each volunteer's assigned and picked-up donations |

Assignments and capacity release use `TransactWriteItems` against the existing donations table and the new volunteer table. The donation condition checks its current status and pickup location; the profile condition checks availability, current capacity, and service-area membership. Status transitions that release an assignment decrement the profile counter in the same transaction. On profile creation, the initial active-assignment counter is seeded with a paginated strongly consistent Scan of the donations table rather than the eventually consistent volunteer GSI. This avoids stale GSI results for legacy assignments, at the cost of O(table size) reads per new profile; profile provisioning should be infrequent and larger deployments should use a controlled counter backfill/reconciliation process. Deployments must drain older application versions that can still assign donations without requiring a volunteer profile before enabling Phase 4 assignment flows. The exact pickup-location comparison is case-insensitive after trim in the service, while the donation row is protected against concurrent location edits by the transaction condition.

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
| Backend | `DynamoDBDonationRepository` (`backend/src/main/java/com/warmconnect/repository/DynamoDBDonationRepository.java`) | `save(Donation)`, `findById(String)`, `findAll()`, `updateDetails(...)`, `updateStatus(...)` | Put, get, scan all pages, partially update editable fields, and conditionally transition status |
| Backend | `DynamoDBUserRepository` (`backend/src/main/java/com/warmconnect/repository/DynamoDBUserRepository.java`) | `save(User)`, `findById(String)`, `findByEmail(String)` | Transactionally store user and unique-email reservation; read by partition key or email GSI |
| Backend | `DynamoDBVolunteerRepository` (`backend/src/main/java/com/warmconnect/repository/DynamoDBVolunteerRepository.java`) | `createProfile(...)`, `findProfile(...)`, `updateProfile(...)`, `findEligibleProfiles(...)`, `assignDonation(...)`, `transitionDonation(...)`, `findAssignedDonations(...)` | Manage volunteer profiles; query availability/assignment indexes; atomically assign donations and account for capacity |
| Backend | `DynamoDBBeneficiaryRequestRepository` (`backend/src/main/java/com/warmconnect/repository/DynamoDBBeneficiaryRequestRepository.java`) | `findByBeneficiaryId(...)`, `findAll(...)`, `approve(...)`, `reject(...)`, `cancel(...)`, `matchDonation(...)`, `fulfill(...)` | Query beneficiary/status indexes; conditionally review/cancel/fulfill; atomically reserve a donation |

The donation repository has no secondary-index query methods or batching. `findAll()` and available-donation discovery use paginated DynamoDB scans; the public list APIs currently return all results in one response. Detail updates use an existence condition and only set the four editable fields. Status updates condition on the expected existing status, preventing stale concurrent transitions. The user repository queries `email-index`, then performs a strongly consistent user-ID read; registration uses DynamoDB `TransactWriteItems` for atomic user and email-reservation creation. The volunteer repository uses transactions for assignment and capacity-release consistency, paginated GSI queries for eligible profiles and volunteer-owned donations, and a paginated strongly consistent donations-table scan to initialize capacity when a profile is created. The request repository uses paginated GSI queries for beneficiary/status views and a transaction for cross-table donation reservation.

Donation status values and transitions are documented in [Phase 2 Donation Management](../phase2-donation-management.md). Request lifecycle and deployment details are documented in [Phase 5 Beneficiary Requests](../phase5-beneficiary-requests.md).

## Caching Strategy

No cache provider or cache annotations are configured. Under `local`, the `ConcurrentHashMap` is the repository's in-memory persistence store, not a separate cache in front of DynamoDB.

## Data Ownership Boundaries

The current application has a single backend domain and no cross-service data access. The default repository uses DynamoDB; the `local` repository is process-local. DynamoDB table existence, IAM permissions, encryption settings, and production access patterns were not checked against AWS.

### Data Classification & Sensitivity

| Entity | Sensitive fields | Classification | Controls evidenced in source |
|---|---|---|---|
| `Donation` | `donorName`, `pickupLocation` | PII / location data | No masking or field-level encryption found; donation routes have no ownership checks |
| `Donation` | `volunteerId` | User-linked identifier | No access controls found |
| `User` | `fullName`, `email`, `phone` | PII | Password is BCrypt-hashed; transport/database encryption, masking, and field-level controls depend on deployment and were not verified |
| `User` | `passwordHash` | Authentication secret verifier | BCrypt hash only; never returned by auth APIs; direct table access must be restricted |
| `VolunteerProfile` | `volunteerId`, `serviceAreas` | User-linked identifier and location data | Volunteer endpoints require VOLUNTEER or ADMIN; AWS encryption and data retention depend on deployment and were not verified |
| `BeneficiaryRequest` | `beneficiaryId`, `deliveryLocation`, `reviewedBy`, `fulfilledBy` | PII reference and location data | Beneficiary role plus JWT-subject ownership; admin review requires ADMIN; AWS encryption and retention were not verified |

No payment-card data or health data was found in the current model. AWS-managed encryption-at-rest and IAM settings cannot be confirmed from repository files. Protect donation and request data with authorization, least-privilege access, and reviewed encryption/retention policies before production use.
