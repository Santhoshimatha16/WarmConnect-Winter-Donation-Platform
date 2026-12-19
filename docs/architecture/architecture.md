# WarmConnect Architecture

This document describes the current Phase 2 implementation and separates it from the planned four-role platform. The diagrams reflect source code and build configuration; AWS account resources are not independently queried from this workspace.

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
        DonationController["Donation Controller"]
        DonationService["Donation Service"]
        DonationRepository["Donation Repository Interface"]
    end
    subgraph DefaultStore["Default Profile Storage"]
        DynamoRepository["DynamoDB Donation Repository"]
        DynamoClient["AWS SDK DynamoDB Client"]
    end
    subgraph LocalStore["Local Profile Storage"]
        MemoryRepository["In Memory Repository"]
        DonationMap[("Concurrent Hash Map")]
    end
    subgraph AwsStore["Configured AWS Table"]
        DonationsTable[("WarmConnectDonations")]
    end

    Browser -->|"loads UI"| ReactUI
    ReactUI -->|"JSON over HTTP"| SpringAPI
    SpringAPI -->|"routes requests"| DonationController
    DonationController -->|"delegates"| DonationService
    DonationService -->|"uses interface"| DonationRepository
    DonationRepository -->|"default profile"| DynamoRepository
    DonationRepository -->|"local profile"| MemoryRepository
    DynamoRepository -->|"AWS SDK calls"| DynamoClient
    DynamoClient -->|"region ap-south-1"| DonationsTable
    MemoryRepository -->|"reads and writes"| DonationMap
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
| AWS client libraries | AWS SDK for Java 2.x | 2.31.54 | DynamoDB client configured with `DefaultCredentialsProvider` |
| Database | DynamoDB | Owner-reported | Default persistence for donation records in `WarmConnectDonations` |

### Data Storage & External Services

The default Spring profile writes donations to the configured DynamoDB table through the AWS SDK v2 client. The `local` profile selects an in-memory `ConcurrentHashMap`; its data is lost when the process restarts. Configuration names `WarmConnectDonations` in `ap-south-1`, with `donationId` as the string partition key. Repository tests use a mocked client; the table and IAM setup were not independently queried or verified.

### Key Architectural Decisions

- The backend separates controller, service, repository interface, and repository implementation.
- `DynamoDBDonationRepository` is the default implementation; `InMemoryDonationRepository` is enabled only with the `local` profile.
- The frontend remains the unmodified React/Vite starter; no routing, API service, role UI, or authentication integration is present.

## Component Relationships

<!-- mermaid-checked: no \n, no em-dash/en-dash, no {} in labels, subgraphs are id["label"], arrows are -->|"label"|, all subgraphs closed by end, ids unique -->
```mermaid
flowchart LR
    subgraph cPresentation["Presentation"]
        cApp["App.jsx"]
        cController["DonationController"]
    end
    subgraph cBusiness["Business Logic"]
        cService["DonationService"]
    end
    subgraph cDataAccess["Data Access"]
        cRepository["DonationRepository"]
        cDynamoRepo["DynamoDBDonationRepository"]
        cMemory["InMemoryDonationRepository"]
        cMap[("Concurrent Hash Map")]
        cDynamoClient["DynamoDbClient"]
        cTable[("WarmConnectDonations")]
    end

    cApp -->|"HTTP request"| cController
    cController -->|"delegates"| cService
    cService -->|"calls"| cRepository
    cRepository -->|"default profile"| cDynamoRepo
    cRepository -->|"local profile"| cMemory
    cMemory -->|"stores in"| cMap
    cDynamoRepo -->|"calls"| cDynamoClient
    cDynamoClient -->|"reads and writes"| cTable
```

### Component Inventory

| Component | Layer | Type | Responsibility |
|---|---|---|---|
| `App.jsx` | Frontend | React component | Renders the Vite starter page and local counter |
| `DonationController` | Presentation | Spring REST controller | Exposes donation create, list, get, update, and status operations |
| `DonationRequest` | API contract | Java record | Validated body for donation creation and detail updates |
| `DonationStatusRequest` | API contract | Java record | Validated status transition request, including assignment volunteer ID |
| `DonationService` | Business logic | Spring service | Creates donations, normalizes detail updates, validates status transitions, and delegates persistence |
| `Donation` | Domain model | Mutable Java class | Donation data returned by the existing API |
| `DonationStatus` | Domain model | Enum | Defines the supported status values and transitions |
| `DonationRepository` | Data access | Interface | Defines save, read, list, and conditional update operations |
| `DynamoDBDonationRepository` | Data access | Spring repository | Persists donation attributes in the configured DynamoDB table |
| `InMemoryDonationRepository` | Data access | Spring repository | Stores donation objects in a process-local concurrent map under the `local` profile |

## Current and Planned Scope

| Capability | Status |
|---|---|
| Donation create, list, get, detail update, and status update | Implemented; DynamoDB by default, in-memory only with `local` profile |
| Donor, Volunteer, Beneficiary, and Admin roles | Planned; no user or role model exists |
| Beneficiary request submission | Planned; no request model or endpoint exists |
| Admin approval before distribution | Planned; no approval or distribution workflow exists |
| DynamoDB persistence | Implemented as the default repository; live AWS access is not exercised by automated tests |
