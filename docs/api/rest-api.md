# REST API Contracts

This document distinguishes the API observed in source from a minimal proposed contract for the beneficiary request and admin approval requirement. Proposed routes are design notes only and are not implemented.

## Service Catalog

| Service | Port | Category | Purpose |
|---|---|---|---|
| Frontend | Vite default when running locally; not configured in source | Browser client | React starter UI; no API integration |
| Backend | Not configured; Spring Boot default applies when run without overrides | API | Authentication and donation REST endpoints |

There is one backend application. No gateway, independently deployed business service, message broker, service discovery, or Docker/Kubernetes service definition was found.

## API Endpoints Inventory - Implemented

| Service | Method | Path | Request Type | Response Type |
|---|---|---|---|---|
| Backend `DonationController` | POST | `/api/donations` | JSON body `DonationRequest`; Jakarta validation applied | `201 Created`, JSON `Donation`; invalid input returns `400` using Spring's default error handling |
| Backend `DonationController` | GET | `/api/donations` | None | `200 OK`, JSON list of `Donation` objects |
| Backend `DonationController` | GET | `/api/donations/{id}` | `id` path parameter is the `donationId` | `200 OK`, JSON `Donation`; `404 Not Found` if absent |
| Backend `DonationController` | PUT | `/api/donations/{id}` | JSON body `DonationRequest`; updates donor name, item type, quantity, and pickup location | `200 OK`, JSON `Donation`; `400 Bad Request` on validation failure; `404 Not Found` if absent |
| Backend `DonationController` | PATCH | `/api/donations/{id}/status` | JSON body `DonationStatusRequest` | `200 OK`, JSON `Donation`; `400 Bad Request` for invalid status/body; `404 Not Found` if absent; `409 Conflict` for invalid or stale transitions |
| Backend `AuthController` | POST | `/api/auth/register` | JSON body `RegisterRequest`; public role restricted to `DONOR` or `BENEFICIARY` | `201 Created`, JSON user identity; `400 Bad Request` for invalid input or disallowed role; `409 Conflict` for duplicate email |
| Backend `AuthController` | POST | `/api/auth/login` | JSON body `LoginRequest` | `200 OK`, JSON `AuthResponse` with signed bearer token; `400 Bad Request` for invalid body; `401 Unauthorized` for invalid credentials |
| Backend `AuthController` | GET | `/api/auth/me` | Bearer JWT | `200 OK`, JSON `UserIdentityResponse`; `401 Unauthorized` for missing or invalid token |

The list is unpaginated at the HTTP contract and its order is not defined. In the default profile it scans DynamoDB until all pages are read; with the `local` profile it reads the in-memory repository. Detail updates preserve `donationId`, `createdAt`, `volunteerId`, and `status`. There is no API version prefix or project-wide error response contract. Authentication endpoints use concise auth-specific validation and duplicate-email errors. Automated tests use mocked DynamoDB clients or local repositories and do not read or write the live tables.

### Authentication and Authorization

`/api/auth/register` and `/api/auth/login` are public. `/api/auth/me` requires a valid JWT. Every `/api/admin/**` path requires `ROLE_ADMIN`. Donation endpoints remain public and do not enforce role or donor ownership checks because the current `Donation` model has no authenticated donor reference; this is a documented follow-up, not a Phase 3 omission.

### Donation Status Lifecycle

The only accepted statuses are `AVAILABLE`, `ASSIGNED`, `PICKED_UP`, `DISTRIBUTED`, and `CANCELLED`. The allowed transitions are:

| Current | Allowed next statuses |
|---|---|
| `AVAILABLE` | `ASSIGNED`, `CANCELLED` |
| `ASSIGNED` | `PICKED_UP`, `AVAILABLE`, `CANCELLED` |
| `PICKED_UP` | `DISTRIBUTED` |
| `DISTRIBUTED` | None |
| `CANCELLED` | None |

`AVAILABLE -> ASSIGNED` requires a nonblank `volunteerId` in the patch body. `ASSIGNED -> AVAILABLE` clears the stored volunteer ID. Other allowed transitions preserve it. Self-transitions and all unlisted transitions return `409 Conflict`; malformed/unsupported status values and invalid request bodies return `400 Bad Request`.

## Proposed API Contracts - Not Implemented

These are narrow proposals to express the requested workflow; confirm naming, rejection behavior, identity provider, and authorization policy before implementation.

| Actor | Proposed method and path | Request / response intent |
|---|---|---|
| Beneficiary | `POST /api/beneficiary-requests` | Submit a request; return `201 Created` with state `PENDING_REVIEW` |
| Beneficiary | `GET /api/beneficiary-requests/mine` | List only the authenticated beneficiary's requests |
| Admin | `GET /api/admin/beneficiary-requests?status=PENDING_REVIEW` | Review requests awaiting a decision |
| Admin | `PATCH /api/admin/beneficiary-requests/{requestId}/decision` | Approve or reject; persist reviewer and decision time |

The backend must reject distribution of a request unless its state is approved. The decision states above are proposed; a distribution lifecycle and volunteer assignment contract remain to be specified.

## Management & Observability Endpoints

No Spring Boot Actuator dependency, health endpoint, custom metrics, or management endpoint configuration was found.

| Service | Endpoint | Custom metrics |
|---|---|---|
| Backend | None discovered | None discovered |

## DTOs & Contracts

- `DonationRequest` is a Java record used as the POST body. It validates donor name, item type, quantity, and pickup location.
- `DonationStatusRequest` is a Java record with an enum-typed status and optional `volunteerId`; the volunteer is required only for assignment.
- `RegisterRequest` accepts account details and a `DONOR` or `BENEFICIARY` role; the password must meet the configured strength rules.
- `LoginRequest` contains email and password. `AuthResponse` contains a bearer token, expiry in seconds, and non-secret identity fields.
- `UserIdentityResponse` exposes only user ID, email, and role; password hashes are not returned.
- `Donation` is a mutable model returned directly as the response. No distinct response DTO exists.
- There are no gateway/composition DTOs, OpenAPI/Swagger specification, protobuf schema, or GraphQL schema.
- Spring MVC's configured Jackson support serializes request and response objects.

## Communication Patterns

- Current communication is synchronous HTTP from a browser to Spring MVC, followed by direct controller-service-repository method calls.
- No asynchronous messaging, retry policy, circuit breaker, timeout configuration, service discovery, or API gateway was found.
- Spring Security OAuth2 Resource Server validates HMAC-signed JWT bearer tokens without server-side HTTP sessions. The `role` claim maps to a `ROLE_...` authority; admin paths require `ROLE_ADMIN`.
- Donation endpoints remain publicly callable and are not ownership-protected. Do not rely on the current API for private donor or pickup-location data until ownership-aware authorization is integrated.
- No TLS termination or CORS policy is configured in the inspected application files. Deployment-level TLS was not assessed.
- Authentication request validation returns a generic `400` response; duplicate email returns `409`. Invalid login returns the same generic `401` reason for unknown email, wrong password, and disabled users. Authorization failures return `401` or `403`.

## Service Technology Matrix

| Service | Web | Data access | Discovery | Gateway | Actuator | Cache | Metrics |
|---|---|---|---|---|---|---|---|
| Frontend | React/Vite | None | None | None | N/A | None | None |
| Backend | Spring MVC, Spring Security Resource Server | DynamoDB by default, in-memory with `local` profile | None | None | None | None | None |

## Service Communication Sequence - Current Donation Creation

<!-- mermaid-checked: every participant uses `participant Id as "Label"`, no \n in aliases/messages/notes, every alt/opt/loop closed by end, no `:` inside any alias -->
```mermaid
sequenceDiagram
    participant Client as "Browser Client"
    participant API as "Spring Boot API"
    participant Controller as "Donation Controller"
    participant Service as "Donation Service"
    participant Dynamo as "DynamoDB Repository"
    participant Table as "WarmConnectDonations Table"

    Client->>API: POST /api/donations with DonationRequest
    API->>Controller: Validate and route request
    Controller->>Service: registerDonation
    Service->>Dynamo: save Donation
    Dynamo->>Table: Put item
    Table-->>Dynamo: Stored item
    Dynamo-->>Service: Stored Donation
    Service-->>Controller: Donation
    Controller-->>API: 201 Created with Donation
    API-->>Client: JSON Donation response
```
