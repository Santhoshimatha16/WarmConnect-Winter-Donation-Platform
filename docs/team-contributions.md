# Team Contributions

> **Note:** Replace the placeholder names below with the actual team members' names and confirm the final division of responsibilities before submitting. Responsibilities listed below strictly reflect features and artifacts present in this repository; no individual authorship is assumed or invented.

## Team Members

| Member | Name | GitHub / Student ID |
|---|---|---|
| Member 1 | `[Member 1 Name]` | `[ID / Handle]` |
| Member 2 | `[Member 2 Name]` | `[ID / Handle]` |

## Project Workstreams to Assign Between Members

Assign each verified project workstream accurately to the member(s) who implemented or reviewed it:

| Workstream | Actual Deliverables in Repository | Assigned Member(s) |
|---|---|---|
| Foundation & Data Modeling (Phases 0–1) | Project setup, Spring Boot + Maven wrapper, Vite + React scaffold, `DynamoDBConfig`, repository interfaces, initial data-model docs | `[Assign]` |
| Donation Management (Phase 2) | `Donation`, `DonationStatus`, `DonationService`, `DonationController`, `DynamoDBDonationRepository`, `InMemoryDonationRepository`, unit tests | `[Assign]` |
| Authentication & RBAC (Phase 3) | `User`, `UserRole`, `JwtConfiguration`, `JwtService`, `SecurityConfig`, `AuthService`, `AuthController`, `BootstrapAdminRunner`, `DynamoDBUserRepository`, security integration tests | `[Assign]` |
| Volunteer Management & Location Discovery (Phases 4 & 7.2) | `VolunteerProfile`, `VolunteerManagementService`, `VolunteerController`, `AdminVolunteerController`, `DynamoDBVolunteerRepository`, `LocationTextMatcher`, tests | `[Assign]` |
| Beneficiary Requests & Matching (Phase 5) | `BeneficiaryRequest`, `BeneficiaryRequestService`, `BeneficiaryRequestController`, `AdminBeneficiaryRequestController`, `DynamoDBBeneficiaryRequestRepository`, cross-table matching transaction tests | `[Assign]` |
| Frontend Auth & Role Dashboards (Phase 6) | `AuthContext`, `ProtectedRoute`, `GuestRoute`, `api.js`, `LoginPage`, `RegisterPage`, `DonorDashboardPage`, `VolunteerDashboardPage`, `BeneficiaryDashboardPage`, `AdminDashboardPage`, responsive CSS | `[Assign]` |
| Pickup Scheduling (Phase 7.1 & 7.1b) | `PickupScheduleController`, `PickupScheduleService`, 60-minute slot reservation logic, admin & volunteer scheduling UI | `[Assign]` |
| Private S3 Image Uploads (Phase 7.3) | `S3Config`, `ImageValidator`, `S3ImageStorageService`, `InMemoryImageStorageService`, `DonationImageService`, `BeneficiaryRequestImageService`, `ImageUploadField`, `ImageUploadPanel`, `AuthenticatedImage` | `[Assign]` |
| In-App Notifications (Phase 7.4) | `Notification`, `NotificationType`, `NotificationService`, `NotificationController`, DynamoDB/in-memory repositories, `NotificationCenter.jsx` | `[Assign]` |
| Statistics & Reports (Phase 7.5) | `StatisticsService`, `StatisticsController`, role-scoped DTOs, dashboard summary cards & admin breakdowns | `[Assign]` |
| Final Hardening, Testing & Security Review (Phase 8) | Phase 8 bug fixes (`toDonation`, fail-closed `SecurityConfig`, `TransactionConflict`, `UNKNOWN` stats grouping, `GlobalExceptionHandler`, frontend guards), 168 backend tests, 7 frontend unit tests, `docs/phase8-final-testing-security.md` | `[Assign]` |
| Final Documentation & Presentation Prep (Phase 9) | Root `README.md`, updated architecture/API/data-model docs, local setup guide, AWS deployment guide, demo guide, submission checklist | `[Assign]` |

## Individual Reflection Placeholders

### `[Member 1 Name]`
- Key areas contributed: `[Fill in based on actual work]`
- Main technical challenges solved: `[Fill in]`

### `[Member 2 Name]`
- Key areas contributed: `[Fill in based on actual work]`
- Main technical challenges solved: `[Fill in]`
