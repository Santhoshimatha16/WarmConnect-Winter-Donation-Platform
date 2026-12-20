# REST API Contracts

This document records implemented donation, authentication, volunteer, pickup-scheduling, beneficiary-request, and in-app notification APIs. Request identity is taken from the validated JWT subject; review, matching, fulfillment, and pickup scheduling operations are ADMIN-only where specified.

## Service Catalog

| Service | Port | Category | Purpose |
|---|---|---|---|
| Frontend | Vite default `5173` when running locally | Browser client | React 19 platform UI with auth pages, Donor/Volunteer/Beneficiary/Admin dashboards, image upload/preview, notification center, and role-scoped statistics |
| Backend | Spring Boot default `8080` when run without overrides | API | Stateless JWT-protected REST API for donations, volunteers, pickup scheduling, beneficiary requests, images, notifications, and statistics |

There is one backend application. No gateway, independently deployed business service, message broker, service discovery, or Docker/Kubernetes service definition was found.

## API Endpoints Inventory - Implemented

| Service | Method | Path | Request Type | Response Type |
|---|---|---|---|---|
| Backend `DonationController` | POST | `/api/donations` | DONOR JWT; JSON body `DonationRequest` with `itemType`, `quantity`, `pickupLocation` | `201 Created`, JSON `Donation`; `donorId` comes from JWT subject and `donorName` from the stored user profile; `400` invalid input, `401` missing/invalid token, `403` wrong role |
| Backend `DonationController` | GET | `/api/donations/mine` | DONOR JWT | `200 OK`, only the caller's donations; `401` missing/invalid token, `403` wrong role |
| Backend `DonationController` | GET | `/api/donations` | ADMIN JWT | `200 OK`, JSON list of donations; `401` missing/invalid token, `403` wrong role |
| Backend `DonationController` | GET | `/api/donations/{id}` | DONOR or ADMIN JWT; `id` is the `donationId` | `200 OK`, JSON `Donation`; `404 Not Found` if absent or caller is not its owner; `401`/`403` for missing token/wrong role |
| Backend `DonationController` | PUT | `/api/donations/{id}` | Owner DONOR or ADMIN JWT; JSON `DonationRequest` updates `itemType`, `quantity`, and `pickupLocation` | `200 OK`, JSON `Donation`; `400` invalid input, `404` absent/not owned, `409` unless `AVAILABLE` and unmatched |
| Backend `DonationController` | POST | `/api/donations/{id}/cancel` | Owner DONOR JWT | `200 OK`, JSON `Donation` with `CANCELLED`; `404` absent/not owned, `409` unless `AVAILABLE` and unmatched |
| Backend `DonationController` | PATCH | `/api/donations/{id}/status` | ADMIN JWT; JSON body `DonationStatusRequest` | `200 OK`, JSON `Donation`; `400 Bad Request` for invalid status/body; `404 Not Found` if absent; `409 Conflict` for invalid or stale transitions |
| Backend `DonationController` | POST | `/api/donations/{id}/image` | Owner DONOR or ADMIN JWT; multipart field `image`; JPEG, PNG, or WebP, max 5 MB | `201 Created`, JSON `{ "imageAvailable": true }`; `400` missing/unreadable file, `413` too large, `415` unsupported/mismatched image, `404` absent/not owned, `409` image already attached |
| Backend `DonationController` | GET | `/api/donations/{id}/image` | Owner DONOR, ADMIN, or assigned VOLUNTEER JWT | `200 OK`, private image bytes with validated content type and `Cache-Control: no-store`; `404` absent/not authorized/no image; `403` wrong role |
| Backend `AuthController` | POST | `/api/auth/register` | JSON body `RegisterRequest`; public role restricted to `DONOR` or `BENEFICIARY` | `201 Created`, JSON user identity; `400 Bad Request` for invalid input or disallowed role; `409 Conflict` for duplicate email |
| Backend `AuthController` | POST | `/api/auth/login` | JSON body `LoginRequest` | `200 OK`, JSON `AuthResponse` with signed bearer token; `400 Bad Request` for invalid body; `401 Unauthorized` for invalid credentials |
| Backend `AuthController` | GET | `/api/auth/me` | Bearer JWT | `200 OK`, JSON `UserIdentityResponse`; `401 Unauthorized` for missing or invalid token |
| Backend `VolunteerController` | POST | `/api/volunteers/me/profile` | Bearer JWT; JSON body `VolunteerProfileRequest` | `201 Created`, JSON `VolunteerProfileResponse`; VOLUNTEER only |
| Backend `VolunteerController` | GET | `/api/volunteers/me/profile` | Bearer JWT | `200 OK`, JSON `VolunteerProfileResponse`; `404 Not Found` if no profile; VOLUNTEER only |
| Backend `VolunteerController` | PUT | `/api/volunteers/me/profile` | Bearer JWT; JSON body `VolunteerProfileRequest` | `200 OK`, JSON `VolunteerProfileResponse`; `404 Not Found` if no profile; `409 Conflict` if capacity is below active assignments; VOLUNTEER only |
| Backend `VolunteerController` | GET | `/api/volunteers/me/donations` | Bearer JWT | `200 OK`, JSON list of the caller's assigned or picked-up `VolunteerDonationResponse`; VOLUNTEER only |
| Backend `VolunteerController` | POST | `/api/volunteers/me/donations/{donationId}/pickup` | Bearer JWT; `donationId` path parameter | `200 OK`, `VolunteerDonationResponse`; `404 Not Found` for missing or another volunteer's donation; `409 Conflict` for invalid lifecycle; VOLUNTEER only |
| Backend `PickupScheduleController` | POST | `/api/admin/donations/{donationId}/pickup-schedule` | ADMIN JWT; JSON `PickupScheduleRequest` with future ISO-8601 offset `scheduledAt` aligned to a whole minute | `201 Created`, `PickupScheduleResponse`; `400` invalid time, `404` missing donation, `409` donation ineligible or volunteer slot conflict |
| Backend `PickupScheduleController` | GET | `/api/volunteers/me/pickup-schedule` | VOLUNTEER JWT | `200 OK`, caller's scheduled `PickupScheduleResponse` list; does not expose donor identity |
| Backend `PickupScheduleController` | PATCH | `/api/volunteers/me/pickup-schedule/{donationId}/status` | Assigned VOLUNTEER JWT; JSON `PickupScheduleStatusRequest` with `SCHEDULED` -> `IN_PROGRESS` or `IN_PROGRESS` -> `COMPLETED` target | `200 OK`, updated `PickupScheduleResponse`; completion also transitions donation to `PICKED_UP`; `404` foreign/missing donation, `409` invalid or stale transition |
| Backend `AdminVolunteerController` | POST | `/api/admin/volunteers` | Bearer JWT; JSON body `VolunteerProvisionRequest` | `201 Created`, JSON `VolunteerProfileResponse`; creates a VOLUNTEER account with a BCrypt password hash; ADMIN only |
| Backend `AdminVolunteerController` | GET | `/api/admin/volunteers` | Bearer JWT | `200 OK`, JSON list of `VolunteerProfileResponse`; ADMIN only |
| Backend `AdminVolunteerController` | GET | `/api/admin/volunteers/eligible?pickupLocation=...` | Bearer JWT; non-empty `pickupLocation` query parameter up to 500 characters | `200 OK`, JSON eligible volunteer profiles; `400` for invalid location; ADMIN only |
| Backend `AdminVolunteerController` | PUT | `/api/admin/volunteers/{volunteerId}/profile` | Bearer JWT; JSON body `VolunteerProfileRequest` | `200 OK`, JSON `VolunteerProfileResponse`; `404 Not Found` if profile is absent; `409 Conflict` if capacity is below active assignments; ADMIN only |
| Backend `AdminVolunteerController` | POST | `/api/admin/donations/{donationId}/assignment` | Bearer JWT; JSON body `VolunteerAssignmentRequest` | `200 OK`, JSON `VolunteerDonationResponse`; `404 Not Found` if donation/profile is absent; `409 Conflict` for unavailable, full, ineligible or conflicting assignment; ADMIN only |
| Backend `BeneficiaryRequestController` | POST | `/api/beneficiary/requests` | BENEFICIARY JWT; JSON body `BeneficiaryRequestCreateRequest` | `201 Created`, JSON `BeneficiaryRequestResponse`; `400 Bad Request` on invalid fields |
| Backend `BeneficiaryRequestController` | GET | `/api/beneficiary/requests` | BENEFICIARY JWT | `200 OK`, only the authenticated beneficiary's requests |
| Backend `BeneficiaryRequestController` | GET | `/api/beneficiary/requests/{requestId}` | BENEFICIARY JWT | `200 OK`; `404 Not Found` for missing or another beneficiary's request |
| Backend `BeneficiaryRequestController` | PATCH | `/api/beneficiary/requests/{requestId}/cancel` | BENEFICIARY JWT | `200 OK`; `404 Not Found` if not owned or absent; `409 Conflict` if the request is no longer cancellable |
| Backend `BeneficiaryRequestController` | POST | `/api/beneficiary/requests/{requestId}/image` | Owner BENEFICIARY JWT; multipart field `image`; JPEG, PNG, or WebP, max 5 MB | `201 Created`, JSON `{ "imageAvailable": true }`; `400` missing/unreadable file, `413` too large, `415` unsupported/mismatched image, `404` absent/not owned, `409` image already attached |
| Backend `BeneficiaryRequestController` | GET | `/api/beneficiary/requests/{requestId}/image` | Owning BENEFICIARY JWT | `200 OK`, private image bytes with validated content type and `Cache-Control: no-store`; `404` absent/not owned/no image |
| Backend `AdminBeneficiaryRequestController` | GET | `/api/admin/beneficiary-requests?status={status}` | ADMIN JWT; optional `BeneficiaryRequestStatus` query parameter | `200 OK`, all requests or requests with the requested status |
| Backend `AdminBeneficiaryRequestController` | POST | `/api/admin/beneficiary-requests/{requestId}/approve` | ADMIN JWT | `200 OK`; `404 Not Found` if absent; `409 Conflict` unless currently `PENDING` |
| Backend `AdminBeneficiaryRequestController` | POST | `/api/admin/beneficiary-requests/{requestId}/reject` | ADMIN JWT; JSON body `BeneficiaryRequestRejection` with required reason | `200 OK`; `400 Bad Request` for invalid reason; `404 Not Found` if absent; `409 Conflict` unless currently `PENDING` |
| Backend `AdminBeneficiaryRequestController` | GET | `/api/admin/beneficiary-requests/{requestId}/matches` | ADMIN JWT | `200 OK`, currently available compatible donation candidates; `409 Conflict` unless the request is approved and unmatched |
| Backend `AdminBeneficiaryRequestController` | GET | `/api/admin/beneficiary-requests/{requestId}/image` | ADMIN JWT | `200 OK`, private image bytes with validated content type and `Cache-Control: no-store`; `404` absent/no image |
| Backend `AdminBeneficiaryRequestController` | PUT | `/api/admin/beneficiary-requests/{requestId}/match` | ADMIN JWT; JSON body `DonationMatchRequest` with `donationId` | `200 OK`; `404 Not Found` if request/donation is absent; `409 Conflict` if either record changed or is incompatible |
| Backend `AdminBeneficiaryRequestController` | POST | `/api/admin/beneficiary-requests/{requestId}/fulfill` | ADMIN JWT | `200 OK`; `404 Not Found` if request is absent; `409 Conflict` until the matched donation is `DISTRIBUTED` |
| Backend `NotificationController` | GET | `/api/notifications` | Bearer JWT for DONOR, VOLUNTEER, BENEFICIARY, or ADMIN | `200 OK`, the caller's `NotificationResponse` list only |
| Backend `NotificationController` | GET | `/api/notifications/unread-count` | Bearer JWT for any supported role | `200 OK`, `UnreadCountResponse` with `unreadCount` for the caller |
| Backend `NotificationController` | PATCH | `/api/notifications/{notificationId}/read` | Bearer JWT; `notificationId` path parameter | `200 OK`, `NotificationResponse` marked read; `404 Not Found` if absent or not owned |
| Backend `NotificationController` | PUT | `/api/notifications/read-all` | Bearer JWT for any supported role | `200 OK`, `MarkAllNotificationsReadResponse` with the number marked read |
| Backend `StatisticsController` | GET | `/api/admin/statistics` | ADMIN JWT | `200 OK`, `AdminStatisticsResponse` with donation and request totals/status breakdowns, enabled volunteer total, pickup schedule counts/statuses, completed distributions, and donation item-type counts |
| Backend `StatisticsController` | GET | `/api/donors/me/statistics` | DONOR JWT | `200 OK`, `DonorStatisticsResponse` with the caller's donation total and status breakdown |
| Backend `StatisticsController` | GET | `/api/volunteers/me/statistics` | VOLUNTEER JWT | `200 OK`, `VolunteerStatisticsResponse` with donation history, active/assigned/picked-up counts, completed pickups, future scheduled pickups, and donation status breakdown |
| Backend `StatisticsController` | GET | `/api/beneficiary/me/statistics` | BENEFICIARY JWT | `200 OK`, `BeneficiaryStatisticsResponse` with the caller's request total and status breakdown |

The list endpoints are unpaginated at the HTTP contract and their order is not defined. In the default profile, list/query repository operations read DynamoDB pages; with the `local` profile they read in-memory repositories. Donation creation and owner listing require the `donorId-index` GSI described in the data model. Older donations without `donorId` are not shown to any donor and are never assigned during login or migration; ADMIN retains access. Detail updates preserve `donationId`, `donorId`, `donorName`, `createdAt`, `volunteerId`, and `status`. Volunteer responses omit donor names and user credential data. There is no API version prefix or project-wide error response contract. Authentication endpoints use concise auth-specific validation and duplicate-email errors. Automated tests use mocked DynamoDB clients or local repositories and do not read or write the live tables.

### Authentication and Authorization

`/api/auth/register` and `/api/auth/login` are public. `/api/auth/me` requires a valid JWT. Every `/api/admin/**` path requires `ROLE_ADMIN`; every `/api/volunteers/**` path requires `ROLE_VOLUNTEER`; every `/api/beneficiary/**` path requires `ROLE_BENEFICIARY`. All four roles may use `/api/notifications/**`, but notification queries and updates always use the validated JWT subject; an ADMIN can access only their own notifications. Beneficiary request ownership uses the validated JWT subject and is enforced by the service/repository; the client cannot select a beneficiary ID. Donation creation, donor listing, detail access, updates, cancellation, and image access are protected as described above; ownership checks use the validated JWT subject, never a request-supplied donor identity. Assigned volunteers may read donation images but cannot upload them. Admins may read and upload donation images and read beneficiary-request images. The donation status PATCH endpoint remains ADMIN-only so status changes cannot bypass assignment capacity accounting. The donation collection listing is ADMIN-only.

Statistics routes are role-restricted: `/api/admin/statistics` is ADMIN-only, and each `/api/{role}/me/statistics` route requires that role. Donor, volunteer, and beneficiary identifiers are taken only from the JWT subject; the API does not accept a user ID parameter. An ADMIN receives platform-wide aggregate data only from the admin route.

### In-App Notifications

Successful donation creation, volunteer assignment, pickup scheduling/progress/cancellation, beneficiary request submission/review, donation matching/distribution, and request fulfillment create in-app notifications for the involved users. New donation and request submissions are also announced to enabled ADMIN users. Notification writes are deduplicated by stable event and recipient identifiers. No email, SMS, or external notification provider is used.

### Donation Status Lifecycle

The only accepted statuses are `AVAILABLE`, `ASSIGNED`, `PICKED_UP`, `DISTRIBUTED`, and `CANCELLED`. The allowed transitions are:

| Current | Allowed next statuses |
|---|---|
| `AVAILABLE` | `ASSIGNED`, `CANCELLED` |
| `ASSIGNED` | `PICKED_UP`, `AVAILABLE`, `CANCELLED` |
| `PICKED_UP` | `DISTRIBUTED` |
| `DISTRIBUTED` | None |
| `CANCELLED` | None |

`AVAILABLE -> ASSIGNED` is available only through the ADMIN assignment endpoint or ADMIN status PATCH and requires an eligible volunteer. A volunteer must be enabled, available, below capacity, and serve a normalized service-area phrase present in the pickup-location text. The DynamoDB implementation conditionally updates the donation and increments volunteer capacity in one transaction. `ASSIGNED -> PICKED_UP` can only be performed by the assigned volunteer. `ASSIGNED -> AVAILABLE|CANCELLED` and `PICKED_UP -> DISTRIBUTED` remain ADMIN transitions and atomically release capacity. `ASSIGNED -> AVAILABLE` clears the stored volunteer ID; other allowed transitions preserve it. Self-transitions and all unlisted transitions return `409 Conflict`; malformed/unsupported status values and invalid request bodies return `400 Bad Request`.

### Volunteer Profile and Assignment Rules

Volunteer profiles are keyed by the authenticated volunteer user ID; clients cannot choose another identity on self-service routes. Volunteers may create and update only their own profile and service areas. ADMIN may list profiles and update a volunteer profile through the admin-only management routes. Each service area must contain letters or numbers, is limited to 100 characters, and is normalized with Unicode compatibility decomposition, diacritic removal, lower-case conversion, punctuation separation, and whitespace collapse. Eligible discovery normalizes the pickup-location text the same way and matches the whole normalized service-area phrase within that text, so `North Shore` matches `42 Main Road, NORTH-SHORE` but does not match `Northshore`. Pickup locations are limited to 500 characters. This is text matching only; no geocoding, distance calculation, or map provider is used. Creating a profile counts any existing assigned/picked-up donations before accepting its capacity. Marking a volunteer unavailable blocks new assignments and leaves current assignments untouched. An assignment that loses a race or violates current availability/capacity returns `409 Conflict`; location eligibility is rechecked in the assignment repository's conditional write.

Volunteer profile responses include profile and capacity fields only. Volunteer donation responses exclude donor name and `volunteerId`; the dashboard query filters by the validated JWT subject and returns only `ASSIGNED` or `PICKED_UP` donations for that user. A request for another volunteer's pickup operation returns `404` to avoid disclosing assignment ownership.

### Pickup Scheduling

Pickup schedules use the existing donation pickup location and assigned volunteer; the API does not accept a replacement location or volunteer ID. ADMIN may schedule only an `ASSIGNED` donation. Each schedule reserves a one-hour interval, keyed to the scheduled UTC instant and minute-aligned. The schedule lifecycle is `SCHEDULED -> IN_PROGRESS -> COMPLETED`; completing it also changes the donation from `ASSIGNED` to `PICKED_UP`. The existing volunteer pickup endpoint remains available for unscheduled donations and for completing a schedule after it reaches `IN_PROGRESS`; it cannot bypass a still-`SCHEDULED` pickup.

The DynamoDB repository atomically stores the schedule on the donation and reserves its 60 minute-slot tokens in the assigned volunteer's existing profile item. Any overlapping slot, stale donation state, or concurrent schedule change returns `409 Conflict`. Completion and ADMIN cancellation/unassignment release the reserved slots in the same transaction. The local repository enforces the same one-hour conflict and lifecycle rules under synchronization. No new table, GSI, API role, or live AWS change is required.

## Beneficiary Request Lifecycle and Matching

Request statuses are `PENDING`, `APPROVED`, `REJECTED`, `FULFILLED`, and `CANCELLED`. Allowed transitions are `PENDING -> APPROVED|REJECTED|CANCELLED` and `APPROVED -> FULFILLED|CANCELLED`. Beneficiaries may cancel only their own unmatched pending or approved request. Review actions conditionally update only pending requests and record the authenticated admin subject and review timestamp.

Matching uses an exclusive whole-donation reservation: a donation must be `AVAILABLE`, have the same item type, and have quantity greater than or equal to the request quantity. A donation can be reserved by only one request; excess quantity is not reallocated. The DynamoDB implementation uses one `TransactWriteItems` request to conditionally reserve the donation and update the approved request atomically. Candidate discovery is a paginated scan; the transaction conditions are authoritative when candidates become stale. Matching does not change donation status or mark the request fulfilled. An ADMIN can mark the request fulfilled only after its matched donation reaches `DISTRIBUTED` through the existing donation lifecycle.

## Management & Observability Endpoints

No Spring Boot Actuator dependency, health endpoint, custom metrics, or management endpoint configuration was found.

| Service | Endpoint | Custom metrics |
|---|---|---|
| Backend | None discovered | None discovered |

## DTOs & Contracts

- `DonationRequest` is a Java record used as the POST/PUT body. It validates item type, quantity, and pickup location; it has no donor identity or donor name fields.
- `DonationStatusRequest` is a Java record with an enum-typed status and optional `volunteerId`; the volunteer is required only for assignment.
- `RegisterRequest` accepts account details and a `DONOR` or `BENEFICIARY` role; the password must meet the configured strength rules.
- `LoginRequest` contains email and password. `AuthResponse` contains a bearer token, expiry in seconds, and non-secret identity fields.
- `UserIdentityResponse` exposes only user ID, email, and role; password hashes are not returned.
- `BeneficiaryRequestCreateRequest` validates item type, quantity, delivery location, and urgency; it deliberately has no beneficiary ID field.
- `BeneficiaryRequestResponse` exposes request lifecycle, reviewer, reservation, and fulfillment metadata plus an `imageAvailable` boolean, but no image object key or user credentials.
- `NotificationResponse` exposes notification ID, type, title, message, optional reference, timestamps, and read state; it never exposes the recipient ID.
- `UnreadCountResponse` contains `unreadCount`; `MarkAllNotificationsReadResponse` contains `markedRead`.
- `BeneficiaryRequestRejection` requires a nonblank reason; `DonationMatchRequest` accepts only a donation ID.
- `Donation` is a mutable model returned directly as the response. No distinct response DTO exists.
- There are no gateway/composition DTOs, OpenAPI/Swagger specification, protobuf schema, or GraphQL schema.
- Spring MVC's configured Jackson support serializes request and response objects.

Image uploads use multipart form field `image`; original filenames are ignored. The backend checks the declared media type, size, and file signature, stores a UUID-based object key in DynamoDB, and only returns `imageAvailable` in record JSON. Image bytes are retrieved through authenticated endpoints; the S3 bucket is not made public.

## Communication Patterns

- Current communication is synchronous HTTP from a browser to Spring MVC, followed by direct controller-service-repository method calls.
- Notification creation is performed synchronously after a successful lifecycle operation; notification lookup and read-state changes are scoped to the JWT subject and persisted through DynamoDB by default.
- No asynchronous messaging, retry policy, circuit breaker, timeout configuration, service discovery, or API gateway was found.
- Spring Security OAuth2 Resource Server validates HMAC-signed JWT bearer tokens without server-side HTTP sessions. The `role` claim maps to a `ROLE_...` authority; admin, volunteer, and beneficiary paths require their corresponding roles.
- Donation creation, donor-owned listing, detail access, updates, and cancellation are protected by role and owner checks. Collection listing and status transitions require ADMIN. Donor identity is derived from the validated JWT subject and cannot be selected in the request body. Unmapped routes fail closed (`SecurityConfig` permits `/error` for error forwarding and denies all unmatched routes).
- Oversized multipart uploads rejected before controller invocation are handled by `GlobalExceptionHandler` and return `413 Payload Too Large` JSON (`{"error": "Images must be no larger than 5 MB."}`).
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
