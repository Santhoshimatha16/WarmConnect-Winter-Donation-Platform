# Phase 5 - Beneficiary Requests and Admin Approval

## Status

Implemented in the backend. No AWS tables, indexes, policies, or records were created or changed as part of this phase. Automated tests use local repositories or mocked DynamoDB clients.

## Request lifecycle

Requests are created in `PENDING` status. The allowed transitions are:

| Current status | Allowed next status |
|---|---|
| `PENDING` | `APPROVED`, `REJECTED`, `CANCELLED` |
| `APPROVED` | `FULFILLED`, `CANCELLED` |
| `REJECTED`, `FULFILLED`, `CANCELLED` | None |

Review operations conditionally update only `PENDING` requests, recording the authenticated admin user ID and review timestamp. A rejection requires a nonblank reason. Beneficiaries can view only their own requests and cancel only their own unmatched pending or approved request. Request identity is always derived from the validated JWT subject, never a request-body ID.

Creation validates item type (`BLANKET`, `JACKET`, or `SWEATER`), quantity (1-1000), nonblank delivery location (maximum 300 characters), and urgency (`LOW`, `MEDIUM`, or `HIGH`).

## Donation matching and fulfillment

Matching follows the selected **exclusive whole-donation reservation** policy. A donation must be `AVAILABLE`, match the requested item type, and have quantity greater than or equal to the request quantity. The complete donation lot is reserved to one approved request; excess quantity is not split or reassigned.

Candidate discovery uses a paginated scan of the existing donation table with filters. The final match is protected by a cross-table DynamoDB `TransactWriteItems` operation that:

1. Conditionally sets `beneficiaryRequestId` on the donation only while it is available, compatible, large enough, and not already reserved.
2. Conditionally sets `matchedDonationId` on the request only while it is approved, compatible with the matching parameters, and not already matched.

The two writes either succeed together or are rejected together. The local profile performs the corresponding serialized request operation and atomic donation reservation. A matched donation can still proceed through the existing volunteer assignment and distribution lifecycle; edits and cancellation are blocked. Matching itself does not fulfill the request. An ADMIN may mark it `FULFILLED` only after the matched donation is `DISTRIBUTED`.

## Implemented API

All endpoints require a valid bearer JWT. `/api/beneficiary/**` is BENEFICIARY-only; `/api/admin/**` is ADMIN-only.

| Method | Path | Role | Purpose |
|---|---|---|---|
| `POST` | `/api/beneficiary/requests` | BENEFICIARY | Create a request; server derives `beneficiaryId` from JWT |
| `GET` | `/api/beneficiary/requests` | BENEFICIARY | List caller's requests |
| `GET` | `/api/beneficiary/requests/{requestId}` | BENEFICIARY | Retrieve caller's request; other owners receive 404 |
| `PATCH` | `/api/beneficiary/requests/{requestId}/cancel` | BENEFICIARY | Cancel own unmatched pending or approved request |
| `GET` | `/api/admin/beneficiary-requests?status={status}` | ADMIN | List all requests or filter by status |
| `POST` | `/api/admin/beneficiary-requests/{requestId}/approve` | ADMIN | Approve a pending request |
| `POST` | `/api/admin/beneficiary-requests/{requestId}/reject` | ADMIN | Reject a pending request with a reason |
| `GET` | `/api/admin/beneficiary-requests/{requestId}/matches` | ADMIN | List compatible available whole-donation candidates |
| `PUT` | `/api/admin/beneficiary-requests/{requestId}/match` | ADMIN | Reserve the donation ID in the request body |
| `POST` | `/api/admin/beneficiary-requests/{requestId}/fulfill` | ADMIN | Complete request after its matched donation is distributed |

Typical errors are `400` for invalid request fields, `401` for missing/invalid JWT, `403` for an insufficient role, `404` for missing resources or beneficiary ownership mismatch, and `409` for duplicate reviews, stale writes, invalid transitions, or incompatible/unavailable matches.

## DynamoDB prerequisites

The default profile expects these resources to exist; the application does not create them:

| Resource | Required schema |
|---|---|
| `WarmConnectBeneficiaryRequests` | Partition key `requestId` (String), no sort key |
| `beneficiaryId-index` GSI | Partition key `beneficiaryId` (String), `ALL` projection; sort key optional |
| `status-index` GSI | Partition key `status` (String), `ALL` projection; sort key optional |
| Existing `WarmConnectDonations` | Existing partition key `donationId` (String), unchanged; matching adds `beneficiaryRequestId` as an item attribute |

Configuration can be overridden with `AWS_DYNAMODB_BENEFICIARY_REQUESTS_TABLE`, `AWS_DYNAMODB_BENEFICIARY_REQUESTS_BENEFICIARY_INDEX`, and `AWS_DYNAMODB_BENEFICIARY_REQUESTS_STATUS_INDEX`. Defaults are defined in `application.properties`. Continue to use the configured AWS SDK credential provider and region; no credential values are stored in the repository.

The runtime IAM identity needs request-table `GetItem`, `PutItem`, `UpdateItem`, `Query`, `Scan`, and `TransactWriteItems` permissions, including the two GSI ARNs for queries. Matching transactions require permission on both the request table and the existing donation table. Retain the least-privilege donation permissions already required by Phases 1-4. Table/index provisioning and IAM policy changes are manual deployment prerequisites.

## Local development and tests

Use the `local` Spring profile to use in-memory repositories. The focused request tests and full Maven verification do not access live AWS. To run backend tests:

```powershell
cd backend
.\mvnw.cmd clean verify
```

The `DynamoDBBeneficiaryRequestRepositoryTest` uses a mocked `DynamoDbClient`; `InMemoryBeneficiaryRequestRepositoryTest` verifies competing matches cannot reserve one donation twice. The security integration tests exercise beneficiary identity/ownership, role restrictions, and admin approval.

## Limits and follow-up

- Candidate discovery scans the donations table because no item-type GSI exists; this is correct with conditional transactions but has table-scan cost as data grows.
- List APIs currently return all matching records in one response; HTTP pagination is not implemented.
- Exclusive whole-donation matching does not split quantities or allocate surplus.
- A request is not automatically fulfilled by donation distribution; an ADMIN must call the fulfillment endpoint after the donation reaches `DISTRIBUTED`.
- Beneficiary and delivery-location data are sensitive. AWS encryption, table settings, IAM scope, retention, and production account readiness were not inspected or modified.
- No live AWS writes, deployments, or frontend changes were performed.
