# WarmConnect Architecture

This document describes the current Phase 5 implementation and separates it from future platform capabilities. The diagrams reflect source code and build configuration; AWS account resources are not independently queried from this workspace.

## Application Architecture

<!-- mermaid-checked: no \n, no em-dash/en-dash, no {} in labels, subgraphs are id["label"], arrows are -->|"label"|, all subgraphs closed by end, ids unique -->
```mermaid
flowchart TD
    subgraph ClientLayer["Client Layer"]
        Browser["Web Browser"]
        ReactUI["React Vite Starter UI"]
    end
    subgraph ApplicationLayer["Application Layer"]
        SpringAPI["Spring Boot API"]
        SecurityFilter["JWT Resource Server"]
        DonationController["Donation Controller"]
        DonationService["Donation Service"]
        DonationRepository["Donation Repository Interface"]
        VolunteerController["Volunteer Controller"]
        AdminVolunteerController["Admin Volunteer Controller"]
        VolunteerService["Volunteer Management Service"]
        VolunteerRepository["Volunteer Repository Interface"]
        AuthController["Auth Controller"]
        AuthService["Auth Service"]
        UserRepository["User Repository Interface"]
        BeneficiaryRequestController["Beneficiary Request Controller"]
        AdminBeneficiaryRequestController["Admin Request Controller"]
        BeneficiaryRequestService["Beneficiary Request Service"]
        BeneficiaryRequestRepository["Request Repository Interface"]
    end
    subgraph DefaultStore["Default Profile Storage"]
        DynamoRepository["DynamoDB Donation Repository"]
        DynamoUserRepository["DynamoDB User Repository"]
        DynamoVolunteerRepository["DynamoDB Volunteer Repository"]
        DynamoBeneficiaryRequestRepository["DynamoDB Request Repository"]
        DynamoClient["AWS SDK DynamoDB Client"]
    end
    subgraph LocalStore["Local Profile Storage"]
        MemoryRepository["In Memory Repository"]
        DonationMap[("Concurrent Hash Map")]
        MemoryUserRepository["In Memory User Repository"]
        UserMap[("Concurrent Hash Map")]
        MemoryVolunteerRepository["In Memory Volunteer Repository"]
        VolunteerMap[("Concurrent Hash Map")]
        MemoryBeneficiaryRequestRepository["In Memory Request Repository"]
        BeneficiaryRequestMap[("Concurrent Hash Map")]
    end
    subgraph AwsStore["Configured AWS Table"]
        DonationsTable[("WarmConnectDonations")]
        UsersTable[("WarmConnectUsers")]
        VolunteerTable[("WarmConnectVolunteers")]
        BeneficiaryRequestsTable[("WarmConnectBeneficiaryRequests")]
    end

    Browser -->|"loads UI"| ReactUI
    ReactUI -->|"JSON over HTTP"| SpringAPI
    SpringAPI -->|"validates bearer JWT"| SecurityFilter
    SecurityFilter -->|"permits or authorizes"| AuthController
    SecurityFilter -->|"permits or authorizes"| DonationController
    SecurityFilter -->|"permits or authorizes"| VolunteerController
    SecurityFilter -->|"permits or authorizes"| AdminVolunteerController
    SecurityFilter -->|"permits or authorizes"| BeneficiaryRequestController
    SecurityFilter -->|"permits or authorizes"| AdminBeneficiaryRequestController
    SpringAPI -->|"routes requests"| DonationController
    DonationController -->|"delegates"| DonationService
    DonationController -->|"admin status lifecycle"| VolunteerService
    VolunteerController -->|"delegates"| VolunteerService
    AdminVolunteerController -->|"delegates"| VolunteerService
    BeneficiaryRequestController -->|"delegates"| BeneficiaryRequestService
    AdminBeneficiaryRequestController -->|"delegates"| BeneficiaryRequestService
    BeneficiaryRequestService -->|"uses interface"| BeneficiaryRequestRepository
    VolunteerService -->|"uses interface"| VolunteerRepository
    DonationService -->|"uses interface"| DonationRepository
    DonationRepository -->|"default profile"| DynamoRepository
    DonationRepository -->|"local profile"| MemoryRepository
    AuthController -->|"delegates"| AuthService
    AuthService -->|"uses interface"| UserRepository
    UserRepository -->|"default profile"| DynamoUserRepository
    UserRepository -->|"local profile"| MemoryUserRepository
    VolunteerRepository -->|"default profile"| DynamoVolunteerRepository
    VolunteerRepository -->|"local profile"| MemoryVolunteerRepository
    BeneficiaryRequestRepository -->|"default profile"| DynamoBeneficiaryRequestRepository
    BeneficiaryRequestRepository -->|"local profile"| MemoryBeneficiaryRequestRepository
    DynamoRepository -->|"AWS SDK calls"| DynamoClient
    DynamoUserRepository -->|"AWS SDK calls"| DynamoClient
    DynamoVolunteerRepository -->|"AWS SDK calls"| DynamoClient
    DynamoBeneficiaryRequestRepository -->|"AWS SDK calls"| DynamoClient
    DynamoClient -->|"region ap-south-1"| DonationsTable
    DynamoClient -->|"region ap-south-1"| UsersTable
    DynamoClient -->|"region ap-south-1"| VolunteerTable
    DynamoClient -->|"region ap-south-1"| BeneficiaryRequestsTable
    MemoryRepository -->|"reads and writes"| DonationMap
    MemoryUserRepository -->|"reads and writes"| UserMap
    MemoryVolunteerRepository -->|"reads and writes"| VolunteerMap
    MemoryBeneficiaryRequestRepository -->|"reads and writes"| BeneficiaryRequestMap
```

### Technology Stack Summary

| Layer | Technology | Version | Purpose |
|---|---|---:|---|
| Frontend | React | 19.3.1 locked | Starter browser UI |
| Frontend tooling | Vite | 8.4.4 locked; package range `^8.4.3` | Development server and production build |
| Frontend lint | Oxlint | 1.98.0 locked | JavaScript linting |
| Backend | Java | 21 | Backend language and runtime |
| Backend framework | Spring Boot | 4.2.1 | Application startup and web API |
| Backend web | Spring MVC | Spring Boot managed | REST controllers |
| Backend validation | Jakarta Bean Validation | Spring Boot managed | Request validation |
| Backend security | Spring Security OAuth2 Resource Server | Spring Boot managed | Stateless JWT authentication; ADMIN, VOLUNTEER, and BENEFICIARY route authorization |
| Password hashing | BCrypt | Spring Security managed | Password hashing at strength 12 |
| Token signing | HMAC-SHA256 | Spring Security Nimbus | Signed access tokens; key supplied through `JWT_SECRET` |
| AWS client libraries | AWS SDK for Java 2.x | 2.31.54 | DynamoDB client configured with `DefaultCredentialsProvider` |
| Database | DynamoDB | Owner-reported | Default persistence for donation records in `WarmConnectDonations` |

### Data Storage & External Services

The default Spring profile writes donations, users, volunteer profiles, and beneficiary requests to separate DynamoDB tables through the AWS SDK v2 client. `WarmConnectDonations` uses `donationId` as its string partition key. `WarmConnectUsers` requires `userId` as a string partition key and an `email-index` GSI. Volunteer management requires `WarmConnectVolunteers`, an availability GSI, and a donation volunteer GSI. Beneficiary requests require `WarmConnectBeneficiaryRequests` with `requestId` as its string partition key plus beneficiary and status GSIs. Neither tables nor indexes are created or modified by the application. The `local` profile selects in-memory repositories whose data is lost when the process restarts. Repository tests use mocked clients; AWS resources and IAM permissions were not independently queried or verified.

### Key Architectural Decisions

- The backend separates controller, service, repository interface, and repository implementation.
- `DynamoDBDonationRepository` is the default implementation; `InMemoryDonationRepository` is enabled only with the `local` profile.
- `DynamoDBUserRepository` is the default user store; `InMemoryUserRepository` is enabled only with the `local` profile. Email uniqueness is enforced by an atomic reservation item written with the user record.
- JWT bearer authentication is stateless. Registration and login are public, `/api/auth/me` requires authentication, and `/api/admin/**` requires the `ADMIN` role.
- Volunteer management uses a dedicated service/repository path. `/api/volunteers/**` requires the `VOLUNTEER` role, while volunteer provisioning and assignment require `ADMIN`. The authenticated JWT subject supplies the volunteer ID for self-service requests.
- DynamoDB assignment and capacity changes use `TransactWriteItems` conditional updates so the donation transition and profile counter change are atomic. The local repository serializes assignment operations within the process.
- Initial admin bootstrap is opt-in through environment configuration, BCrypt-hashes its configured password, and is idempotent for an existing enabled admin identity. It does not expose a public role-escalation API.
- Donation routes intentionally retain their Phase 2 access behavior until donor ownership is represented in the donation data model.
- Beneficiary request creation uses the JWT subject as beneficiary identity. Admin review is conditional on `PENDING`; donation matching reserves one entire available donation for only one request through a cross-table DynamoDB transaction. A request is marked fulfilled only after its matched donation is `DISTRIBUTED`.
- The frontend remains the unmodified React/Vite starter; no routing, API service, role UI, or authentication integration is present.

## Component Relationships

<!-- mermaid-checked: no \n, no em-dash/en-dash, no {} in labels, subgraphs are id["label"], arrows are -->|"label"|, all subgraphs closed by end, ids unique -->
```mermaid
flowchart LR
    subgraph cPresentation["Presentation"]
        cApp["App.jsx"]
        cController["DonationController"]
        cVolunteerController["VolunteerController"]
        cAdminVolunteerController["AdminVolunteerController"]
        cBeneficiaryController["BeneficiaryRequestController"]
        cAdminRequestController["AdminBeneficiaryRequestController"]
    end
    subgraph cBusiness["Business Logic"]
        cService["DonationService"]
        cVolunteerService["VolunteerManagementService"]
        cRequestService["BeneficiaryRequestService"]
    end
    subgraph cDataAccess["Data Access"]
        cRepository["DonationRepository"]
        cVolunteerRepository["VolunteerRepository"]
        cDynamoRepo["DynamoDBDonationRepository"]
        cMemory["InMemoryDonationRepository"]
        cMap[("Concurrent Hash Map")]
        cDynamoClient["DynamoDbClient"]
        cTable[("WarmConnectDonations")]
        cVolunteerDynamoRepo["DynamoDBVolunteerRepository"]
        cVolunteerMemory["InMemoryVolunteerRepository"]
        cVolunteerMap[("Concurrent Hash Map")]
        cVolunteerTable[("WarmConnectVolunteers")]
        cRequestRepository["BeneficiaryRequestRepository"]
        cDynamoRequestRepo["DynamoDBBeneficiaryRequestRepository"]
        cMemoryRequestRepo["InMemoryBeneficiaryRequestRepository"]
        cRequestMap[("Concurrent Hash Map")]
        cRequestTable[("WarmConnectBeneficiaryRequests")]
    end

    cApp -->|"HTTP request"| cController
    cController -->|"delegates"| cService
    cController -->|"status transitions"| cVolunteerService
    cVolunteerController -->|"delegates"| cVolunteerService
    cAdminVolunteerController -->|"delegates"| cVolunteerService
    cBeneficiaryController -->|"delegates"| cRequestService
    cAdminRequestController -->|"delegates"| cRequestService
    cRequestService -->|"uses interface"| cRequestRepository
    cRequestService -->|"reads candidates"| cRepository
    cVolunteerService -->|"calls"| cVolunteerRepository
    cService -->|"calls"| cRepository
    cRepository -->|"default profile"| cDynamoRepo
    cRepository -->|"local profile"| cMemory
    cMemory -->|"stores in"| cMap
    cDynamoRepo -->|"calls"| cDynamoClient
    cVolunteerRepository -->|"default profile"| cVolunteerDynamoRepo
    cVolunteerRepository -->|"local profile"| cVolunteerMemory
    cVolunteerDynamoRepo -->|"calls"| cDynamoClient
    cVolunteerMemory -->|"stores in"| cVolunteerMap
    cRequestRepository -->|"default profile"| cDynamoRequestRepo
    cRequestRepository -->|"local profile"| cMemoryRequestRepo
    cDynamoRequestRepo -->|"calls"| cDynamoClient
    cMemoryRequestRepo -->|"stores in"| cRequestMap
    cDynamoClient -->|"reads and writes"| cTable
    cDynamoClient -->|"reads and writes"| cVolunteerTable
    cDynamoClient -->|"reads and writes"| cRequestTable
```

### Component Inventory

| Component | Layer | Type | Responsibility |
|---|---|---|---|
| `App.jsx` | Frontend | React component | Renders the Vite starter page and local counter |
| `DonationController` | Presentation | Spring REST controller | Exposes donation create, list, get, update, and ADMIN-only status operations |
| `DonationRequest` | API contract | Java record | Validated body for donation creation and detail updates |
| `DonationStatusRequest` | API contract | Java record | Validated status transition request, including assignment volunteer ID |
| `DonationService` | Business logic | Spring service | Creates donations, normalizes detail updates, validates status transitions, and delegates persistence |
| `Donation` | Domain model | Mutable Java class | Donation data returned by the existing API |
| `DonationStatus` | Domain model | Enum | Defines the supported status values and transitions |
| `DonationRepository` | Data access | Interface | Defines save, read, list, and conditional update operations |
| `DynamoDBDonationRepository` | Data access | Spring repository | Persists donation attributes in the configured DynamoDB table |
| `InMemoryDonationRepository` | Data access | Spring repository | Stores donation objects in a process-local concurrent map under the `local` profile |
| `VolunteerController` | Presentation | Spring REST controller | Exposes volunteer self-service profile, assignment-list, and pickup operations |
| `AdminVolunteerController` | Presentation | Spring REST controller | Provisions volunteers, manages profiles, lists eligible volunteers, and assigns donations |
| `VolunteerManagementService` | Business logic | Spring service | Enforces volunteer identity, service area, availability, capacity, and allowed donation transitions |
| `VolunteerProfileRequest` / `VolunteerProvisionRequest` | API contract | Validated Java records | Profile management and ADMIN-protected VOLUNTEER provisioning request bodies |
| `VolunteerProfileResponse` / `VolunteerDonationResponse` | API contract | Java records | Responses omit credentials and donor name; donation response is scoped to the authenticated volunteer |
| `VolunteerAssignmentRequest` | API contract | Validated Java record | ADMIN assignment request body containing the target volunteer user ID |
| `VolunteerProfile` | Domain model | Mutable Java class | Volunteer availability, service areas, maximum capacity, and active assignment count |
| `VolunteerRepository` | Data access | Interface | Defines profile CRUD, eligibility lookup, atomic assignment/status changes, and assigned-donation queries |
| `DynamoDBVolunteerRepository` | Data access | Spring repository | Uses DynamoDB transactions to conditionally update donation assignment and volunteer capacity |
| `InMemoryVolunteerRepository` | Data access | Spring repository | Serializes local profile, assignment, and capacity operations under the `local` profile |
| `AuthController` | Presentation | Spring REST controller | Exposes registration, login, and authenticated current-user identity |
| `AuthService` | Business logic | Spring service | Normalizes email, enforces public role restrictions, hashes passwords, and authenticates users |
| `RegisterRequest` | API contract | Validated Java record | Registration fields, password policy, and public role selection |
| `LoginRequest` | API contract | Validated Java record | Email and password login request |
| `AuthResponse` | API contract | Java record | Bearer access token, expiry, user ID, email, and role |
| `UserIdentityResponse` | API contract | Java record | Non-secret identity returned by registration and `/api/auth/me` |
| `User` / `UserRole` | Domain model | Mutable Java class / enum | User credentials, profile, enabled state, creation time, and four supported roles |
| `UserRepository` | Data access | Interface | Save a unique user and retrieve by user ID or normalized email |
| `DynamoDBUserRepository` | Data access | Spring repository | Uses the user table, email GSI, and conditional transactional email reservation |
| `InMemoryUserRepository` | Data access | Spring repository | Stores users and normalized email lookup in process-local concurrent maps |
| `SecurityConfig` / `JwtConfiguration` | Security | Spring Security configuration | Validates HS256 bearer tokens and applies URL role rules |
| `BeneficiaryRequestController` | Presentation | Spring REST controller | Creates and reads only the authenticated beneficiary's requests and supports own-request cancellation |
| `AdminBeneficiaryRequestController` | Presentation | Spring REST controller | Lists, reviews, matches, and fulfills requests; ADMIN only |
| `BeneficiaryRequestService` | Business logic | Spring service | Enforces ownership, status transitions, compatible donation matching, and distribution-before-fulfillment |
| `BeneficiaryRequestCreateRequest` / `BeneficiaryRequestRejection` / `DonationMatchRequest` | API contract | Validated Java records | Request creation, rejection reason, and donation selection inputs |
| `BeneficiaryRequestResponse` | API contract | Java record | Exposes request status and review, matching, and fulfillment metadata |
| `BeneficiaryRequest` / `BeneficiaryRequestStatus` / `RequestUrgency` | Domain model | Mutable Java class / enums | Persisted request details, allowed status transitions, and request urgency |
| `BeneficiaryRequestRepository` | Data access | Interface | Defines conditional review, cancellation, donation matching, and fulfillment operations |
| `DynamoDBBeneficiaryRequestRepository` | Data access | Spring repository | Uses request table/index queries and atomic DynamoDB donation/request reservation transactions |
| `InMemoryBeneficiaryRequestRepository` | Data access | Spring repository | Serializes request lifecycle and coordinates with local atomic donation reservation |

## Current and Planned Scope

| Capability | Status |
|---|---|
| Donation create, list, get, detail update, and status update | Implemented; DynamoDB by default, in-memory only with `local` profile; status changes require ADMIN |
| Volunteer profile lifecycle and self-service assignment dashboard | Implemented; volunteer role required |
| Admin volunteer provisioning and donation assignment | Implemented; admin role required |
| Assignment capacity and state transitions | Implemented; atomic DynamoDB transactions and synchronized local repository |
| Donor, Volunteer, Beneficiary, and Admin user roles | Implemented; public registration is restricted to Donor and Beneficiary |
| Registration, login, JWT validation, and `/api/auth/me` | Implemented; requires `JWT_SECRET` at application startup |
| Admin path authorization | Implemented for `/api/admin/**`; bootstrap is opt-in and admin routes provision VOLUNTEER accounts |
| User DynamoDB persistence | Implemented in code; `WarmConnectUsers`, email GSI, and IAM access remain deployment prerequisites |
| Volunteer profile persistence | Implemented in code; volunteer table, availability GSI, donation volunteer GSI, and IAM access remain deployment prerequisites |
| First administrator provisioning | Implemented as an opt-in environment-configured bootstrap; no default password is supplied |
| Beneficiary request submission and own-request access | Implemented; beneficiary role required and identity comes from the JWT subject |
| Admin approval and rejection | Implemented; only pending requests can be reviewed and reviewer/timestamp are recorded |
| Donation matching | Implemented; one whole AVAILABLE donation can be reserved for one compatible approved request |
| Request fulfillment | Implemented; admin fulfillment is rejected unless the matched donation is DISTRIBUTED |
| Beneficiary request persistence | Implemented in code; table, GSIs, and IAM access remain deployment prerequisites |
| DynamoDB persistence | Implemented as the default repository; live AWS access is not exercised by automated tests |
