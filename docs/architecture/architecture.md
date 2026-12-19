# WarmConnect Architecture

This document describes the inspected Phase 0 implementation and separates it from the proposed four-role platform. The diagrams reflect source code and build configuration; owner-reported AWS resources are identified as unverified from this workspace.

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
        MemoryRepository["In Memory Repository"]
    end
    subgraph RuntimeStore["Current Runtime Storage"]
        DonationMap[("Concurrent Hash Map")]
    end
    subgraph PlannedCloud["Owner Reported AWS Target"]
        DonationsTable[("WarmConnectDonations Table")]
    end

    Browser -->|"loads UI"| ReactUI
    ReactUI -->|"JSON over HTTP"| SpringAPI
    SpringAPI -->|"routes requests"| DonationController
    DonationController -->|"delegates"| DonationService
    DonationService -->|"uses interface"| DonationRepository
    DonationRepository -->|"implemented by"| MemoryRepository
    MemoryRepository -->|"reads and writes"| DonationMap
    SpringAPI -.->|"planned only; no client configured"| DonationsTable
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
| AWS client libraries | AWS SDK for Java 2.x | 2.31.54 | DynamoDB and AWS authentication libraries are dependencies; no runtime client is configured |
| Database | DynamoDB | Owner-reported | Planned persistence target; not connected by current source |

### Data Storage & External Services

The running application currently persists donations only in an in-memory `ConcurrentHashMap`; data is lost when the process restarts. The owner reports a DynamoDB table named `WarmConnectDonations`, with string partition key `donationId`, in `ap-south-1`. The Maven project includes DynamoDB and AWS authentication libraries, but no DynamoDB client, repository implementation, table/region configuration, or AWS call was found. The table and IAM setup were not independently queried or verified.

### Key Architectural Decisions

- The backend separates controller, service, repository interface, and repository implementation.
- `InMemoryDonationRepository` is the only repository implementation, so the repository abstraction does not currently provide durable storage.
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
        cMemory["InMemoryDonationRepository"]
        cMap[("Concurrent Hash Map")]
    end

    cApp -->|"HTTP request"| cController
    cController -->|"delegates"| cService
    cService -->|"calls"| cRepository
    cRepository -->|"implemented by"| cMemory
    cMemory -->|"stores in"| cMap
```

### Component Inventory

| Component | Layer | Type | Responsibility |
|---|---|---|---|
| `App.jsx` | Frontend | React component | Renders the Vite starter page and local counter |
| `DonationController` | Presentation | Spring REST controller | Exposes donation create and list operations |
| `DonationRequest` | API contract | Java record | Immutable request body for donation creation |
| `DonationService` | Business logic | Spring service | Creates donation IDs, sets initial status/time, and delegates persistence |
| `Donation` | Domain model | Mutable Java class | Donation data returned by the existing API |
| `DonationRepository` | Data access | Interface | Defines save, find-by-ID, and list operations |
| `InMemoryDonationRepository` | Data access | Spring repository | Stores donation objects in a process-local concurrent map |

## Current and Planned Scope

| Capability | Status |
|---|---|
| Donation creation and listing | Implemented, in-memory only |
| Donor, Volunteer, Beneficiary, and Admin roles | Planned; no user or role model exists |
| Beneficiary request submission | Planned; no request model or endpoint exists |
| Admin approval before distribution | Planned; no approval or distribution workflow exists |
| DynamoDB persistence | Planned; dependencies exist but no runtime integration exists |
