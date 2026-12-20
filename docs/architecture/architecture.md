# WarmConnect Architecture

This document describes implemented WarmConnect capabilities through Phase 8 (including all four React dashboards, pickup scheduling, location discovery, private S3 image uploads, in-app notifications, role-aware statistics, and final security hardening). The diagrams reflect source code and build configuration; AWS account resources are not independently queried from this workspace.

## Application Architecture

<!-- mermaid-checked: no \n, no em-dash/en-dash, no {} in labels, subgraphs are id["label"], arrows are -->|"label"|, all subgraphs closed by end, ids unique -->
```mermaid
flowchart TD
    subgraph ClientLayer["Client Layer"]
        Browser["Web Browser"]
        ReactUI["React Vite Platform UI"]
    end
    subgraph ApplicationLayer["Application Layer"]
        SpringAPI["Spring Boot API"]
        SecurityFilter["JWT Resource Server"]
        DonationController["Donation Controller"]
        DonationImageService["Donation Image Service"]
        BeneficiaryRequestImageService["Beneficiary Request Image Service"]
        ImageValidator["Image Validator"]
        ImageStorageInterface["Image Storage Interface"]
        DonationService["Donation Service"]
        DonationRepository["Donation Repository Interface"]
        VolunteerController["Volunteer Controller"]
        AdminVolunteerController["Admin Volunteer Controller"]
        PickupScheduleController["Pickup Schedule Controller"]
        PickupScheduleService["Pickup Schedule Service"]
        VolunteerService["Volunteer Management Service"]
        VolunteerRepository["Volunteer Repository Interface"]
        AuthController["Auth Controller"]
        AuthService["Auth Service"]
        UserRepository["User Repository Interface"]
        BeneficiaryRequestController["Beneficiary Request Controller"]
        AdminBeneficiaryRequestController["Admin Request Controller"]
        BeneficiaryRequestService["Beneficiary Request Service"]
        BeneficiaryRequestRepository["Request Repository Interface"]
        NotificationController["Notification Controller"]
        NotificationService["Notification Service"]
        NotificationRepository["Notification Repository Interface"]
        StatisticsController["Statistics Controller"]
        StatisticsService["Statistics Service"]
    end
    subgraph DefaultStore["Default Profile Storage"]
        DynamoRepository["DynamoDB Donation Repository"]
        DynamoUserRepository["DynamoDB User Repository"]
        DynamoVolunteerRepository["DynamoDB Volunteer Repository"]
        DynamoBeneficiaryRequestRepository["DynamoDB Request Repository"]
        DynamoNotificationRepository["DynamoDB Notification Repository"]
        DynamoClient["AWS SDK DynamoDB Client"]
        S3ImageStorage["S3 Image Storage"]
        S3Client["AWS SDK S3 Client"]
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
        MemoryNotificationRepository["In Memory Notification Repository"]
        NotificationMap[("Concurrent Hash Map")]
        MemoryImageStorage["In Memory Image Storage"]
    end
    subgraph AwsStore["Configured AWS Table"]
        DonationsTable[("WarmConnectDonations")]
        UsersTable[("WarmConnectUsers")]
        VolunteerTable[("WarmConnectVolunteers")]
        BeneficiaryRequestsTable[("WarmConnectBeneficiaryRequests")]
        NotificationsTable[("WarmConnectNotifications")]
        PrivateImageBucket[("Private S3 Bucket")]
    end

    Browser -->|"loads UI"| ReactUI
    ReactUI -->|"JSON and multipart over HTTP"| SpringAPI
    SpringAPI -->|"validates bearer JWT"| SecurityFilter
    SecurityFilter -->|"permits or authorizes"| AuthController
    SecurityFilter -->|"permits or authorizes"| DonationController
    SecurityFilter -->|"permits or authorizes"| VolunteerController
    SecurityFilter -->|"permits or authorizes"| AdminVolunteerController
    SecurityFilter -->|"permits or authorizes"| PickupScheduleController
    SecurityFilter -->|"permits or authorizes"| BeneficiaryRequestController
    SecurityFilter -->|"permits or authorizes"| AdminBeneficiaryRequestController
    SecurityFilter -->|"authorizes all authenticated roles"| NotificationController
    SecurityFilter -->|"authorizes role-scoped statistics"| StatisticsController
    SpringAPI -->|"routes requests"| DonationController
    DonationController -->|"delegates"| DonationService
    DonationController -->|"image upload and access"| DonationImageService
    BeneficiaryRequestController -->|"image upload and access"| BeneficiaryRequestImageService
    AdminBeneficiaryRequestController -->|"admin image access"| BeneficiaryRequestImageService
    DonationImageService -->|"validates upload"| ImageValidator
    BeneficiaryRequestImageService -->|"validates upload"| ImageValidator
    DonationImageService -->|"stores and reads images"| ImageStorageInterface
    BeneficiaryRequestImageService -->|"stores and reads images"| ImageStorageInterface
    ImageStorageInterface -->|"default profile"| S3ImageStorage
    ImageStorageInterface -->|"local profile"| MemoryImageStorage
    S3ImageStorage -->|"uses configured region and credentials"| S3Client
    S3Client -->|"private objects"| PrivateImageBucket
    DonationController -->|"admin status lifecycle"| VolunteerService
    VolunteerController -->|"delegates"| VolunteerService
    AdminVolunteerController -->|"delegates"| VolunteerService
    PickupScheduleController -->|"delegates"| PickupScheduleService
    PickupScheduleService -->|"validates volunteer identity"| VolunteerService
    PickupScheduleService -->|"reserves schedule"| VolunteerRepository
    PickupScheduleService -->|"reads donation"| DonationRepository
    BeneficiaryRequestController -->|"delegates"| BeneficiaryRequestService
    AdminBeneficiaryRequestController -->|"delegates"| BeneficiaryRequestService
    BeneficiaryRequestService -->|"uses interface"| BeneficiaryRequestRepository
    NotificationController -->|"lists and updates own notifications"| NotificationService
    StatisticsController -->|"routes role-scoped requests"| StatisticsService
    StatisticsService -->|"reads donation data"| DonationRepository
    StatisticsService -->|"reads request data"| BeneficiaryRequestRepository
    StatisticsService -->|"reads volunteer donation history"| VolunteerRepository
    StatisticsService -->|"counts enabled volunteers"| UserRepository
    DonationController -->|"creates lifecycle events"| NotificationService
    AdminVolunteerController -->|"creates assignment events"| NotificationService
    PickupScheduleController -->|"creates pickup events"| NotificationService
    BeneficiaryRequestController -->|"creates submission event"| NotificationService
    AdminBeneficiaryRequestController -->|"creates review and fulfillment events"| NotificationService
    NotificationService -->|"uses interface"| NotificationRepository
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
    NotificationRepository -->|"default profile"| DynamoNotificationRepository
    NotificationRepository -->|"local profile"| MemoryNotificationRepository
    DynamoRepository -->|"AWS SDK calls"| DynamoClient
    DynamoUserRepository -->|"AWS SDK calls"| DynamoClient
    DynamoVolunteerRepository -->|"AWS SDK calls"| DynamoClient
    DynamoBeneficiaryRequestRepository -->|"AWS SDK calls"| DynamoClient
    DynamoNotificationRepository -->|"AWS SDK calls"| DynamoClient
    DynamoClient -->|"region ap-south-1"| DonationsTable
    DynamoClient -->|"region ap-south-1"| UsersTable
    DynamoClient -->|"region ap-south-1"| VolunteerTable
    DynamoClient -->|"region ap-south-1"| BeneficiaryRequestsTable
    DynamoClient -->|"region ap-south-1"| NotificationsTable
    MemoryRepository -->|"reads and writes"| DonationMap
    MemoryUserRepository -->|"reads and writes"| UserMap
    MemoryVolunteerRepository -->|"reads and writes"| VolunteerMap
    MemoryBeneficiaryRequestRepository -->|"reads and writes"| BeneficiaryRequestMap
    MemoryNotificationRepository -->|"reads and writes"| NotificationMap
```

### Technology Stack Summary

| Layer | Technology | Version | Purpose |
|---|---|---:|---|
| Frontend | React | 19.3.1 locked | Role-aware browser UI with Donor, Volunteer, Beneficiary, and Admin dashboards |
| Frontend tooling | Vite | 8.4.4 locked; package range `^8.4.3` | Development server and production build |
| Frontend routing | React Router DOM | 7.18.8 locked | Client-side routing and role guards |
| Frontend lint | Oxlint | 1.98.0 locked | JavaScript linting |
| Backend | Java | 21 | Backend language and runtime |
| Backend framework | Spring Boot | 4.2.1 | Application startup and web API |
| Backend web | Spring MVC | Spring Boot managed | REST controllers |
| Backend validation | Jakarta Bean Validation | Spring Boot managed | Request validation |
| Backend security | Spring Security OAuth2 Resource Server | Spring Boot managed | Stateless JWT authentication; fail-closed route authorization for ADMIN, VOLUNTEER, BENEFICIARY, and DONOR |
| Password hashing | BCrypt | Spring Security managed | Password hashing at strength 12 |
| Token signing | HMAC-SHA256 | Spring Security Nimbus | Signed access tokens; key supplied through `JWT_SECRET` |
| AWS client libraries | AWS SDK for Java 2.x | 2.31.54 | DynamoDB and S3 clients configured with `DefaultCredentialsProvider` |
| Database | DynamoDB | Configured tables | Default persistence across five DynamoDB tables (`WarmConnectDonations`, `WarmConnectUsers`, `WarmConnectVolunteers`, `WarmConnectBeneficiaryRequests`, `WarmConnectNotifications`) |
| Image storage | Amazon S3 | Private bucket | Private object storage with SSE-S3 (`AES256`) encryption for optional donation and request images |

### Data Storage & External Services

The default Spring profile writes donations, users, volunteer profiles, beneficiary requests, and notifications to separate DynamoDB tables through the AWS SDK v2 client. `WarmConnectDonations` uses `donationId` as its string partition key. `WarmConnectUsers` requires `userId` as a string partition key and an `email-index` GSI. Volunteer management requires `WarmConnectVolunteers`, an availability GSI, and a donation volunteer GSI. Beneficiary requests require `WarmConnectBeneficiaryRequests` with `requestId` as its string partition key plus beneficiary and status GSIs. Notifications require `WarmConnectNotifications` with `recipientId` as the partition key and `notificationId` as the sort key. Neither tables nor indexes are created or modified by the application. The `local` profile selects in-memory repositories whose data is lost when the process restarts. Repository tests use mocked clients; AWS resources and IAM permissions were not independently queried or verified.

### Key Architectural Decisions

- The backend separates controller, service, repository interface, and repository implementation.
- `DynamoDBDonationRepository` is the default implementation; `InMemoryDonationRepository` is enabled only with the `local` profile.
- `DynamoDBUserRepository` is the default user store; `InMemoryUserRepository` is enabled only with the `local` profile. Email uniqueness is enforced by an atomic reservation item written with the user record.
- JWT bearer authentication is stateless. Registration and login are public, `/api/auth/me` requires authentication, `/api/admin/**` requires `ADMIN`, `/error` is permitted for error forwarding, and all unmapped routes fail closed (`denyAll`).
- Volunteer management uses a dedicated service/repository path. `/api/volunteers/**` requires the `VOLUNTEER` role, while volunteer provisioning and assignment require `ADMIN`. The authenticated JWT subject supplies the volunteer ID for self-service requests.
- DynamoDB assignment and capacity changes use `TransactWriteItems` conditional updates so the donation transition and profile counter change are atomic. The local repository serializes assignment operations within the process.
- Initial admin bootstrap is opt-in through environment configuration, BCrypt-hashes its configured password, and is idempotent for an existing enabled admin identity. It does not expose a public role-escalation API.
- Donor routes use the authenticated JWT subject for ownership; ADMIN-only collection/status operations remain separate from donor-owned access.
- Pickup scheduling stores schedule time and lifecycle state on the donation and reserves one-hour minute slots on the existing volunteer profile item. DynamoDB transactions conditionally reserve/release slots with donation updates; the local repository serializes equivalent checks.
- Beneficiary request creation uses the JWT subject as beneficiary identity. Admin review is conditional on `PENDING`; donation matching reserves one entire available donation for only one request through a cross-table DynamoDB transaction. A request is marked fulfilled only after its matched donation is `DISTRIBUTED`.
- Notification endpoints are available to all four roles but always derive the recipient from the JWT subject; the ADMIN role does not receive cross-user notification access. Lifecycle notifications are synchronously created after successful operations, with deterministic recipient/event IDs and conditional writes for deduplication.
- Statistics are computed on demand from existing repositories, without a new table or cache. Donor, volunteer, and beneficiary reads are scoped by JWT subject; platform-wide statistics are ADMIN-only. Admin totals scan paginated donation and request data and count enabled volunteer IDs; volunteer history uses the existing donations `volunteerId-index`. Large-table scan cost and latency should be reviewed as data grows.
- Admin notifications for donation and request submissions require a paginated users-table scan to find enabled admin IDs. This adds a least-privilege `dynamodb:Scan` deployment permission on the users table; no IAM policy is modified by this change.
- The frontend uses the existing React/Vite application with authentication, role-specific dashboards, and an authenticated notification center.

## Component Relationships

<!-- mermaid-checked: no \n, no em-dash/en-dash, no {} in labels, subgraphs are id["label"], arrows are -->|"label"|, all subgraphs closed by end, ids unique -->
```mermaid
flowchart LR
    subgraph cPresentation["Presentation"]
        cApp["App.jsx"]
        cController["DonationController"]
        cVolunteerController["VolunteerController"]
        cAdminVolunteerController["AdminVolunteerController"]
        cPickupController["PickupScheduleController"]
        cBeneficiaryController["BeneficiaryRequestController"]
        cAdminRequestController["AdminBeneficiaryRequestController"]
    end
    subgraph cBusiness["Business Logic"]
        cService["DonationService"]
        cVolunteerService["VolunteerManagementService"]
        cPickupService["PickupScheduleService"]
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
    cPickupController -->|"delegates"| cPickupService
    cPickupService -->|"uses"| cVolunteerService
    cPickupService -->|"uses"| cVolunteerRepository
    cPickupService -->|"reads"| cRepository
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
| `App.jsx` | Frontend | React component | Hosts the existing authenticated, role-aware platform routes |
| `NotificationCenter.jsx` | Frontend | React component | Displays the signed-in user's notification list, unread badge, refresh, and read actions |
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
| `PickupScheduleController` | Presentation | Spring REST controller | Exposes ADMIN schedule creation and authenticated volunteer schedule/progress operations |
| `PickupScheduleService` | Business logic | Spring service | Validates assigned donations, future schedule times, volunteer ownership, and pickup-state transitions |
| `PickupScheduleRequest` / `PickupScheduleStatusRequest` | API contract | Validated Java records | Schedule time and volunteer progress request bodies |
| `PickupScheduleResponse` | API contract | Java record | Returns schedule, donation, pickup location, and assigned volunteer fields without donor identity |
| `PickupScheduleStatus` | Domain model | Enum | Represents scheduled, in-progress, completed, and cancelled schedule states |
| `VolunteerManagementService` | Business logic | Spring service | Enforces volunteer identity, normalized service-area matching, availability, capacity, and allowed donation transitions |
| `LocationTextMatcher` | Business logic utility | Java utility | Normalizes location text and matches complete service-area phrases within pickup addresses |
| `VolunteerProfileRequest` / `VolunteerProvisionRequest` | API contract | Validated Java records | Profile management and ADMIN-protected VOLUNTEER provisioning request bodies |
| `VolunteerProfileResponse` / `VolunteerDonationResponse` | API contract | Java records | Responses omit credentials and donor name; donation response is scoped to the authenticated volunteer |
| `VolunteerAssignmentRequest` | API contract | Validated Java record | ADMIN assignment request body containing the target volunteer user ID |
| `VolunteerProfile` | Domain model | Mutable Java class | Volunteer availability, service areas, maximum capacity, and active assignment count |
| `VolunteerRepository` | Data access | Interface | Defines profile CRUD, eligibility lookup, atomic assignment/status/schedule changes, and assigned-donation queries |
| `DynamoDBVolunteerRepository` | Data access | Spring repository | Uses DynamoDB transactions to conditionally update donation assignment, capacity, and reserved pickup time slots |
| `InMemoryVolunteerRepository` | Data access | Spring repository | Serializes local profile, assignment, capacity, and one-hour schedule-conflict operations under `local` |
| `AuthController` | Presentation | Spring REST controller | Exposes registration, login, and authenticated current-user identity |
| `AuthService` | Business logic | Spring service | Normalizes email, enforces public role restrictions, hashes passwords, and authenticates users |
| `RegisterRequest` | API contract | Validated Java record | Registration fields, password policy, and public role selection |
| `LoginRequest` | API contract | Validated Java record | Email and password login request |
| `AuthResponse` | API contract | Java record | Bearer access token, expiry, user ID, email, and role |
| `UserIdentityResponse` | API contract | Java record | Non-secret identity returned by registration and `/api/auth/me` |
| `User` / `UserRole` | Domain model | Mutable Java class / enum | User credentials, profile, enabled state, creation time, and four supported roles |
| `UserRepository` | Data access | Interface | Save a unique user, retrieve by ID/email, and find enabled users by role |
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
| `NotificationController` | Presentation | Spring REST controller | Exposes JWT-scoped listing, unread count, mark-one-read, and mark-all-read endpoints |
| `NotificationService` | Business logic | Spring service | Creates deduplicated lifecycle notifications and enforces recipient-scoped read operations |
| `Notification` / `NotificationType` | Domain model | Mutable Java class / enum | Stores notification content, entity reference, timestamps, and lifecycle event types |
| `NotificationResponse` | API contract | Java record | Exposes notification details and read state without recipient identity |
| `NotificationRepository` | Data access | Interface | Defines conditional creation, recipient queries, read updates, and unread count |
| `DynamoDBNotificationRepository` | Data access | Spring repository | Queries one recipient partition and conditionally updates notification read state |
| `InMemoryNotificationRepository` | Data access | Spring repository | Provides concurrent-map notification storage under `local` (matches DynamoDB conditional `markRead` behavior) |
| `StatisticsController` / `StatisticsService` | Presentation / Business logic | Spring controller / service | Computes role-scoped on-demand statistics and groups unrecognized/missing values under `UNKNOWN` |
| `DonationImageService` / `BeneficiaryRequestImageService` | Business logic | Spring services | Enforces ownership, validates uploads, stores objects, cleans up orphaned objects on failure, and streams private bytes |
| `ImageValidator` | Business logic | Spring component | Validates JPEG/PNG/WebP MIME type, max 5 MB size, and magic-byte header signatures |
| `S3ImageStorageService` / `InMemoryImageStorageService` | Data access | Spring services | Stores private UUID-keyed objects in S3 (`AES256`, default profile) or process memory (`local` profile) |
| `GlobalExceptionHandler` | Presentation | Spring `@RestControllerAdvice` | Returns `413 Payload Too Large` JSON for `MaxUploadSizeExceededException` |
| `DonorDashboardPage` / `VolunteerDashboardPage` / `BeneficiaryDashboardPage` / `AdminDashboardPage` | Frontend | React components | Role-scoped dashboards for donation, volunteer, request, scheduling, image, notification, and statistics workflows |

## Implementation Scope

| Capability | Status |
|---|---|
| Donation create, list, get, detail update, cancel, and status update | Implemented; DynamoDB by default, in-memory only with `local` profile; status changes require ADMIN |
| Volunteer profile lifecycle and self-service assignment dashboard | Implemented; volunteer role required |
| Admin volunteer provisioning, location discovery, and donation assignment | Implemented; admin role required |
| Assignment capacity and state transitions | Implemented; atomic DynamoDB transactions and synchronized local repository |
| Pickup scheduling and one-hour slot conflict prevention | Implemented; atomic 60-minute slot reservation on volunteer profile item |
| Donor, Volunteer, Beneficiary, and Admin user roles & dashboards | Implemented; public registration is restricted to Donor and Beneficiary |
| Registration, login, JWT validation, and `/api/auth/me` | Implemented; requires `JWT_SECRET` at application startup |
| Fail-closed route authorization & global upload-size handler | Implemented in `SecurityConfig` and `GlobalExceptionHandler` |
| Private S3 image uploads & authenticated retrieval | Implemented; bucket, encryption, and IAM policy remain deployment prerequisites |
| User DynamoDB persistence | Implemented in code; `WarmConnectUsers`, email GSI, and IAM access remain deployment prerequisites |
| Volunteer profile persistence | Implemented in code; volunteer table, availability GSI, donation volunteer GSI, and IAM access remain deployment prerequisites |
| First administrator provisioning | Implemented as an opt-in environment-configured bootstrap; no default password is supplied |
| Beneficiary request submission and own-request access | Implemented; beneficiary role required and identity comes from the JWT subject |
| Admin approval and rejection | Implemented; only pending requests can be reviewed and reviewer/timestamp are recorded |
| Donation matching | Implemented; one whole AVAILABLE donation can be reserved for one compatible approved request |
| Request fulfillment | Implemented; admin fulfillment is rejected unless the matched donation is DISTRIBUTED |
| Beneficiary request persistence | Implemented in code; table, GSIs, and IAM access remain deployment prerequisites |
| In-app notifications | Implemented; notification table and notification-table permissions plus users-table `Scan` permission are deployment prerequisites |
| Role-scoped statistics and reports | Implemented; computed on demand from existing repositories |
| DynamoDB & S3 persistence | Implemented as default; live AWS access is not exercised by automated tests; deployment has not been performed |
