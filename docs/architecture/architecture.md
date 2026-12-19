# WarmConnect Architecture

This document describes the current Phase 4 implementation and separates it from future platform capabilities. The diagrams reflect source code and build configuration; AWS account resources are not independently queried from this workspace.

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
    end
    subgraph DefaultStore["Default Profile Storage"]
        DynamoRepository["DynamoDB Donation Repository"]
        DynamoUserRepository["DynamoDB User Repository"]
        DynamoVolunteerRepository["DynamoDB Volunteer Repository"]
        DynamoClient["AWS SDK DynamoDB Client"]
    end
    subgraph LocalStore["Local Profile Storage"]
        MemoryRepository["In Memory Repository"]
        DonationMap[("Concurrent Hash Map")]
        MemoryUserRepository["In Memory User Repository"]
        UserMap[("Concurrent Hash Map")]
        MemoryVolunteerRepository["In Memory Volunteer Repository"]
        VolunteerMap[("Concurrent Hash Map")]
    end
    subgraph AwsStore["Configured AWS Table"]
        DonationsTable[("WarmConnectDonations")]
        UsersTable[("WarmConnectUsers")]
        VolunteerTable[("WarmConnectVolunteers")]
    end

    Browser -->|"loads UI"| ReactUI
    ReactUI -->|"JSON over HTTP"| SpringAPI
    SpringAPI -->|"validates bearer JWT"| SecurityFilter
    SecurityFilter -->|"permits or authorizes"| AuthController
    SecurityFilter -->|"permits or authorizes"| DonationController
    SecurityFilter -->|"permits or authorizes"| VolunteerController
    SecurityFilter -->|"permits or authorizes"| AdminVolunteerController
    SpringAPI -->|"routes requests"| DonationController
    DonationController -->|"delegates"| DonationService
    DonationController -->|"admin status lifecycle"| VolunteerService
    VolunteerController -->|"delegates"| VolunteerService
    AdminVolunteerController -->|"delegates"| VolunteerService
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
    DynamoRepository -->|"AWS SDK calls"| DynamoClient
    DynamoUserRepository -->|"AWS SDK calls"| DynamoClient
    DynamoVolunteerRepository -->|"AWS SDK calls"| DynamoClient
    DynamoClient -->|"region ap-south-1"| DonationsTable
    DynamoClient -->|"region ap-south-1"| UsersTable
    DynamoClient -->|"region ap-south-1"| VolunteerTable
    MemoryRepository -->|"reads and writes"| DonationMap
    MemoryUserRepository -->|"reads and writes"| UserMap
    MemoryVolunteerRepository -->|"reads and writes"| VolunteerMap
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
| Backend security | Spring Security OAuth2 Resource Server | Spring Boot managed | Stateless JWT authentication; `ADMIN`-only admin paths |
| Password hashing | BCrypt | Spring Security managed | Password hashing at strength 12 |
| Token signing | HMAC-SHA256 | Spring Security Nimbus | Signed access tokens; key supplied through `JWT_SECRET` |
| AWS client libraries | AWS SDK for Java 2.x | 2.31.54 | DynamoDB client configured with `DefaultCredentialsProvider` |
| Database | DynamoDB | Owner-reported | Default persistence for donation records in `WarmConnectDonations` |

### Data Storage & External Services

The default Spring profile writes donations, users, and volunteer profiles to separate DynamoDB tables through the AWS SDK v2 client. `WarmConnectDonations` uses `donationId` as its string partition key. `WarmConnectUsers` requires `userId` as a string partition key and an `email-index` GSI. Volunteer management additionally requires `WarmConnectVolunteers` (`volunteerId` string partition key), an `availability-index` GSI, and a `volunteerId-index` GSI on the donations table. Neither tables nor indexes are created or modified by the application. The `local` profile selects in-memory `ConcurrentHashMap` repositories whose data is lost when the process restarts. Repository tests use mocked clients; AWS resources and IAM permissions were not independently queried or verified.

### Key Architectural Decisions

- The backend separates controller, service, repository interface, and repository implementation.
- `DynamoDBDonationRepository` is the default implementation; `InMemoryDonationRepository` is enabled only with the `local` profile.
- `DynamoDBUserRepository` is the default user store; `InMemoryUserRepository` is enabled only with the `local` profile. Email uniqueness is enforced by an atomic reservation item written with the user record.
- JWT bearer authentication is stateless. Registration and login are public, `/api/auth/me` requires authentication, and `/api/admin/**` requires the `ADMIN` role.
- Volunteer management uses a dedicated service/repository path. `/api/volunteers/**` requires the `VOLUNTEER` role, while volunteer provisioning and assignment require `ADMIN`. The authenticated JWT subject supplies the volunteer ID for self-service requests.
- DynamoDB assignment and capacity changes use `TransactWriteItems` conditional updates so the donation transition and profile counter change are atomic. The local repository serializes assignment operations within the process.
- Initial admin bootstrap is opt-in through environment configuration, BCrypt-hashes its configured password, and is idempotent for an existing enabled admin identity. It does not expose a public role-escalation API.
- Donation routes intentionally retain their Phase 2 access behavior until donor ownership is represented in the donation data model.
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
    end
    subgraph cBusiness["Business Logic"]
        cService["DonationService"]
        cVolunteerService["VolunteerManagementService"]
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
    end

    cApp -->|"HTTP request"| cController
    cController -->|"delegates"| cService
    cController -->|"status transitions"| cVolunteerService
    cVolunteerController -->|"delegates"| cVolunteerService
    cAdminVolunteerController -->|"delegates"| cVolunteerService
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
    cDynamoClient -->|"reads and writes"| cTable
    cDynamoClient -->|"reads and writes"| cVolunteerTable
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
| Beneficiary request submission | Planned; no request model or endpoint exists |
| Admin approval before distribution | Planned; no approval or distribution workflow exists |
| DynamoDB persistence | Implemented as the default repository; live AWS access is not exercised by automated tests |
