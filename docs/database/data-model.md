# Data Model and DynamoDB Proposal

The current application has one donation model and a DynamoDB repository selected by default. The `local` Spring profile uses an in-memory repository instead. AWS table existence and IAM configuration remain owner-reported and were not checked against AWS.

## Database Configuration

| Service / module | DB type | Profile | Driver / client | Connection | Migration tool |
|---|---|---|---|---|---|
| Backend default profile | DynamoDB | Default | AWS SDK for Java 2.x DynamoDB client, version 2.31.54 | `aws.region` and `aws.dynamodb.table-name` configure the owner-reported table `WarmConnectDonations` in `ap-south-1` | None found |
| Backend `local` profile | In-memory Java map | `local` | `ConcurrentHashMap`; no database driver | Process memory | None |

`DynamoDBConfig` builds a `DynamoDbClient` with the configured region and AWS SDK `DefaultCredentialsProvider`. Credentials are supplied outside source control by the SDK provider chain. No schema migration or seed data was found.

## Data Ownership per Service

| Service | Tables / entities owned | ORM framework | Caching | Notes |
|---|---|---|---|---|
| Backend | `Donation` model; configured DynamoDB table by default | None | None | `DynamoDBDonationRepository` is default; `InMemoryDonationRepository` is local-profile only |
| Frontend | None | None | None | No persistence or API client found |
| Future beneficiary workflow | `BeneficiaryRequest` (proposed) | Not implemented | Not implemented | Proposed data shape below; no table/index is being created |

## Entity Model

The `Donation` fields below are present in `backend/src/main/java/com/warmconnect/model/Donation.java`. `BeneficiaryRequest` is a proposed model, not a source-code entity.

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

`Donation` is a plain mutable Java class; the low-level DynamoDB repository maps its fields explicitly. The service generates UUID donation IDs, sets status to `AVAILABLE`, and records creation time. `DonationStatus` defines the supported lifecycle and allowed transitions. No formal entity relationship is implemented. `BeneficiaryRequest` fields are a planning sketch only; identity, delivery address, item constraints, decision details, and retention need product/security review.

## Proposed DynamoDB Item Model and Access Patterns

The owner-reported table currently has only the `donationId` string partition key. The ER diagram marks this owner-reported key; the in-memory Java model itself has no persistence annotations. The following is a logical proposal, not a claim about the deployed schema:

| Record type | Key / attributes to model | Purpose |
|---|---|---|
| `DONATION` | Existing unique donation ID; donor identity reference; item, quantity, pickup location, volunteer assignment, status, timestamps | Store and retrieve a donation |
| `BENEFICIARY_REQUEST` | Unique request ID; beneficiary identity reference; requested item/quantity and delivery location; review state, reviewer reference, decision and timestamps | Track a beneficiary request through admin review |

If request items share the reported table, their unique request ID would need to occupy the physical `donationId` key attribute, with `recordType=BENEFICIARY_REQUEST` distinguishing the item. That key name is misleading and should be revisited before implementation; do not silently change the deployed key.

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

There are no custom query methods, batching, or transactional annotations. `findAll()` uses a DynamoDB Scan and follows `lastEvaluatedKey`; the public API currently returns the full list in one response. Detail updates use an existence condition and only set the four editable fields. Status updates condition on the expected existing status, preventing stale concurrent transitions.

The status values and transition rules are documented in [Phase 2 Donation Management](../phase2-donation-management.md).

## Caching Strategy

No cache provider or cache annotations are configured. Under `local`, the `ConcurrentHashMap` is the repository's in-memory persistence store, not a separate cache in front of DynamoDB.

## Data Ownership Boundaries

The current application has a single backend domain and no cross-service data access. The default repository uses DynamoDB; the `local` repository is process-local. DynamoDB table existence, IAM permissions, encryption settings, and production access patterns were not checked against AWS.

### Data Classification & Sensitivity

| Entity | Sensitive fields | Classification | Controls evidenced in source |
|---|---|---|---|
| `Donation` | `donorName`, `pickupLocation` | PII / location data | No masking or field-level encryption found; API has no authentication or authorization checks |
| `Donation` | `volunteerId` | User-linked identifier | No access controls found |
| `BeneficiaryRequest` (proposed) | Beneficiary reference and delivery location | Potential PII / location data | Not implemented; controls not designed |

No payment-card data or health data was found in the current model. AWS-managed encryption-at-rest and IAM settings cannot be confirmed from repository files. Protect donation and request data with authorization, least-privilege access, and reviewed encryption/retention policies before production use.
