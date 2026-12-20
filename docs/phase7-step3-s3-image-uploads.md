# WarmConnect Phase 7 Step 3: Secure Image Uploads

## Implemented

- Donors can attach one optional image to a donation; beneficiaries can attach one optional image to a request.
- The backend accepts JPEG, PNG, and WebP files up to 5 MB. It checks declared media type and matching file signature, and ignores the submitted filename.
- Object keys use server-generated UUIDs and fixed record prefixes. DynamoDB stores only the key; record JSON returns an `imageAvailable` boolean, never the key.
- Image bytes are served through authenticated endpoints with the stored media type, `X-Content-Type-Options: nosniff`, and `Cache-Control: no-store`.
- The React forms validate type and size, show local previews, upload after record creation, display errors, and permit retrying from the record card. Admin screens can view available images.
- No AWS bucket, IAM policy, or live object was created or modified.

## API contracts and authorization

| Method and path | Allowed role | Behavior |
|---|---|---|
| `POST /api/donations/{id}/image` | Owning DONOR or ADMIN | Multipart field `image`; stores one image; `201` with `{ "imageAvailable": true }` |
| `GET /api/donations/{id}/image` | Owning DONOR, ADMIN, or assigned VOLUNTEER | Returns private image bytes; unauthorized/missing images return `404` |
| `POST /api/beneficiary/requests/{requestId}/image` | Owning BENEFICIARY | Multipart field `image`; stores one image; `201` with `{ "imageAvailable": true }` |
| `GET /api/beneficiary/requests/{requestId}/image` | Owning BENEFICIARY | Returns private image bytes; unauthorized/missing images return `404` |
| `GET /api/admin/beneficiary-requests/{requestId}/image` | ADMIN | Returns private image bytes for review |

Authorization is enforced by Spring Security and service-level ownership checks using the validated JWT subject. A donor cannot attach an image to another donor's donation; a beneficiary cannot attach or read another beneficiary's request image. Only an ADMIN can use administrative image access. No public object URL, presigned URL, AWS credential, or administrative upload endpoint is exposed to the browser.

## Storage and data handling

- The default profile uses AWS SDK for Java 2.x `S3Client`, configured with the existing `aws.region` setting (`AWS_REGION`, default `ap-south-1`) and `DefaultCredentialsProvider`.
- Configure `AWS_S3_BUCKET_NAME` in the backend deployment environment. No bucket name or credentials are required in frontend configuration.
- Objects are written under `donations/` or `beneficiary-requests/` with an unpredictable UUID-based key and an extension derived from the validated content type. The original filename is not used.
- Upload requests specify SSE-S3 (`AES256`); use HTTPS between the application and S3. No ACL is set.
- The `local` profile uses process-memory storage, which is intentionally ephemeral and is only suitable for local development and tests.
- DynamoDB record repositories attach the image key through conditional updates, preventing replacement and avoiding concurrent duplicate attachments. The key is excluded from JSON serialization.

## Deployment prerequisites

1. Provision/configure a private general-purpose S3 bucket outside this code change. Keep S3 Block Public Access enabled, use bucket-owner-enforced object ownership (ACLs disabled), and configure default encryption. Do not grant anonymous access.
2. Set `AWS_S3_BUCKET_NAME` and the existing `AWS_REGION` in the backend runtime environment. Supply credentials through the AWS SDK default provider chain, preferably an instance/task role or short-lived credentials; never put access keys in source, frontend environment variables, or browser storage.
3. Grant the backend role only `s3:PutObject`, `s3:GetObject`, and `s3:DeleteObject` on the application prefixes `donations/*` and `beneficiary-requests/*` in that bucket. Bucket listing is not used. If changing to SSE-KMS, also grant only the needed KMS key permissions and configure the key policy.
4. Require TLS for bucket requests, review the bucket policy and role trust policy, and restrict access to the application runtime. Use encryption at rest and in transit.
5. Before production, enable S3 server access logging, CloudTrail S3 data events, and CloudWatch request metrics according to the operational monitoring policy. Encrypt log destinations (SSE-S3 or KMS for S3 logs; KMS for CloudTrail trails and CloudWatch Logs where applicable).
6. Deploy backend and frontend together. No DynamoDB table/index migration is required because the new object-key attribute is optional.

Amazon S3 cost is usage-based: consider object storage, PUT/GET/DELETE requests, data transfer, and enabled logging/monitoring features. CloudTrail data events and CloudWatch request metrics can add cost. Check the [current S3 pricing page](https://aws.amazon.com/s3/pricing/) and estimate the expected request and retention volume before production rollout.

## Validation and verification

- Backend validation checks file size before reading bytes, restricts MIME types to JPEG/PNG/WebP, and compares each type with its expected signature.
- Frontend rejects unsupported media types and files larger than 5 MB before submission. Backend checks remain authoritative.
- Focused backend tests cover allowed/unsupported/mismatched/oversized input, storage failure without a persisted key, role checks, record ownership, authenticated reads, and non-disclosure of internal keys.
- `.\mvnw.cmd clean verify` — passed; 142 tests, 0 failures, 0 errors, 0 skipped.
- `npm run lint` — passed with no warnings or errors.
- `npm run build -- --outDir <temporary directory> --emptyOutDir` — passed; output stayed outside `frontend/dist`.
- `git diff --check` — passed.

## Limitations

- Signature checks verify common file headers but do not fully decode/re-encode image pixels or perform malware scanning. Add image decoding/scanning before accepting untrusted public uploads at higher-risk scale.
- Each record supports one image; replacement and deletion are not currently exposed.
- S3 upload and DynamoDB conditional attachment are separate operations. A storage object can be orphaned if the database update fails unexpectedly after the object upload; expected conditional conflicts trigger deletion, but no lifecycle cleanup policy is configured here.
- Local image storage is in-memory and is lost when the process exits.
- S3 bucket provisioning, IAM policy changes, live AWS access, and deployment testing remain outside this implementation.

## AWS references

- [Amazon S3 security best practices](https://docs.aws.amazon.com/AmazonS3/latest/userguide/security-best-practices.html)
- [Protecting data with encryption](https://docs.aws.amazon.com/AmazonS3/latest/userguide/UsingEncryption.html)
- [S3 logging and monitoring](https://docs.aws.amazon.com/AmazonS3/latest/userguide/monitoring-overview.html)
