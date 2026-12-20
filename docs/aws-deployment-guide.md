# WarmConnect AWS Deployment Preparation Guide

> **Important:** **AWS deployment has NOT been performed as part of this repository.** No live AWS tables, indexes, S3 buckets, IAM policies, or compute environments were created or modified during development or verification. This guide documents the exact prerequisites required before deploying WarmConnect to an AWS environment.

## 1. AWS Region Configuration

- Backend default: `ap-south-1` (`aws.region=${AWS_REGION:ap-south-1}`).
- Override via `AWS_REGION` in the backend runtime environment so DynamoDB and S3 clients target the same region as the provisioned resources.

## 2. DynamoDB Table Provisioning Requirements

The application does **not** create or alter tables/GSIs automatically. Provision the following 5 tables and 5 GSIs in the target region and wait until all indexes are `ACTIVE` before starting the backend in the default (non-`local`) profile.

| Table Name (default) | Env Override | Partition Key | Sort Key | Required GSIs (`ALL` unless noted) |
|---|---|---|---|---|
| `WarmConnectDonations` | Literal in `application.properties` (`aws.dynamodb.table-name`) | `donationId` (String) | None | `donorId-index` (PK: `donorId`, `ALL`); `volunteerId-index` (PK: `volunteerId`, `ALL`) |
| `WarmConnectUsers` | `AWS_DYNAMODB_USERS_TABLE` | `userId` (String) | None | `email-index` (PK: `email`, `KEYS_ONLY`) |
| `WarmConnectVolunteers` | `AWS_DYNAMODB_VOLUNTEERS_TABLE` | `volunteerId` (String) | None | `availability-index` (PK: `availabilityStatus`, `ALL`) |
| `WarmConnectBeneficiaryRequests` | `AWS_DYNAMODB_BENEFICIARY_REQUESTS_TABLE` | `requestId` (String) | None | `beneficiaryId-index` (PK: `beneficiaryId`, `ALL`); `status-index` (PK: `status`, `ALL`) |
| `WarmConnectNotifications` | `AWS_DYNAMODB_NOTIFICATIONS_TABLE` | `recipientId` (String) | `notificationId` (String) | None |

> Full attribute descriptions, conditional update rules, and transaction patterns are documented in [database/data-model.md](database/data-model.md).

## 3. Private Amazon S3 Bucket Security Requirements

Provision a dedicated private general-purpose S3 bucket for optional donation and beneficiary-request images:

1. **Block Public Access:** Enable all four S3 Block Public Access settings.
2. **Object Ownership:** Set `BucketOwnerEnforced` (ACLs disabled).
3. **Encryption at Rest:** Enable default encryption (SSE-S3 `AES256` matches the backend's `PutObjectRequest`; if switching to SSE-KMS, grant corresponding KMS permissions).
4. **TLS Enforcement:** Attach a bucket policy denying any request where `aws:SecureTransport` is `false`.
5. **Lifecycle Cleanup:** Add a lifecycle rule (or periodic audit) to clean up rare orphaned objects if a runtime crash occurs between S3 `putObject` and DynamoDB `updateItem`.
6. **Logging & Monitoring:** Enable S3 server access logging, CloudTrail S3 data events, and CloudWatch request metrics per your operational policy; encrypt log destinations.
7. **No Public or Presigned URLs:** WarmConnect streams image bytes exclusively through authenticated backend endpoints with `X-Content-Type-Options: nosniff` and `Cache-Control: no-store`.

## 4. IAM Least-Privilege Requirements

Run the backend with an execution role (EC2/ECS/App Runner task role) or short-lived credentials via the AWS SDK `DefaultCredentialsProvider` chain. **Never embed static access keys in source code, container images, or frontend environment variables.**

Scope actions strictly to the provisioned table/index/bucket ARNs:

- **`WarmConnectDonations`:** `dynamodb:PutItem`, `dynamodb:GetItem`, `dynamodb:UpdateItem`, `dynamodb:Scan`, and `dynamodb:Query` on `donorId-index` and `volunteerId-index`.
- **`WarmConnectUsers`:** `dynamodb:PutItem`, `dynamodb:GetItem`, `dynamodb:Scan` (required for enabled admin notification discovery and admin volunteer count), and `dynamodb:Query` on `email-index`.
- **`WarmConnectVolunteers`:** `dynamodb:PutItem`, `dynamodb:GetItem`, `dynamodb:UpdateItem`, `dynamodb:Scan`, and `dynamodb:Query` on `availability-index`.
- **`WarmConnectBeneficiaryRequests`:** `dynamodb:PutItem`, `dynamodb:GetItem`, `dynamodb:UpdateItem`, `dynamodb:Scan`, and `dynamodb:Query` on `beneficiaryId-index` and `status-index`.
- **`WarmConnectNotifications`:** `dynamodb:PutItem`, `dynamodb:GetItem`, `dynamodb:UpdateItem`, `dynamodb:Query`.
- **Transactions:** `TransactWriteItems` across the user table (unique email reservation), donation + volunteer tables (assignment, capacity, pickup slots), and donation + beneficiary-request tables (exclusive whole-donation reservation).
- **S3 bucket (`arn:aws:s3:::<bucket-name>`):** `s3:PutObject`, `s3:GetObject`, and `s3:DeleteObject` scoped to `donations/*` and `beneficiary-requests/*` only. No `s3:ListBucket` or public access is required.

Do **not** grant DynamoDB or S3 permissions to browser clients or end users.

## 5. Required Runtime Environment Variables

### Backend

- `JWT_SECRET` — Base64-encoded value of at least 32 cryptographically random bytes (store in a secrets manager, never commit).
- `JWT_ISSUER` — production issuer URL matching your deployment.
- `JWT_ACCESS_TOKEN_TTL` — optional; defaults to `15m`.
- `AWS_REGION` — target region matching DynamoDB and S3 (default `ap-south-1`).
- `AWS_S3_BUCKET_NAME` — provisioned private bucket name.
- Table/index overrides if not using defaults: `AWS_DYNAMODB_USERS_TABLE`, `AWS_DYNAMODB_USERS_EMAIL_INDEX`, `AWS_DYNAMODB_DONATIONS_DONOR_INDEX`, `AWS_DYNAMODB_DONATIONS_VOLUNTEER_INDEX`, `AWS_DYNAMODB_VOLUNTEERS_TABLE`, `AWS_DYNAMODB_VOLUNTEERS_AVAILABILITY_INDEX`, `AWS_DYNAMODB_BENEFICIARY_REQUESTS_TABLE`, `AWS_DYNAMODB_BENEFICIARY_REQUESTS_BENEFICIARY_INDEX`, `AWS_DYNAMODB_BENEFICIARY_REQUESTS_STATUS_INDEX`, `AWS_DYNAMODB_NOTIFICATIONS_TABLE`.
  - Note: `aws.dynamodb.table-name` defaults to literal `WarmConnectDonations` without an env-var placeholder in `application.properties`.
- First-admin bootstrap (`SECURITY_BOOTSTRAP_ADMIN_ENABLED`, `FULL_NAME`, `EMAIL`, `PHONE`, `PASSWORD`): enable once during initial setup, verify login, then disable (`SECURITY_BOOTSTRAP_ADMIN_ENABLED=false`) and clear the bootstrap password secret.

### Frontend (build time)

- `VITE_API_BASE_URL` — deployed API base path/URL (e.g., `/api` when served behind a reverse proxy or `https://<api-origin>/api` for cross-origin hosting). Do not put any secrets or bucket names in `VITE_*` variables.

## 6. HTTPS and Production Security Recommendations

- **Terminate TLS (HTTPS)** in front of both frontend and backend; redirect HTTP to HTTPS.
- **CORS:** Not configured in source because local dev uses the Vite proxy. If frontend and backend are deployed on separate origins, configure an explicit allowlist of the frontend origin(s) — never `*` with credentials.
- **Content Security Policy (CSP):** Because JWT access tokens are stored in `sessionStorage`, serve the frontend with a strict CSP and standard security headers (`Strict-Transport-Security`, `X-Content-Type-Options: nosniff`, `Referrer-Policy`).
- **Rate limiting / WAF:** Place API endpoints behind a reverse proxy or WAF with rate limiting (especially on `/api/auth/login` and `/api/auth/register`).
- **Backups & Point-in-Time Recovery (PITR):** Enable DynamoDB PITR on all production tables and review retention policies for PII (`fullName`, `email`, `phone`, pickup/delivery locations).
- **Cost & Scaling Awareness:** Admin statistics, match candidate discovery, and admin submission notifications use paginated table scans. Monitor DynamoDB read capacity/on-demand usage and CloudWatch latency as records grow; plan dedicated GSIs or event-driven aggregation before high-volume usage.
- **Staging Smoke Test:** Before releasing to users, smoke-test all four role dashboards, pickup scheduling conflicts, S3 upload/download/authorization, notification delivery/read-all, and statistics accuracy against a non-production AWS environment.
