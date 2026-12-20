# WarmConnect Local Setup Guide

This guide walks through running and testing WarmConnect completely locally using Windows PowerShell. No AWS account or live cloud resources are required when using the `local` Spring profile.

## Prerequisites

- **Java 21 (JDK 21)** — verify with `java -version`
- **Maven wrapper** — included in `backend/mvnw.cmd` (Windows) and `backend/mvnw` (macOS/Linux); no global Maven install required
- **Node.js 20+ and npm** — verify with `node -v` and `npm -v`
- **Git** — for repository checks

## 1. Backend Setup (`local` Profile)

The `local` profile swaps DynamoDB repositories and S3 storage for process-local in-memory `ConcurrentHashMap` implementations. Data resets when the backend stops.

Open PowerShell in the repository root and run:

```powershell
cd backend

# Generate a fresh Base64-encoded 32-byte JWT signing key for this session
$bytes = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)

# Use in-memory repositories and local image storage
$env:SPRING_PROFILES_ACTIVE = "local"

# Start Spring Boot on http://localhost:8080
.\mvnw.cmd spring-boot:run
```

> Never commit generated `JWT_SECRET` values or save them into `application.properties`.

### Optional: Bootstrap an Initial Admin Account

Public registration (`/api/auth/register`) only allows `DONOR` and `BENEFICIARY` accounts. To log in as an administrator locally, set the bootstrap variables in the **same PowerShell session** before running `.\mvnw.cmd spring-boot:run`:

```powershell
$env:SECURITY_BOOTSTRAP_ADMIN_ENABLED = "true"
$env:SECURITY_BOOTSTRAP_ADMIN_FULL_NAME = "Local Admin"
$env:SECURITY_BOOTSTRAP_ADMIN_EMAIL = "admin@example.org"
$env:SECURITY_BOOTSTRAP_ADMIN_PHONE = "+14155550100"
$env:SECURITY_BOOTSTRAP_ADMIN_PASSWORD = "<choose-a-strong-12+-char-password>"
```

Password rules require 12–72 characters (at most 72 UTF-8 bytes) with uppercase, lowercase, a digit, and a special character.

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
| Login fails after restarting backend in `local` mode | In-memory store resets on every restart. | Re-register test accounts (or keep `SECURITY_BOOTSTRAP_ADMIN_*` set during local sessions). |
| `mvn` not recognized | Global Maven is not installed. | Use `.\mvnw.cmd` inside `backend\`. |
