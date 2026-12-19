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

The list is unpaginated at the HTTP contract and its order is not defined. In the default profile it scans DynamoDB until all pages are read; with the `local` profile it reads the in-memory repository. There is no API version prefix, dedicated response DTO, or project-defined error response contract. Automated tests use a mocked DynamoDB client and do not read or write the live table.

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
    participant Repository as "Donation Repository"
    participant Memory as "In Memory Map"

    Client->>API: POST /api/donations with DonationRequest
    API->>Controller: Validate and route request
    Controller->>Service: registerDonation
    Service->>Repository: save Donation
    Repository->>Memory: Store by donationId
    Memory-->>Repository: Stored Donation
    Repository-->>Service: Donation
    Service-->>Controller: Donation
    Controller-->>API: 201 Created with Donation
    API-->>Client: JSON Donation response
```
