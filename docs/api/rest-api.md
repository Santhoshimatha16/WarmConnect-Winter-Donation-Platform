# REST API Contracts

This document records implemented donation, authentication, volunteer, and beneficiary-request APIs. Request identity is taken from the validated JWT subject; review, matching, and fulfillment operations are ADMIN-only.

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
| Backend `VolunteerController` | POST | `/api/volunteers/me/profile` | Bearer JWT; JSON body `VolunteerProfileRequest` | `201 Created`, JSON `VolunteerProfileResponse`; VOLUNTEER only |
| Backend `VolunteerController` | GET | `/api/volunteers/me/profile` | Bearer JWT | `200 OK`, JSON `VolunteerProfileResponse`; `404 Not Found` if no profile; VOLUNTEER only |
| Backend `VolunteerController` | PUT | `/api/volunteers/me/profile` | Bearer JWT; JSON body `VolunteerProfileRequest` | `200 OK`, JSON `VolunteerProfileResponse`; `404 Not Found` if no profile; `409 Conflict` if capacity is below active assignments; VOLUNTEER only |
| Backend `VolunteerController` | GET | `/api/volunteers/me/donations` | Bearer JWT | `200 OK`, JSON list of the caller's assigned or picked-up `VolunteerDonationResponse`; VOLUNTEER only |
| Backend `VolunteerController` | POST | `/api/volunteers/me/donations/{donationId}/pickup` | Bearer JWT; `donationId` path parameter | `200 OK`, `VolunteerDonationResponse`; `404 Not Found` for missing or another volunteer's donation; `409 Conflict` for invalid lifecycle; VOLUNTEER only |
| Backend `AdminVolunteerController` | POST | `/api/admin/volunteers` | Bearer JWT; JSON body `VolunteerProvisionRequest` | `201 Created`, JSON `VolunteerProfileResponse`; creates a VOLUNTEER account with a BCrypt password hash; ADMIN only |
| Backend `AdminVolunteerController` | GET | `/api/admin/volunteers` | Bearer JWT | `200 OK`, JSON list of `VolunteerProfileResponse`; ADMIN only |
| Backend `AdminVolunteerController` | GET | `/api/admin/volunteers/eligible?pickupLocation=...` | Bearer JWT; `pickupLocation` query parameter | `200 OK`, JSON eligible volunteer profiles; ADMIN only |
| Backend `AdminVolunteerController` | PUT | `/api/admin/volunteers/{volunteerId}/profile` | Bearer JWT; JSON body `VolunteerProfileRequest` | `200 OK`, JSON `VolunteerProfileResponse`; `404 Not Found` if profile is absent; `409 Conflict` if capacity is below active assignments; ADMIN only |
| Backend `AdminVolunteerController` | POST | `/api/admin/donations/{donationId}/assignment` | Bearer JWT; JSON body `VolunteerAssignmentRequest` | `200 OK`, JSON `VolunteerDonationResponse`; `404 Not Found` if donation/profile is absent; `409 Conflict` for unavailable, full, ineligible or conflicting assignment; ADMIN only |
| Backend `BeneficiaryRequestController` | POST | `/api/beneficiary/requests` | BENEFICIARY JWT; JSON body `BeneficiaryRequestCreateRequest` | `201 Created`, JSON `BeneficiaryRequestResponse`; `400 Bad Request` on invalid fields |
| Backend `BeneficiaryRequestController` | GET | `/api/beneficiary/requests` | BENEFICIARY JWT | `200 OK`, only the authenticated beneficiary's requests |
| Backend `BeneficiaryRequestController` | GET | `/api/beneficiary/requests/{requestId}` | BENEFICIARY JWT | `200 OK`; `404 Not Found` for missing or another beneficiary's request |
| Backend `BeneficiaryRequestController` | PATCH | `/api/beneficiary/requests/{requestId}/cancel` | BENEFICIARY JWT | `200 OK`; `404 Not Found` if not owned or absent; `409 Conflict` if the request is no longer cancellable |
| Backend `AdminBeneficiaryRequestController` | GET | `/api/admin/beneficiary-requests?status={status}` | ADMIN JWT; optional `BeneficiaryRequestStatus` query parameter | `200 OK`, all requests or requests with the requested status |
| Backend `AdminBeneficiaryRequestController` | POST | `/api/admin/beneficiary-requests/{requestId}/approve` | ADMIN JWT | `200 OK`; `404 Not Found` if absent; `409 Conflict` unless currently `PENDING` |
| Backend `AdminBeneficiaryRequestController` | POST | `/api/admin/beneficiary-requests/{requestId}/reject` | ADMIN JWT; JSON body `BeneficiaryRequestRejection` with required reason | `200 OK`; `400 Bad Request` for invalid reason; `404 Not Found` if absent; `409 Conflict` unless currently `PENDING` |
| Backend `AdminBeneficiaryRequestController` | GET | `/api/admin/beneficiary-requests/{requestId}/matches` | ADMIN JWT | `200 OK`, currently available compatible donation candidates; `409 Conflict` unless the request is approved and unmatched |
| Backend `AdminBeneficiaryRequestController` | PUT | `/api/admin/beneficiary-requests/{requestId}/match` | ADMIN JWT; JSON body `DonationMatchRequest` with `donationId` | `200 OK`; `404 Not Found` if request/donation is absent; `409 Conflict` if either record changed or is incompatible |
| Backend `AdminBeneficiaryRequestController` | POST | `/api/admin/beneficiary-requests/{requestId}/fulfill` | ADMIN JWT | `200 OK`; `404 Not Found` if request is absent; `409 Conflict` until the matched donation is `DISTRIBUTED` |

The list endpoints are unpaginated at the HTTP contract and their order is not defined. In the default profile, list/query repository operations read DynamoDB pages; with the `local` profile they read in-memory repositories. Detail updates preserve `donationId`, `createdAt`, `volunteerId`, and `status`. Volunteer responses omit donor names and user credential data. There is no API version prefix or project-wide error response contract. Authentication endpoints use concise auth-specific validation and duplicate-email errors. Automated tests use mocked DynamoDB clients or local repositories and do not read or write the live tables.

### Authentication and Authorization

`/api/auth/register` and `/api/auth/login` are public. `/api/auth/me` requires a valid JWT. Every `/api/admin/**` path requires `ROLE_ADMIN`; every `/api/volunteers/**` path requires `ROLE_VOLUNTEER`; every `/api/beneficiary/**` path requires `ROLE_BENEFICIARY`. Beneficiary request ownership uses the validated JWT subject and is enforced by the service/repository; the client cannot select a beneficiary ID. The donation status PATCH endpoint requires ADMIN so status changes cannot bypass assignment capacity accounting. Other existing donation endpoints retain their previous access behavior and do not enforce donor ownership because the current `Donation` model has no authenticated donor reference; donor ownership authorization remains a follow-up.

### Donation Status Lifecycle

The only accepted statuses are `AVAILABLE`, `ASSIGNED`, `PICKED_UP`, `DISTRIBUTED`, and `CANCELLED`. The allowed transitions are:

| Current | Allowed next statuses |
|---|---|
| `AVAILABLE` | `ASSIGNED`, `CANCELLED` |
| `ASSIGNED` | `PICKED_UP`, `AVAILABLE`, `CANCELLED` |
| `PICKED_UP` | `DISTRIBUTED` |
| `DISTRIBUTED` | None |
| `CANCELLED` | None |

`AVAILABLE -> ASSIGNED` is available only through the ADMIN assignment endpoint or ADMIN status PATCH and requires an eligible volunteer. A volunteer must be enabled, available, below capacity, and serve the normalized pickup-location area. The DynamoDB implementation conditionally updates the donation and increments volunteer capacity in one transaction. `ASSIGNED -> PICKED_UP` can only be performed by the assigned volunteer. `ASSIGNED -> AVAILABLE|CANCELLED` and `PICKED_UP -> DISTRIBUTED` remain ADMIN transitions and atomically release capacity. `ASSIGNED -> AVAILABLE` clears the stored volunteer ID; other allowed transitions preserve it. Self-transitions and all unlisted transitions return `409 Conflict`; malformed/unsupported status values and invalid request bodies return `400 Bad Request`.

### Volunteer Profile and Assignment Rules

Volunteer profiles are keyed by the authenticated volunteer user ID; clients cannot choose another identity on self-service routes. Service areas are normalized by trimming and case-folding, then compared to the donation's pickup location (exact normalized match; no geospatial matching is implemented). Creating a profile counts any existing assigned/picked-up donations before accepting its capacity. Marking a volunteer unavailable blocks new assignments and leaves current assignments untouched. An assignment that loses a race or violates current availability/capacity returns `409 Conflict`.

Volunteer profile responses include profile and capacity fields only. Volunteer donation responses exclude donor name and `volunteerId`; the dashboard query filters by the validated JWT subject and returns only `ASSIGNED` or `PICKED_UP` donations for that user. A request for another volunteer's pickup operation returns `404` to avoid disclosing assignment ownership.

## Beneficiary Request Lifecycle and Matching

Request statuses are `PENDING`, `APPROVED`, `REJECTED`, `FULFILLED`, and `CANCELLED`. Allowed transitions are `PENDING -> APPROVED|REJECTED|CANCELLED` and `APPROVED -> FULFILLED|CANCELLED`. Beneficiaries may cancel only their own unmatched pending or approved request. Review actions conditionally update only pending requests and record the authenticated admin subject and review timestamp.

Matching uses an exclusive whole-donation reservation: a donation must be `AVAILABLE`, have the same item type, and have quantity greater than or equal to the request quantity. A donation can be reserved by only one request; excess quantity is not reallocated. The DynamoDB implementation uses one `TransactWriteItems` request to conditionally reserve the donation and update the approved request atomically. Candidate discovery is a paginated scan; the transaction conditions are authoritative when candidates become stale. Matching does not change donation status or mark the request fulfilled. An ADMIN can mark the request fulfilled only after its matched donation reaches `DISTRIBUTED` through the existing donation lifecycle.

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
- `BeneficiaryRequestCreateRequest` validates item type, quantity, delivery location, and urgency; it deliberately has no beneficiary ID field.
- `BeneficiaryRequestResponse` exposes request lifecycle, reviewer, reservation, and fulfillment metadata but no user credentials.
- `BeneficiaryRequestRejection` requires a nonblank reason; `DonationMatchRequest` accepts only a donation ID.
- `Donation` is a mutable model returned directly as the response. No distinct response DTO exists.
- There are no gateway/composition DTOs, OpenAPI/Swagger specification, protobuf schema, or GraphQL schema.
- Spring MVC's configured Jackson support serializes request and response objects.

## Communication Patterns

- Current communication is synchronous HTTP from a browser to Spring MVC, followed by direct controller-service-repository method calls.
- No asynchronous messaging, retry policy, circuit breaker, timeout configuration, service discovery, or API gateway was found.
- Spring Security OAuth2 Resource Server validates HMAC-signed JWT bearer tokens without server-side HTTP sessions. The `role` claim maps to a `ROLE_...` authority; admin, volunteer, and beneficiary paths require their corresponding roles.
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
