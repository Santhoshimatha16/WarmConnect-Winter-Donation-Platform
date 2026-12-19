# Phase 1 - DynamoDB Integration

## Configuration

The default Spring profile uses the DynamoDB repository. Configuration is in `backend/src/main/resources/application.properties`:

| Property | Value |
|---|---|
| `aws.region` | `ap-south-1` |
| `aws.dynamodb.table-name` | `WarmConnectDonations` |
| Table partition key | `donationId` (String) |

`DynamoDBConfig` creates a `DynamoDbClient` with `Region.of(aws.region)` and `DefaultCredentialsProvider`. Credentials are resolved through the AWS SDK provider chain (for example, environment/JVM settings, configured shared profiles, or AWS workload credentials); no access key or secret belongs in application properties or source control. The configured table and IAM policy are supplied by the project owner and are not provisioned by this application.

The `local` Spring profile selects `InMemoryDonationRepository` instead of `DynamoDBDonationRepository`. The default profile selects DynamoDB. Neither repository is marked `@Primary`; the profile conditions ensure exactly one `DonationRepository` bean is active.

## Repository Behavior

`DynamoDBDonationRepository` implements the existing `DonationRepository` contract:

- `save` writes `donationId`, `donorName`, `itemType`, `quantity`, `pickupLocation`, `volunteerId`, `status`, and `createdAt`. Quantity is stored as a DynamoDB number; the timestamp is stored as an ISO-8601 string.
- Optional `volunteerId` and `createdAt` attributes are omitted when null. On reads, missing optional attributes map to null.
- `findById` uses the `donationId` partition key and returns `Optional.empty()` when DynamoDB has no matching item.
- `findAll` uses `Scan` and follows `lastEvaluatedKey` until every result page is collected. The existing HTTP API still returns all results in one response; it does not expose pagination.

The application-context test constructs the default repository but performs no AWS operation. Repository unit tests mock `DynamoDbClient` and verify serialization, missing items, optional fields, and scan pagination.

## Build and Local Test

From `backend/`, run:

```powershell
.\mvnw.cmd clean verify
```

The test suite does not require a live DynamoDB write. To run the application against the local in-memory repository instead:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

## Optional Live Write/Read Verification

The existing API can verify the configured DynamoDB path by posting a donation and then retrieving it from `GET /api/donations`. **These commands create a real persistent donation record. Do not execute them without explicit approval.** The API has no delete endpoint, so the record will remain in the table unless removed through a separately approved process.

With the backend running under the default profile and an authorized AWS credential source configured, run in PowerShell only after approval:

```powershell
$created = Invoke-RestMethod `
  -Method Post `
  -Uri 'http://localhost:8080/api/donations' `
  -ContentType 'application/json' `
  -Body '{"donorName":"Phase1 verification","itemType":"BLANKET","quantity":1,"pickupLocation":"Test location"}'

$created.donationId

$donations = Invoke-RestMethod -Method Get -Uri 'http://localhost:8080/api/donations'
$donations | Where-Object { $_.donationId -eq $created.donationId }
```

The POST should return `201 Created` with a generated `donationId`; the GET should contain that same ID. Do not print or paste AWS credentials when troubleshooting. This live verification was not performed as part of implementation.
