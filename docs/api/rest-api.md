# REST API Contracts

This document distinguishes the API observed in source from a minimal proposed contract for the beneficiary request and admin approval requirement. Proposed routes are design notes only and are not implemented.

## Service Catalog

| Service | Port | Category | Purpose |
|---|---|---|---|
| Frontend | Vite default when running locally; not configured in source | Browser client | React starter UI; no API integration |
| Backend | Not configured; Spring Boot default applies when run without overrides | API | Donation REST endpoints |

There is one backend application. No gateway, independently deployed business service, message broker, service discovery, or Docker/Kubernetes service definition was found.

## API Endpoints Inventory - Implemented

| Service | Method | Path | Request Type | Response Type |
|---|---|---|---|---|
| Backend `DonationController` | POST | `/api/donations` | JSON body `DonationRequest`; Jakarta validation applied | `201 Created`, JSON `Donation`; invalid input returns `400` using Spring's default error handling |
| Backend `DonationController` | GET | `/api/donations` | None | `200 OK`, JSON list of `Donation` objects |
| Backend `DonationController` | GET | `/api/donations/{id}` | `id` path parameter is the `donationId` | `200 OK`, JSON `Donation`; `404 Not Found` if absent |
| Backend `DonationController` | PUT | `/api/donations/{id}` | JSON body `DonationRequest`; updates donor name, item type, quantity, and pickup location | `200 OK`, JSON `Donation`; `400 Bad Request` on validation failure; `404 Not Found` if absent |
| Backend `DonationController` | PATCH | `/api/donations/{id}/status` | JSON body `DonationStatusRequest` | `200 OK`, JSON `Donation`; `400 Bad Request` for invalid status/body; `404 Not Found` if absent; `409 Conflict` for invalid or stale transitions |

The list is unpaginated at the HTTP contract and its order is not defined. In the default profile it scans DynamoDB until all pages are read; with the `local` profile it reads the in-memory repository. Detail updates preserve `donationId`, `createdAt`, `volunteerId`, and `status`. There is no API version prefix, dedicated response DTO, or project-defined error response contract. Automated tests use a mocked DynamoDB client and do not read or write the live table.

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

The backend must reject distribution of a request unless its state is approved. The decision states above are proposed; a distribution lifecycle and volunteer assignment contract remain to be specified. Existing donation routes currently have no donor ownership or role checks.

## Management & Observability Endpoints

No Spring Boot Actuator dependency, health endpoint, custom metrics, or management endpoint configuration was found.

| Service | Endpoint | Custom metrics |
|---|---|---|
| Backend | None discovered | None discovered |

## DTOs & Contracts

- `DonationRequest` is a Java record used as the POST body. It validates donor name, item type, quantity, and pickup location.
- `DonationStatusRequest` is a Java record with an enum-typed status and optional `volunteerId`; the volunteer is required only for assignment.
- `Donation` is a mutable model returned directly as the response. No distinct response DTO exists.
- There are no gateway/composition DTOs, OpenAPI/Swagger specification, protobuf schema, or GraphQL schema.
- Spring MVC's configured Jackson support serializes request and response objects.

## Communication Patterns

- Current communication is synchronous HTTP from a browser to Spring MVC, followed by direct controller-service-repository method calls.
- No asynchronous messaging, retry policy, circuit breaker, timeout configuration, service discovery, or API gateway was found.
- No Spring Security dependency or authentication/authorization checks were found. Both existing donation endpoints are publicly callable at the application layer; do not expose them with real donor or pickup-location data until access control is designed and applied.
- No TLS termination or CORS policy is configured in the inspected application files. Deployment-level TLS was not assessed.
- Validation failures use framework defaults; no application-specific error schema or exception handler was found.

## Service Technology Matrix

| Service | Web | Data access | Discovery | Gateway | Actuator | Cache | Metrics |
|---|---|---|---|---|---|---|---|
| Frontend | React/Vite | None | None | None | N/A | None | None |
| Backend | Spring MVC | Repository interface; DynamoDB by default, in-memory with `local` profile | None | None | None | None | None |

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
