# Phase 3 - Authentication and RBAC

Phase 3 adds user registration, password login, signed JWT access tokens, and URL-based role authorization. Donation CRUD and status behavior remain unchanged; donation routes are intentionally not ownership-protected in this phase.

## Authentication Architecture

- Spring Security runs statelessly and Spring OAuth2 Resource Server validates bearer JWTs on protected requests.
- `AuthService` normalizes email addresses, restricts public roles, stores BCrypt password hashes, and uses a generic login failure for unknown, incorrect, or disabled accounts.
- JWTs are signed with HMAC-SHA256. `userId` is the subject and is also included with `email` and `role` claims.
- The password encoder uses BCrypt strength 12. Password hashes are excluded from JSON serialization and are not included in authentication API response DTOs.
- `InMemoryUserRepository` is active only with the `local` profile. The default profile uses `DynamoDBUserRepository`.
- JWT signing configuration is mandatory in every profile. Startup fails if the issuer is absent, the key is absent/invalid Base64/shorter than 32 decoded bytes, or token lifetime is not positive. The resource-server decoder validates signature, issuer, and standard timestamps.

## Authentication API

### `POST /api/auth/register`

Public registration accepts a `RegisterRequest`:

```json
{
  "fullName": "Example Donor",
  "email": "donor@example.org",
  "phone": "+14155550123",
  "password": "<strong password supplied by the user>",
  "role": "DONOR"
}
```

`role` must be `DONOR` or `BENEFICIARY`. `ADMIN` and `VOLUNTEER` cannot be created through public registration. Full name, email, phone, password, and role are validated. Password policy requires at least 12 characters, upper- and lowercase letters, a digit, a special character, and no more than 72 UTF-8 bytes. Email is trimmed and normalized to lowercase before uniqueness checks and storage.

Success returns `201 Created` with only `userId`, normalized `email`, and `role`. Invalid requests or disallowed roles return `400`; duplicate email returns `409`.

### `POST /api/auth/login`

Request:

```json
{
  "email": "donor@example.org",
  "password": "<account password>"
}
```

Success returns `200 OK` with `accessToken`, `tokenType` (`Bearer`), `expiresIn` (seconds), and non-secret identity fields. Invalid email/password combinations and disabled accounts return the same `401 Unauthorized` message. Passwords and tokens are not logged.

### `GET /api/auth/me`

Requires `Authorization: Bearer <accessToken>`. Returns only the authenticated token identity: `userId`, `email`, and `role`. Missing, invalid, expired, or malformed-identity tokens return `401`.

## JWT Claims and Expiration

Tokens use the `HS256` algorithm and issuer `https://warmconnect.example`.

| Claim | Value |
|---|---|
| `sub` | User ID |
| `userId` | User ID |
| `email` | Normalized email |
| `role` | One of `DONOR`, `VOLUNTEER`, `BENEFICIARY`, `ADMIN` |
| `iat` | Issued-at timestamp |
| `exp` | Expiration timestamp |
| `iss` | `https://warmconnect.example` |

The default access-token lifetime is 15 minutes; configure it with `JWT_ACCESS_TOKEN_TTL` using a Spring duration (for example `15m`). Tokens are stateless and cannot be individually revoked before expiry. Rotating the HMAC key invalidates all outstanding tokens.

## Roles and Access Rules

| Route | Access |
|---|---|
| `POST /api/auth/register` | Public; only `DONOR` or `BENEFICIARY` can be self-registered |
| `POST /api/auth/login` | Public |
| `GET /api/auth/me` | Any authenticated role |
| `/api/admin/**` | `ADMIN` only; no admin business endpoints are implemented yet |
| Existing `/api/donations/**` | Existing public behavior retained |

Volunteer and admin accounts require a controlled provisioning workflow that is not part of this phase. Donation operations do not yet bind a donation to the authenticated donor; ownership-sensitive authorization must be added after the donation model and registration flow carry a trusted owner ID.

## Configuration and Local Testing

| Environment variable | Purpose | Default |
|---|---|---|
| `JWT_SECRET` | Base64-encoded random HMAC key; must decode to at least 32 bytes | Required |
| `JWT_ISSUER` | Expected issuer value embedded in tokens and validated on requests | `https://warmconnect.example` |
| `JWT_ACCESS_TOKEN_TTL` | Access-token duration | `15m` |
| `AWS_REGION` | AWS SDK region | `ap-south-1` |
| `AWS_DYNAMODB_USERS_TABLE` | User table name | `WarmConnectUsers` |
| `AWS_DYNAMODB_USERS_EMAIL_INDEX` | Email GSI name | `email-index` |
| `SPRING_PROFILES_ACTIVE` | Select `local` in-memory repositories for local runs | Spring default profile |

Generate a per-environment secret and start locally with in-memory storage in PowerShell:

```powershell
$bytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes)
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)
$env:SPRING_PROFILES_ACTIVE = "local"
Push-Location backend
.\mvnw.cmd spring-boot:run
Pop-Location
```

Do not put the generated value in source, shell history, documentation, or committed environment files. The AWS SDK `DefaultCredentialsProvider` continues to supply AWS credentials; no access keys are configured by this feature.
Set `JWT_ISSUER` to the stable issuer identifier for the deployment; the reserved `.example` default is for local development and tests.

Run all unit, repository, MVC, security, and existing donation tests from `backend/`:

```powershell
.\mvnw.cmd clean verify
```

Test signing keys are generated in memory by the test setup. Repository tests use mocked DynamoDB clients; security API tests use the `local` profile. No live AWS call or write is required for verification.

## DynamoDB Deployment Prerequisites

The default repository expects a separate `WarmConnectUsers` table. Create it through the deployment owner's approved infrastructure process; this application does not create tables, GSIs, or policies.

| Resource | Required definition |
|---|---|
| Table | `WarmConnectUsers` |
| Partition key | `userId`, String; no sort key |
| GSI | `email-index`, partition key `email`, String |
| GSI projection | `KEYS_ONLY`; repository follows the indexed `userId` with a strongly consistent base-table read |

User items have `recordType=USER` and include the user model fields, including only a BCrypt password hash. Email is normalized to lowercase. Since DynamoDB GSIs do not enforce uniqueness, registration atomically writes the user and a conditional email-reservation item using `TransactWriteItems`. The reservation key is `EMAIL#` plus the SHA-256 hex digest of the normalized email; it stores the owning user ID and has no `email` attribute, so it is absent from the GSI. The reservation fallback also supports immediate email lookup before the GSI has propagated.

The later IAM policy must grant only the needed actions:

- `dynamodb:GetItem` on the `WarmConnectUsers` table.
- `dynamodb:Query` on the `WarmConnectUsers/email-index` GSI.
- `dynamodb:TransactWriteItems` on the `WarmConnectUsers` table.

Scope resources to the table ARN and its `/index/email-index` ARN where applicable. Do not broaden or replace the existing donation-table permissions for this feature.

## Security Limitations and Next Steps

- No email verification, password reset, refresh tokens, MFA, login throttling, lockout, or administrative user-management API is included.
- HMAC tokens are not revocable individually; short expiry and controlled key rotation are required.
- Public registration permits self-selection only between donor and beneficiary. Volunteer/admin provisioning remains an operational requirement.
- Donation endpoints remain public and do not enforce donor ownership or role permissions. Add authenticated owner IDs and authorization checks in a later integration phase before exposing private donation data.
- Production HTTPS termination, DynamoDB encryption settings, backup/retention, and IAM deployment were not inspected or configured here.
