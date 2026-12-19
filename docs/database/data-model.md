# Data Model and DynamoDB Proposal

The application now has donation and authentication user models with separate DynamoDB repositories selected by default. The `local` Spring profile uses in-memory repositories instead. The new user table, its email index, and related IAM access are deployment prerequisites and were not checked or created.

## Database Configuration

| Service / module | DB type | Profile | Driver / client | Connection | Migration tool |
|---|---|---|---|---|---|
| Backend default profile | DynamoDB | Default | AWS SDK for Java 2.x DynamoDB client, version 2.31.54 | `aws.region` and `aws.dynamodb.table-name` configure the owner-reported table `WarmConnectDonations` in `ap-south-1` | None found |
| Backend default profile | DynamoDB | Default | AWS SDK for Java 2.x DynamoDB client | `aws.dynamodb.users-table-name` configures `WarmConnectUsers`; `aws.dynamodb.users-email-index-name` configures `email-index` | None found |
| Backend `local` profile | In-memory Java map | `local` | `ConcurrentHashMap`; no database driver | Process memory | None |

`DynamoDBConfig` builds a `DynamoDbClient` with the configured region and AWS SDK `DefaultCredentialsProvider`. Credentials are supplied outside source control by the SDK provider chain. No schema migration or seed data was found.

## Data Ownership per Service

| Service | Tables / entities owned | ORM framework | Caching | Notes |
|---|---|---|---|---|
| Backend | `Donation` and `User` models; configured DynamoDB tables by default | None | None | DynamoDB repositories are default; in-memory repositories are local-profile only |
| Frontend | None | None | None | No persistence or API client found |
| Future beneficiary workflow | `BeneficiaryRequest` (proposed) | Not implemented | Not implemented | Proposed data shape below; no table/index is being created |

## Entity Model

The `Donation` and `User` fields below are present in source. `BeneficiaryRequest` is a proposed model, not a source-code entity.

<!-- mermaid-checked: every attribute is `<type> <name> [<key>] ["<description>"]` with at most one of PK/FK/UK, no \n in descriptions, no {} in descriptions, every relationship label is double-quoted -->
```mermaid
erDiagram
    Donation {
        string donationId PK
        string donorName
        string itemType
        int quantity
        string pickupLocation
        string volunteerId
        string status
        string createdAt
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
    BeneficiaryRequest {
        string requestId PK
        string beneficiaryId
        string itemType
        int quantity
        string deliveryLocation
        string status
        string createdAt
        string reviewedBy
        string reviewedAt
    }
```

`Donation` and `User` are plain mutable Java classes; low-level DynamoDB repositories map their fields explicitly. The user password field stores a BCrypt hash and is excluded from JSON serialization. `UserRole` supports `DONOR`, `VOLUNTEER`, `BENEFICIARY`, and `ADMIN`. `BeneficiaryRequest` fields are a planning sketch only; identity, delivery address, item constraints, decision details, and retention need product/security review.

## User Table and Email Uniqueness

`WarmConnectUsers` is a separate table; the application does not create it. Its required table partition key is `userId` (String), with no sort key. Create the `email-index` GSI with `email` (String) as its partition key and `KEYS_ONLY` projection. The repository obtains `userId` from the index and then performs a strongly consistent base-table read, keeping password hashes and profile data out of the index.

User items have `recordType=USER`. To enforce case-insensitive unique email under concurrent registrations (a GSI itself is not unique), the repository also conditionally writes an `EMAIL_RESERVATION` item in the same table transaction. Its `userId` is `EMAIL#` plus the SHA-256 hex digest of the normalized email, and it stores the owning user ID. Reservation items do not contain the `email` attribute, so they do not enter the email GSI. Registration succeeds only if both user and reservation keys are absent. Email lookup falls back to the strongly consistent reservation item when the GSI has not yet propagated a newly registered user.

No table, index, or IAM policy is created or modified by this implementation.

## Proposed DynamoDB Item Model and Access Patterns

The owner-reported table currently has only the `donationId` string partition key. The ER diagram marks this owner-reported key; the in-memory Java model itself has no persistence annotations. The following is a logical proposal, not a claim about the deployed schema:

| Record type | Key / attributes to model | Purpose |
|---|---|---|
| `DONATION` | Existing unique donation ID; donor identity reference; item, quantity, pickup location, volunteer assignment, status, timestamps | Store and retrieve a donation |
| `BENEFICIARY_REQUEST` | Unique request ID; beneficiary identity reference; requested item/quantity and delivery location; review state, reviewer reference, decision and timestamps | Track a beneficiary request through admin review |

If request items share the reported table, their unique request ID would need to occupy the physical `donationId` key attribute, with `recordType=BENEFICIARY_REQUEST` distinguishing the item. That key name is misleading and should be revisited before implementation; do not silently change the deployed key.

The separate user table is not provisioned yet. Its `userId` partition key and `email-index` GSI requirements are described above. User records and hashed email reservation records share this new table; they do not use or alter `WarmConnectDonations`.

Required access patterns:

1. Get one donation or request by its unique ID.
2. List donations for a donor and filter/query their lifecycle status.
3. List a beneficiary's own requests.
4. List pending requests for Admin review.
5. Record an approval/rejection decision and prevent distribution until approved.

The reported `donationId`-only key supports direct lookup by that key but does not support efficient filtered lists for the above access patterns. One possible GSI design for a shared table is a beneficiary index with `beneficiaryId` as its partition key and creation time/request ID as its sort key, plus a review index populated only for pending requests and sorted by creation time/request ID. Donor/status listing may need additional index attributes. These are candidate access patterns, not a final schema; a table scan is not an appropriate substitute for production queries. Any index or table-key change is deferred for explicit design/owner approval and is not created by this Phase 0 work.

## Key Repository Methods

| Service | Repository | Notable methods | Purpose |
|---|---|---|---|
| Backend | `DynamoDBDonationRepository` (`backend/src/main/java/com/warmconnect/repository/DynamoDBDonationRepository.java`) | `save(Donation)`, `findById(String)`, `findAll()`, `updateDetails(...)`, `updateStatus(...)` | Put, get, scan all pages, partially update editable fields, and conditionally transition status |
| Backend | `DynamoDBUserRepository` (`backend/src/main/java/com/warmconnect/repository/DynamoDBUserRepository.java`) | `save(User)`, `findById(String)`, `findByEmail(String)` | Transactionally store user and unique-email reservation; read by partition key or email GSI |

The donation repository has no secondary-index query methods or batching. `findAll()` uses a DynamoDB Scan and follows `lastEvaluatedKey`; the public API currently returns the full list in one response. Detail updates use an existence condition and only set the four editable fields. Status updates condition on the expected existing status, preventing stale concurrent transitions. The user repository queries `email-index`, then performs a strongly consistent user-ID read; registration uses DynamoDB `TransactWriteItems` for atomic user and email-reservation creation.

The status values and transition rules are documented in [Phase 2 Donation Management](../phase2-donation-management.md).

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
| `BeneficiaryRequest` (proposed) | Beneficiary reference and delivery location | Potential PII / location data | Not implemented; controls not designed |

No payment-card data or health data was found in the current model. AWS-managed encryption-at-rest and IAM settings cannot be confirmed from repository files. Protect donation and request data with authorization, least-privilege access, and reviewed encryption/retention policies before production use.
