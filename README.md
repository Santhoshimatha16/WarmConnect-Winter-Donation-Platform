# WarmConnect — Winter Donation Platform

WarmConnect is a full-stack community coordination platform that connects winter clothing donors, volunteers, beneficiaries, and administrators through a secure, role-based workflow.

> **Status:** Phases 0–8 (foundation, data persistence, authentication/RBAC, volunteer management, beneficiary requests, React dashboards, pickup scheduling, location discovery, private S3 image uploads, in-app notifications, statistics, and final security/quality hardening) are complete in code and verified locally. **Cloud deployment has not been performed.**

## Problem Statement

Coordinating seasonal winter donations (blankets, jackets, sweaters) across informal channels often leads to duplicate pickups, unverified requests, mismatched quantities, poor visibility into donation status, and exposed personal contact details. WarmConnect replaces ad-hoc tracking with a single auditable platform backed by strict role-based access control, atomic state transitions, and private media storage.

## Project Objectives

- Provide dedicated, role-scoped workflows for **Donors**, **Volunteers**, **Beneficiaries**, and **Administrators**.
- Prevent race conditions and inconsistent state across donation assignments, capacity limits, pickup time slots, and donation-to-request matching.
- Protect user privacy and uploaded images using stateless JWT authentication, ownership checks, BCrypt password hashing, and private S3 storage served through authenticated API endpoints.
- Support local development and automated testing via a persistent file-based H2 `local` Spring profile without requiring live AWS resources.

## Main Features

- **Authentication & RBAC:** Public registration (restricted to `DONOR` and `BENEFICIARY`), login, stateless HS256 JWT bearer tokens, BCrypt strength-12 password hashing, and opt-in first-admin bootstrap.
- **Donation Management:** Create, view, edit, and cancel unmatched `AVAILABLE` donations (`BLANKET`, `JACKET`, `SWEATER`, quantity 1–1,000); enforced lifecycle (`AVAILABLE → ASSIGNED → PICKED_UP → DISTRIBUTED` or `CANCELLED`).
- **Volunteer Management & Location Discovery:** Admin provisioning, self-service profile/service-area/capacity management, normalized whole-phrase service-area matching against pickup locations, and atomic capacity accounting.
- **Pickup Scheduling:** One-hour, minute-aligned pickup windows for assigned donations with transactional 60-minute slot reservation to prevent overlapping volunteer bookings (`SCHEDULED → IN_PROGRESS → COMPLETED`).
- **Beneficiary Requests & Matching:** Submit and cancel own requests with urgency levels (`LOW`, `MEDIUM`, `HIGH`), admin approve/reject with required rejection reason, atomic exclusive whole-donation reservation matching, and distribution-before-fulfillment enforcement.
- **Private Image Uploads:** Optional JPEG, PNG, or WebP upload (max 5 MB) per donation and beneficiary request with MIME + magic-byte signature verification, server-generated UUID S3 keys, SSE-S3 encryption, and authenticated byte streaming (`X-Content-Type-Options: nosniff`, `Cache-Control: no-store`).
- **In-App Notifications:** Recipient-isolated notifications with unread count badge, mark-one-read, mark-all-read, and deterministic deduplication across donation, assignment, pickup, request, matching, distribution, and fulfillment events.
- **Statistics & Reports:** On-demand, role-scoped summary metrics and admin breakdowns across donation statuses, request statuses, pickup statuses, and item types.

## User Roles

| Role | Route | Core Responsibilities |
|---|---|---|
| **Donor** | `/donor` | Register publicly, create/edit/cancel unmatched `AVAILABLE` donations, attach/view donation photos, receive notifications, view personal donation statistics. |
| **Volunteer** | `/volunteer` | Provisioned by Admin; manage availability, service areas, and max active assignments; view assigned donations; confirm pickups and progress scheduled pickups (`SCHEDULED → IN_PROGRESS → COMPLETED`); receive notifications and view personal activity statistics. |
| **Beneficiary** | `/beneficiary` | Register publicly, submit winter-item requests with urgency, cancel own unmatched pending/approved requests, attach/view request photos, track matching/review/fulfillment, receive notifications, view personal request statistics. |
| **Administrator** | `/admin` | Provision and manage volunteers, discover eligible volunteers by pickup location, assign donations, schedule pickups, transition donation statuses, approve/reject beneficiary requests, match available donations, fulfill requests after distribution, view uploaded images, monitor platform-wide statistics. |

## Technology Stack

| Layer | Technology | Version |
|---|---|---|
| Frontend UI | React | `19.3.1` |
| Frontend Routing | React Router DOM | `7.18.8` |
| Frontend Build Tool | Vite | `8.4.4` (range `^8.4.3`) |
| Frontend Linter | Oxlint | `1.98.0` |
| Backend Language | Java | `21` |
| Backend Framework | Spring Boot (Spring MVC, Validation, Security, OAuth2 Resource Server) | `4.2.1` |
| Auth & Crypto | HS256 JWT (Nimbus) & BCrypt (strength 12) | Spring Boot managed |
| AWS SDK | AWS SDK for Java 2.x (`dynamodb`, `s3`, `auth`, `url-connection-client`) | `2.31.54` |
| Persistence (default) | Amazon DynamoDB | Managed AWS service |
| Image Storage (default) | Amazon S3 (private, SSE-S3 `AES256`) | Managed AWS service |
| Persistence (`local` profile) | H2 file database for platform records; local filesystem for uploaded image bytes | Persistent across backend restarts |

## Architecture Overview

WarmConnect uses a layered single-backend architecture: a React SPA communicates over HTTP/JSON and multipart form uploads with a Spring Boot REST API protected by a stateless JWT Resource Server (`SecurityConfig`). Controllers delegate to domain services and repository/storage interfaces, which bind to DynamoDB and S3 by default or persistent H2/local file implementations under the `local` profile. Unmapped routes fail closed.

See [docs/architecture/architecture.md](docs/architecture/architecture.md) for the full Mermaid architecture diagram, component inventory, and design decisions.

## AWS Services Used

| Service | Purpose | Local Development Alternative |
|---|---|---|
| **Amazon DynamoDB** | Primary persistence across 5 tables (`WarmConnectDonations`, `WarmConnectUsers`, `WarmConnectVolunteers`, `WarmConnectBeneficiaryRequests`, `WarmConnectNotifications`) with conditional updates and `TransactWriteItems` for atomic invariants. | H2 file database (`backend/data/warmconnect.mv.db`) |
| **Amazon S3** | Private object storage for optional donation and beneficiary-request images (`donations/<uuid>.<ext>`, `beneficiary-requests/<uuid>.<ext>`) with SSE-S3 (`AES256`) encryption; never exposed publicly or via presigned URLs. | Local files in `backend/data/warmconnect-images` (`local` profile) |
| **IAM / DefaultCredentialsProvider** | Runtime authentication from backend to DynamoDB and S3 using least-privilege execution roles or short-lived credentials (no static keys in source or browser). | Not required when running with `local` profile |

## Project Folder Structure

```text
WarmConnect-Winter-Donation-Platform/
├── README.md
├── backend/
│   ├── mvnw / mvnw.cmd
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/warmconnect/
│       │   ├── BackendApplication.java
│       │   ├── config/          # DynamoDBConfig, S3Config, JwtConfiguration, BootstrapAdminRunner
│       │   ├── controller/      # REST controllers + GlobalExceptionHandler + exception handlers
│       │   ├── dto/             # Validated request/response Java records
│       │   ├── exception/       # Domain conflict and auth exceptions
│       │   ├── model/           # Entities and lifecycle enums
│       │   ├── repository/      # Interfaces + DynamoDB (!local) + InMemory (local) repos
│       │   ├── security/        # SecurityConfig, JwtService
│       │   ├── service/         # Domain services + service/image/
│       │   └── util/            # LocationTextMatcher
│       ├── main/resources/application.properties
│       └── test/java/com/warmconnect/
├── frontend/
│   ├── .env.example
│   ├── package.json
│   ├── vite.config.js
│   ├── tests/services.test.mjs  # Zero-dependency Node unit tests
│   └── src/
│       ├── App.jsx / App.css / index.css / main.jsx / roleRoutes.js
│       ├── components/          # Shared UI, auth guards, NotificationCenter, image components
│       ├── context/             # AuthContext
│       ├── hooks/               # useAuth
│       ├── pages/               # Home, Account, Auth, Donor, Volunteer, Beneficiary, Admin
│       └── services/            # Centralized API client and domain services
└── docs/
    ├── architecture/architecture.md
    ├── database/data-model.md
    ├── api/rest-api.md
    ├── local-setup-guide.md
    ├── aws-deployment-guide.md
    ├── project-demo-guide.md
    ├── team-contributions.md
    ├── submission-checklist.md
    └── phase*.md                # Historical phase reports (Phases 0–8)
```

## Quick Start (Local Development)

Full step-by-step instructions and troubleshooting live in [docs/local-setup-guide.md](docs/local-setup-guide.md).

**Prerequisites:** Java 21, Node.js 20+ and npm. No AWS account is needed for the `local` profile.

### 1. Start the Backend (`local` profile, port `8080`)

In Windows PowerShell:

```powershell
cd backend
$bytes = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)
$env:SPRING_PROFILES_ACTIVE = "local"
.\mvnw.cmd spring-boot:run
```

> Optional: Set `SECURITY_BOOTSTRAP_ADMIN_*` environment variables on first launch to create an initial admin account. See [docs/local-setup-guide.md](docs/local-setup-guide.md).

### 2. Start the Frontend (Vite dev server, port `5173`)

In a second PowerShell terminal:

```powershell
cd frontend
npm ci
Copy-Item .env.example .env.local
npm run dev
```

Vite proxies `/api` requests to `http://localhost:8080`. Open `http://localhost:5173` in your browser.

## Environment Variables

### Backend (`backend/src/main/resources/application.properties`)

| Variable | Default | Required | Purpose |
|---|---|---|---|
| `JWT_SECRET` | _(empty — fails fast)_ | Always | Base64-encoded key for at least 32 random bytes (HS256 signing). Never commit. |
| `JWT_ISSUER` | `https://warmconnect.example` | Recommended | Expected JWT `iss` claim. |
| `JWT_ACCESS_TOKEN_TTL` | `15m` | No | Access token lifetime. |
| `SPRING_PROFILES_ACTIVE` | _(default)_ | Local dev | Set to `local` for persistent H2 repositories and local image storage. |
| `AWS_REGION` | `ap-south-1` | Default profile | AWS region for DynamoDB and S3 clients. |
| `AWS_S3_BUCKET_NAME` | _(empty — returns `503`)_ | Default profile | Private S3 bucket for image uploads. |
| `AWS_DYNAMODB_USERS_TABLE` | `WarmConnectUsers` | Default profile | Users table name. |
| `AWS_DYNAMODB_USERS_EMAIL_INDEX` | `email-index` | Default profile | Users email GSI name. |
| `AWS_DYNAMODB_DONATIONS_DONOR_INDEX` | `donorId-index` | Default profile | Donations donor GSI name. |
| `AWS_DYNAMODB_DONATIONS_VOLUNTEER_INDEX` | `volunteerId-index` | Default profile | Donations volunteer GSI name. |
| `AWS_DYNAMODB_VOLUNTEERS_TABLE` | `WarmConnectVolunteers` | Default profile | Volunteer profiles table name. |
| `AWS_DYNAMODB_VOLUNTEERS_AVAILABILITY_INDEX` | `availability-index` | Default profile | Volunteers availability GSI name. |
| `AWS_DYNAMODB_BENEFICIARY_REQUESTS_TABLE` | `WarmConnectBeneficiaryRequests` | Default profile | Beneficiary requests table name. |
| `AWS_DYNAMODB_BENEFICIARY_REQUESTS_BENEFICIARY_INDEX` | `beneficiaryId-index` | Default profile | Requests beneficiary GSI name. |
| `AWS_DYNAMODB_BENEFICIARY_REQUESTS_STATUS_INDEX` | `status-index` | Default profile | Requests status GSI name. |
| `AWS_DYNAMODB_NOTIFICATIONS_TABLE` | `WarmConnectNotifications` | Default profile | Notifications table name. |
| `SECURITY_BOOTSTRAP_ADMIN_ENABLED` | `false` | Optional | Set `true` only once to bootstrap the first admin account. |
| `SECURITY_BOOTSTRAP_ADMIN_FULL_NAME` | _(empty)_ | If bootstrap enabled | Initial admin full name. |
| `SECURITY_BOOTSTRAP_ADMIN_EMAIL` | _(empty)_ | If bootstrap enabled | Initial admin email. |
| `SECURITY_BOOTSTRAP_ADMIN_PHONE` | _(empty)_ | If bootstrap enabled | Initial admin phone (`+` and 8–15 digits). |
| `SECURITY_BOOTSTRAP_ADMIN_PASSWORD` | _(empty)_ | If bootstrap enabled | Strong initial admin password (12–72 chars). |

> Note: `aws.dynamodb.table-name` is currently set literally to `WarmConnectDonations` in `application.properties` without an env-var placeholder; override it via Spring Boot property configuration (e.g., `AWS_DYNAMODB_TABLE_NAME` is **not** mapped by default) if a custom table name is needed.

### Frontend (`frontend/.env.example`)

| Variable | Default | Purpose |
|---|---|---|
| `VITE_API_BASE_URL` | `/api` | API base path used by the browser client. |
| `VITE_BACKEND_URL` | `http://localhost:8080` | Vite dev server proxy target for `/api`. |

Never place secrets, AWS credentials, or bucket names in `VITE_*` variables — Vite bundles them into client-side code.

## Testing & Verification

```powershell
# Backend (168 tests; uses local/mocked stores — no live AWS required)
cd backend
.\mvnw.cmd clean verify

# Frontend unit tests, lint, and production build
cd ..\frontend
node --test tests/services.test.mjs
npm run lint
npm run build
```

## Documentation Index

- **Architecture:** [docs/architecture/architecture.md](docs/architecture/architecture.md)
- **Database & DynamoDB Schema:** [docs/database/data-model.md](docs/database/data-model.md)
- **REST API Contracts:** [docs/api/rest-api.md](docs/api/rest-api.md)
- **Local Setup Guide:** [docs/local-setup-guide.md](docs/local-setup-guide.md)
- **AWS Deployment Preparation:** [docs/aws-deployment-guide.md](docs/aws-deployment-guide.md)
- **Project Demo & Video Guide:** [docs/project-demo-guide.md](docs/project-demo-guide.md)
- **Team Contributions:** [docs/team-contributions.md](docs/team-contributions.md)
- **Submission Checklist:** [docs/submission-checklist.md](docs/submission-checklist.md)
- **Final Security & Hardening Report:** [docs/phase8-final-testing-security.md](docs/phase8-final-testing-security.md)

Historical phase reports (`docs/PHASE0-REPORT.md` through `docs/phase7-step5-statistics-reports.md` and `docs/database/phase1-dynamodb-integration.md`) are preserved in `docs/`.

## Known Limitations & Deployment Prerequisites

- **Not yet deployed:** AWS tables, GSIs, private S3 bucket, IAM execution role, TLS termination, CSP headers, and CORS (if cross-origin) must be provisioned before production rollout. See [docs/aws-deployment-guide.md](docs/aws-deployment-guide.md).
- **Stateless JWT revocation:** Disabled users cannot log in or perform donor creation / volunteer actions, but unexpired tokens (`15m` default TTL) remain usable for beneficiary, notification, and read-only endpoints until expiry.
- **Scan-based admin queries:** Admin statistics, request-match candidate discovery, and admin notification fan-out use paginated table scans. Evaluate GSIs or event-driven aggregation for high-volume scale.
- **Synchronous notifications:** Notification persistence runs synchronously after the primary lifecycle write.
- **Unpaginated HTTP lists & latest-only schedules:** List endpoints return full collections, and reschedules overwrite the previous pickup timestamp.
- **Image handling:** Uploads validate headers (magic bytes) without full pixel re-encoding or malware scanning; one image per record with no replace/delete API; assigned volunteers can fetch donation images via API, though `VolunteerDonationResponse` does not yet expose `imageAvailable` to render them in the volunteer dashboard.
- **Browser storage:** Access tokens live in `sessionStorage`; deploy behind a strict Content Security Policy (CSP).
- **Spring Boot 4 / Spring 7 deprecation note:** Compiler warnings note deprecated `HttpStatus.PAYLOAD_TOO_LARGE` (favoring `CONTENT_TOO_LARGE`); HTTP `413` behavior is unaffected.
- **No automated browser E2E suite:** Frontend checks cover Node unit tests, Oxlint, and Vite builds; interactive UI flows should be smoke-tested in staging.
