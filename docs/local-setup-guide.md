# WarmConnect Local Setup Guide

This guide walks through running and testing WarmConnect completely locally using Windows PowerShell. No AWS account or live cloud resources are required when using the `local` Spring profile.

## Prerequisites

- **Java 21 (JDK 21)** — verify with `java -version`
- **Maven wrapper** — included in `backend/mvnw.cmd` (Windows) and `backend/mvnw` (macOS/Linux); no global Maven install required
- **Node.js 20+ and npm** — verify with `node -v` and `npm -v`
- **Git** — for repository checks

## 1. Backend Setup (`local` Profile)

The `local` profile uses an H2 file database for users, donations, beneficiary requests, volunteer profiles, and notifications, and stores uploaded image bytes under `backend/data/warmconnect-images`. These files remain available across backend restarts. The AWS-profile DynamoDB and S3 implementations are unchanged.

Open PowerShell in the repository root and run:

```powershell
cd backend

# Generate a Base64-encoded 32-byte JWT signing key.
# Keep the same key between restarts if existing tokens must remain verifiable.
$bytes = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)

# Use the persistent H2 database and local file-based image storage.
$env:SPRING_PROFILES_ACTIVE = "local"

# Start Spring Boot on http://localhost:8080
.\mvnw.cmd spring-boot:run
```

By default, the database is stored at `backend/data/warmconnect.mv.db`; uploaded images are stored under `backend/data/warmconnect-images`. Both paths are ignored by Git. Set `WARMCONNECT_LOCAL_DB_URL` or `WARMCONNECT_LOCAL_STORAGE_DIRECTORY` to change them. Back up the database and image directory together.

> Never commit generated `JWT_SECRET` values or save them into `application.properties`. Use a stable secret from a local secret manager or environment for routine restarts; rotating it invalidates existing JWTs but does not delete database records.

### Optional: Bootstrap an Initial Admin Account

Public registration (`/api/auth/register`) only allows `DONOR` and `BENEFICIARY` accounts. Volunteer accounts are provisioned from the administrator dashboard. To create the initial administrator locally, set the bootstrap variables in the **same PowerShell session** before the first run:

```powershell
$env:SECURITY_BOOTSTRAP_ADMIN_ENABLED = "true"
$env:SECURITY_BOOTSTRAP_ADMIN_FULL_NAME = "Local Admin"
$env:SECURITY_BOOTSTRAP_ADMIN_EMAIL = "admin@example.org"
$env:SECURITY_BOOTSTRAP_ADMIN_PHONE = "+14155550100"
$env:SECURITY_BOOTSTRAP_ADMIN_PASSWORD = "<choose-a-strong-12+-char-password>"
```

Password rules require 12–72 characters (at most 72 UTF-8 bytes) with uppercase, lowercase, a digit, and a special character.

Bootstrap is idempotent: the configured email is created only when absent, and the persisted admin account remains available after restarts even if bootstrap is disabled afterward. Keep the bootstrap password in an environment/secret manager, never in source control. For later runs, the bootstrap flag can be unset or set to `false`.

### Login and dashboard routes

The shared login page is `http://localhost:5173/login`; after authentication, users are routed by their assigned role:

| Role | Dashboard route | Account access |
|---|---|---|
| Donor | `http://localhost:5173/donor` | Public registration at `/register` |
| Beneficiary | `http://localhost:5173/beneficiary` | Public registration at `/register` |
| Volunteer | `http://localhost:5173/volunteer` | Provisioned by an administrator; no public registration |
| Administrator | `http://localhost:5173/admin` | Created by the secure bootstrap configuration; no public registration |

## 2. Frontend Setup

Open a **second** PowerShell terminal in the repository root:

```powershell
cd frontend
npm ci
Copy-Item .env.example .env.local
npm run dev
```

Vite serves the app at `http://localhost:5173` and proxies `/api` requests to `http://localhost:8080`.

### Frontend Environment Variables (`frontend/.env.example`)

| Variable | Default | Purpose |
|---|---|---|
| `VITE_API_BASE_URL` | `/api` | Base URL/path used by `frontend/src/services/api.js` |
| `VITE_BACKEND_URL` | `http://localhost:8080` | Vite dev proxy target |

## 3. Running Against Non-Local (DynamoDB + S3) Profile

Only run without `SPRING_PROFILES_ACTIVE=local` if you have provisioned the required AWS tables, GSIs, private S3 bucket, and IAM permissions described in [aws-deployment-guide.md](aws-deployment-guide.md), and supplied AWS credentials via the AWS SDK `DefaultCredentialsProvider` chain. Always set `JWT_SECRET` and `AWS_S3_BUCKET_NAME`.

## 4. Test and Build Commands

```powershell
# Backend full clean build and test suite (168 tests, no live AWS)
cd backend
.\mvnw.cmd clean verify

# Frontend unit tests (built-in Node test runner, zero extra dependencies)
cd ..\frontend
node --test tests/services.test.mjs

# Frontend linting
npm run lint

# Frontend production build
npm run build

# Repository whitespace check
cd ..
git diff --check
```

## 5. Common Errors and Solutions

| Symptom | Cause | Solution |
|---|---|---|
| `JWT_SECRET must contain a Base64-encoded key` on startup (also seen in `backend/startup-error.txt`) | `JWT_SECRET` was not set in the current terminal session. | Generate and assign `$env:JWT_SECRET` in the same PowerShell session before starting the backend. |
| `JWT_SECRET must decode to at least 32 bytes` | Key is valid Base64 but too short for HS256. | Generate at least 32 random bytes and Base64-encode them. |
| `503 Service Unavailable` when uploading/reading images | Default profile running with empty `AWS_S3_BUCKET_NAME`. | Use `$env:SPRING_PROFILES_ACTIVE = "local"` for local dev, or configure `AWS_S3_BUCKET_NAME`. |
| `Unable to connect to WarmConnect` in browser | Backend is not running on port `8080`, or `VITE_BACKEND_URL` points elsewhere. | Start the backend first and confirm `http://localhost:8080` matches `frontend/.env.local`. |
| `400 Bad Request` on registration or volunteer provisioning | Weak password or invalid phone format. | Use 12–72 chars with upper, lower, digit, and symbol; use phone format `^\+?[1-9][0-9]{7,14}$` (e.g., `+14155550123`). |
| `413 Payload Too Large` on image upload | Image exceeds 5 MB limit. | Compress or choose a JPEG, PNG, or WebP file ≤ 5 MB. |
| `415 Unsupported Media Type` on image upload | File extension/MIME type is not JPEG/PNG/WebP, or file header bytes do not match declared MIME type. | Upload a genuine JPEG, PNG, or WebP image. |
| Login fails after restarting backend in `local` mode | The H2 file path or local data directory changed, or database files were removed. | Keep the same `WARMCONNECT_LOCAL_DB_URL` and `backend/data` directory; the admin bootstrap is only needed for initial creation. |
| `mvn` not recognized | Global Maven is not installed. | Use `.\mvnw.cmd` inside `backend\`. |
