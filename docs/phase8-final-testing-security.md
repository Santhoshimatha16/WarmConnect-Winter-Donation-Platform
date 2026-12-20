# Phase 8: Final Testing, Security Review and Quality Hardening

## Scope

Final quality, security, concurrency, and end-to-end verification pass across the existing WarmConnect backend (Java 21 / Spring Boot 4.2.1), frontend (React 19 / Vite 8), and DynamoDB/S3 integration layers. No new product features were introduced, no live AWS resources were accessed or modified, and no deployment or Git commit/push was performed.

## Audit Findings and Fixes

### Backend Fixes

1. **Missing `matchedRequestId` and `imageKey` mapping in `DynamoDBVolunteerRepository.toDonation`** (`backend/src/main/java/com/warmconnect/repository/DynamoDBVolunteerRepository.java`)
   - **Impact:** When an administrator marked a matched donation `DISTRIBUTED` via `PATCH /api/donations/{id}/status`, the repository returned a `Donation` missing `beneficiaryRequestId` (`matchedRequestId`) and `imageKey`. On DynamoDB, this caused `NotificationService.donationDistributed` to skip notifying the beneficiary and caused the response to report `imageAvailable: false`.
   - **Fix:** Mapped `beneficiaryRequestId` to `matchedRequestId` and `imageKey` to `imageKey` in `toDonation`.

2. **Fail-open default rule in `SecurityConfig`** (`backend/src/main/java/com/warmconnect/security/SecurityConfig.java`)
   - **Impact:** `.anyRequest().permitAll()` allowed unmapped or newly added `/api/**` routes to bypass authentication and authorization if a matcher were omitted.
   - **Fix:** Replaced with `.requestMatchers("/error").permitAll()`, `.requestMatchers("/api/**").denyAll()`, and `.anyRequest().denyAll()` so unmapped routes fail closed while Spring Boot error forwarding remains functional.

3. **`TransactionConflict` handling in `DynamoDBBeneficiaryRequestRepository.hasConditionalFailure`** (`backend/src/main/java/com/warmconnect/repository/DynamoDBBeneficiaryRequestRepository.java`)
   - **Impact:** Concurrent matching transactions cancelled with `TransactionConflict` propagated as a `500` instead of returning `Optional.empty()` for clean `409 Conflict` handling.
   - **Fix:** Matched both `ConditionalCheckFailed` and `TransactionConflict`, aligning with `DynamoDBVolunteerRepository.isExpectedConflict`.

4. **Local/DynamoDB parity in `InMemoryNotificationRepository.markRead`** (`backend/src/main/java/com/warmconnect/repository/InMemoryNotificationRepository.java`)
   - **Impact:** `InMemoryNotificationRepository.markRead` returned the notification even when already read, diverging from `DynamoDBNotificationRepository.markRead` (which returns `Optional.empty()` via conditional update). Under concurrent `markAllRead` calls on the `local` profile, `markedRead` could overcount.
   - **Fix:** Returned `Optional.empty()` when `readAt` is already set. `NotificationService.markRead` remains idempotent via its fallback lookup.

5. **Statistics unknown-bucket aggregation** (`backend/src/main/java/com/warmconnect/service/StatisticsService.java`)
   - **Impact:** Non-blank unrecognized status or item-type values created arbitrary keys in statistics maps instead of grouping under `UNKNOWN` as documented in `docs/phase7-step5-statistics-reports.md`.
   - **Fix:** Grouped missing, blank, and unrecognized values under `UNKNOWN`.

6. **S3 content-type normalization** (`backend/src/main/java/com/warmconnect/service/image/S3ImageStorageService.java`, `ImageValidator.java`)
   - **Impact:** Stored MIME types containing parameters (e.g., `image/png; charset=binary`) passed validation but were forwarded unnormalized to `MediaType.parseMediaType`.
   - **Fix:** Exposed `ImageValidator.normalizeContentType` and normalized content type in `S3ImageStorageService.load`.

7. **Orphan-object cleanup hardening** (`backend/src/main/java/com/warmconnect/service/image/DonationImageService.java`, `BeneficiaryRequestImageService.java`)
   - **Impact:** If `attachImage` threw an unexpected runtime exception after uploading an object, the uploaded object remained orphaned; if cleanup deletion failed on conflict, the cleanup error masked the original `409 Conflict` (or runtime exception).
   - **Fix:** Added best-effort `deleteQuietly` cleanup on both empty attachment results and thrown runtime exceptions without masking the primary failure.

8. **Multipart size-limit JSON response** (`backend/src/main/java/com/warmconnect/controller/GlobalExceptionHandler.java`)
   - **Impact:** Requests rejected at the servlet multipart boundary (`MaxUploadSizeExceededException`) lacked a dedicated JSON error handler.
   - **Fix:** Added `@RestControllerAdvice` returning `413 Payload Too Large` with `{"error": "Images must be no larger than 5 MB."}`.

### Frontend Fixes

1. **Invalid-date guard in `NotificationCenter`** (`frontend/src/components/NotificationCenter.jsx`)
   - Guarded `formatTimestamp` against missing or unparseable timestamps so it displays `Date unavailable` instead of throwing `RangeError`.
2. **Array validation in `notificationService.listNotifications`** (`frontend/src/services/notificationService.js`)
   - Wrapped response with `expectArrayResponse` for consistency with all other list services.
3. **Donation location length validation and upload-form gating** (`frontend/src/pages/donor/DonorDashboardPage.jsx`)
   - Added `maxLength={500}` and client-side `> 500` validation matching backend `@Size(max = 500)`.
   - Hidden the `Add a photo` upload form on `CANCELLED` donations.
4. **Beneficiary request upload-form gating** (`frontend/src/pages/beneficiary/BeneficiaryDashboardPage.jsx`)
   - Hidden the `Add a photo` upload form on `CANCELLED` and `REJECTED` requests.
5. **Safe timestamp sorting in `AdminDashboardPage`** (`frontend/src/pages/admin/AdminDashboardPage.jsx`)
   - Guarded `sortNewest` against missing/invalid `createdAt` values by falling back to `0`.

## Security Review

- **Secrets and credentials scan:** Searched repository files (excluding `node_modules`, `target`, `.git`, `dist`, `.mvn`) for AWS access keys, private keys, tokens, and hardcoded `JWT_SECRET` assignments. No credentials or secrets are committed in source or configuration. The only matches are PowerShell key-generation examples in Phase 3/4 docs.
- **Dangerous frontend sinks:** Zero uses of `dangerouslySetInnerHTML`, `innerHTML`, `eval(`, or `new Function`. Auth tokens are stored in `sessionStorage` (tab-scoped, cleared on expiry and `401`) rather than `localStorage`.
- **Sensitive fields in API responses:**
  - `User.passwordHash` is annotated `@JsonIgnore`.
  - `Donation.imageKey` and `Donation.matchedRequestId` are annotated `@JsonIgnore` (API exposes `imageAvailable` boolean only).
  - `BeneficiaryRequest.imageKey` is annotated `@JsonIgnore`.
  - `NotificationResponse` omits `recipientId`.
- **Role-based access & ownership:**
  - Unauthenticated requests return `401` across protected routes.
  - Cross-role requests return `403`.
  - Cross-user record/image/notification accesses return `404` to avoid disclosing existence.
  - Unmapped routes now fail closed (`401`/`403`) rather than `permitAll()`.
  - Caller-supplied identity fields are ignored in favor of the validated JWT subject.
- **File upload security:**
  - JPEG, PNG, and WebP only; verified by both normalized MIME type and magic-byte header signature.
  - Max 5 MB enforced at both servlet multipart level and `ImageValidator`, returning `413` JSON on overflow.
  - Client filenames are discarded; S3 keys are server-generated UUIDs under fixed prefixes (`donations/`, `beneficiary-requests/`).
  - S3 uploads use `ServerSideEncryption.AES256` with no ACL.
  - Image downloads are served only through authenticated endpoints with `X-Content-Type-Options: nosniff` and `Cache-Control: no-store`.
- **Configuration defaults:**
  - `JWT_SECRET` defaults to empty and fails fast on startup if missing, invalid Base64, or shorter than 32 bytes.
  - `AWS_S3_BUCKET_NAME` defaults to empty and returns `503 Service Unavailable` when unconfigured.
  - `security.bootstrap-admin.enabled` defaults to `false`.
  - `aws.dynamodb.table-name` uses literal `WarmConnectDonations` (without an env-var placeholder; noted below as a deployment configuration item).
- **Stray untracked file observed:** `backend/startup-error.txt` contains a local startup failure log (`JWT_SECRET must contain a Base64-encoded key`). Left untouched to preserve the existing working tree; it contains no secrets and can be removed when cleaning up locally.

## Testing Added and Updated

### Backend (168 total tests — up from 155)

- `DynamoDBVolunteerRepositoryTest`: verifies `transitionDonation` maps `beneficiaryRequestId` (`matchedRequestId`) and `imageKey` (`isImageAvailable()`) from DynamoDB items.
- `DynamoDBBeneficiaryRequestRepositoryTest`: verifies `TransactionConflict` cancellation returns `Optional.empty()` for conflict handling.
- `InMemoryNotificationRepositoryTest`: verifies duplicate `markRead` returns `Optional.empty()` while retaining the original `readAt` timestamp.
- `StatisticsServiceTest`: verifies null, blank, and unrecognized statuses and item types group under `UNKNOWN`.
- `DonationImageServiceTest`: verifies object cleanup runs on both repository exceptions and empty conflict returns without masking the primary error.
- `S3ImageStorageServiceTest`: verifies `load` normalizes content type, rejects unsupported stored types (`image/svg+xml`), and blank bucket returns `503`.
- `NotificationServiceTest` (new): verifies lifecycle deduplication, disabled-admin exclusion, recipient isolation, `markRead` ownership/idempotency, and `markAllRead` unread-only count.
- `GlobalExceptionHandlerTest` (new): verifies `MaxUploadSizeExceededException` returns `413` JSON.
- `AuthSecurityIntegrationTest`:
  - verifies unmapped `/api/**` and non-API routes fail closed (`401`/`403`).
  - exercises an end-to-end matched-donation lifecycle (volunteer profile → donation → beneficiary request → admin approve → match → assign → pickup → distribute → beneficiary notification check → fulfill).

### Frontend (zero added dependencies, Node built-in test runner)

- `frontend/tests/services.test.mjs` (new): 7 tests covering `expectArrayResponse`, `authStorage` session persistence/expiry/role validation/malformed JSON/logout clearing, and `roleRoutes` dashboard mapping and fallback.

## Verification Results

All tests ran against local in-memory repositories or mocked AWS SDK clients; no live AWS resources were accessed.

- `backend`: `.\mvnw.cmd clean verify` — **passed** (`Tests run: 168, Failures: 0, Errors: 0, Skipped: 0`).
- `frontend`: `node --test tests/services.test.mjs` — **passed** (7/7 tests, 3 suites, 0 failed).
- `frontend`: `npm run lint` — **passed** (0 warnings, 0 errors across 41 files).
- `frontend`: `npm run build` — **passed** (built cleanly in 479 ms).
- `git diff --check` — verified below.

## Known Limitations

- **Token revocation for disabled accounts:** JWTs are stateless (`15m` default TTL). Disabling a user immediately prevents login and blocks donor creation / volunteer endpoints (which re-check the user record), but existing unexpired tokens may still access beneficiary, notification, and read-only endpoints until expiry.
- **Synchronous post-write notifications:** Notifications are written after primary lifecycle mutations. If DynamoDB notification writes fail, the request can return an error after the primary record has already changed.
- **Admin/notification scan cost:** Admin statistics and admin notification fan-out use paginated table scans. High-volume deployments should evaluate dedicated GSIs or event-driven fan-out/aggregation.
- **Pickup schedule history:** Only the latest schedule state is persisted on the donation record; reschedules overwrite previous timestamps.
- **Image scanning and replacement:** Signature validation verifies headers only (no full pixel re-encoding or malware scanning). Records support one image without replacement/deletion endpoints. Unexpected S3 upload orphans can still occur if the JVM crashes between S3 `putObject` and DynamoDB `updateItem`.
- **Volunteer image UI:** `GET /api/donations/{id}/image` authorizes assigned volunteers, but `VolunteerDonationResponse` does not yet include `imageAvailable` and the volunteer dashboard does not render images.
- **Spring Boot 4 / Spring 7 deprecation warning:** Compiler output notes deprecated API usage in `ImageValidator` and `GlobalExceptionHandlerTest` (`HttpStatus.PAYLOAD_TOO_LARGE` → `CONTENT_TOO_LARGE`). Status code `413` behavior is unaffected.
- **Unpaginated list endpoints:** Donations, beneficiary requests, volunteer lists, and notifications return full collections.
- **Frontend token storage:** Storing bearer tokens in `sessionStorage` limits persistence to the browser tab but remains exposed if XSS were ever introduced; deploy behind a strict Content Security Policy (CSP).
- **No automated browser/E2E UI suite:** Frontend verification relies on Node unit tests for core helpers, Oxlint static checks, and Vite production bundling; interactive dashboard flows should be smoke-tested against a running backend during staging rollout.

## Deployment Prerequisites

1. **Environment variables (backend):**
   - `JWT_SECRET`: Base64-encoded value representing at least 32 cryptographically random bytes (never commit).
   - `JWT_ISSUER`: production issuer URL.
   - `JWT_ACCESS_TOKEN_TTL`: optional (defaults to `15m`).
   - `AWS_REGION`: target AWS region (defaults to `ap-south-1`).
   - `AWS_S3_BUCKET_NAME`: private S3 bucket name for image uploads.
   - DynamoDB table/index overrides as needed (`AWS_DYNAMODB_USERS_TABLE`, `AWS_DYNAMODB_VOLUNTEERS_TABLE`, `AWS_DYNAMODB_BENEFICIARY_REQUESTS_TABLE`, `AWS_DYNAMODB_NOTIFICATIONS_TABLE`, and corresponding index variables). Note `aws.dynamodb.table-name` currently defaults to literal `WarmConnectDonations` (override via Spring property/env `AWS_DYNAMODB_TABLE_NAME` only if explicitly mapped or configure `SPRING_APPLICATION_JSON`).
   - First-admin bootstrap (`SECURITY_BOOTSTRAP_ADMIN_*`): enable only once during initial environment setup, then set `SECURITY_BOOTSTRAP_ADMIN_ENABLED=false`.
2. **AWS resources (provision outside this repo):**
   - DynamoDB tables and GSIs matching `docs/database/data-model.md`, including `WarmConnectNotifications` (`recipientId` PK, `notificationId` SK).
   - Private S3 bucket with Block Public Access enabled, ACLs disabled (bucket-owner-enforced), TLS-only bucket policy, and default encryption (SSE-S3 or SSE-KMS).
   - Least-privilege IAM execution role (no static access keys in source or browser) with required DynamoDB actions on configured tables/indexes and `s3:PutObject`, `s3:GetObject`, `s3:DeleteObject` scoped to `donations/*` and `beneficiary-requests/*`.
   - S3 lifecycle rule to clean up any rare orphaned objects and production monitoring/logging (CloudWatch, CloudTrail data events as required by policy).
3. **Network and browser security:**
   - Terminate TLS (HTTPS) in front of both frontend and backend.
   - Configure a strict CSP and restrict CORS origins to the deployed frontend domain if frontend and backend are hosted on separate origins.
   - Set `VITE_API_BASE_URL` at frontend build time to the deployed API path/origin (no backend secrets or bucket names in `VITE_*` variables).
4. **Staging smoke test:**
   - Verify all four role dashboards, pickup scheduling conflict handling, S3 image upload/view/authorization, notification delivery/read-all, and statistics accuracy in a non-production AWS environment before production release.
