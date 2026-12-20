# WarmConnect Project Demonstration Guide

This guide outlines a structured walkthrough and a suggested 6–8 minute presentation video timeline for demonstrating WarmConnect locally (using the `local` profile with zero live AWS dependencies).

## Pre-Demo Preparation

1. Start the backend with `SPRING_PROFILES_ACTIVE=local`, a generated `JWT_SECRET`, and `SECURITY_BOOTSTRAP_ADMIN_*` configured (see [local-setup-guide.md](local-setup-guide.md)).
2. Start the frontend (`npm run dev` in `frontend/`).
3. Prepare one small sample PNG/JPEG image (under 5 MB) for upload demos.
4. Keep four browser contexts/incognito windows ready (or sign in and out) for:
   - **Admin** (bootstrapped credentials)
   - **Donor** (register via `/register`)
   - **Beneficiary** (register via `/register`)
   - **Volunteer** (provisioned by Admin during the demo)

## Presentation Walkthrough

### 1. Introduction & Problem Statement
- Explain the challenge: seasonal winter donations often fail due to uncoordinated pickups, mismatched quantities, unverified requests, and poor status visibility.
- State WarmConnect's goal: a role-based coordination platform uniting Donors, Volunteers, Beneficiaries, and Administrators with strong security and atomic lifecycle rules.

### 2. Technology Stack
- Frontend: React 19, React Router 7, Vite 8, Oxlint.
- Backend: Java 21, Spring Boot 4.2.1, Spring Security OAuth2 Resource Server (HS256 JWT + BCrypt strength 12), Jakarta Validation.
- AWS integration: Amazon DynamoDB (5 tables, atomic transactions) and Amazon S3 (private bucket, SSE-S3 `AES256`, UUID keys), with in-memory `local` implementations for safe development and testing.

### 3. Beneficiary Workflow
1. Register a `BENEFICIARY` account on `/register` (note public registration only permits `DONOR` and `BENEFICIARY`).
2. Sign in and land on `/beneficiary`.
3. Submit a request (e.g., `BLANKET`, quantity `2`, location `Downtown Shelter`, urgency `HIGH`) with an optional image.
4. Show the request card (`PENDING`), expandable details, image preview via authenticated endpoint, and personal statistics overview.

### 4. Donor Workflow
1. Register a `DONOR` account on `/register` and sign in to `/donor`.
2. Create a donation (e.g., `BLANKET`, quantity `3`, pickup location `123 Downtown St`) with an optional image.
3. Highlight edit/cancel controls (available only while `AVAILABLE` and unmatched) and personal donation statistics.
4. Point out the notification bell unread badge for the newly created donation.

### 5. Admin Workflow
1. Sign in as **Admin** on `/admin`.
2. Review platform-wide statistics and breakdowns (donation statuses, request statuses, pickup statuses, item types).
3. Open **Notifications** to show alerts for both the new donation and new beneficiary request.
4. Under **Volunteers**, provision a volunteer account with service area `Downtown` and capacity `3`. Use **Find eligible volunteers** with `123 Downtown St` to demonstrate normalized text-based location discovery.
5. Under **Beneficiary requests**, inspect the submitted request image, **Approve** it, click **Find matches**, and **Match donation** (exclusive whole-donation reservation).
6. Under **Donations**, assign the eligible volunteer to the donation (`AVAILABLE → ASSIGNED`).
7. Under **Pickup schedule**, book a future whole-minute pickup window (reserving a one-hour slot).

### 6. Volunteer Workflow
1. Sign in as the provisioned **Volunteer** on `/volunteer`.
2. Review profile availability, service area (`Downtown`), and active assignment count (`1 of 3`).
3. Note the notification for the new assignment and scheduled pickup.
4. Under **My pickup schedule**, click **Start pickup** (`SCHEDULED → IN_PROGRESS`), then **Complete pickup** (`IN_PROGRESS → COMPLETED`), which automatically transitions the donation to `PICKED_UP` and releases the time slots.
5. Show updated volunteer statistics.

### 7. Completing the Donation Lifecycle
1. Switch back to **Admin** → **Donations** and click **Mark distributed** (`PICKED_UP → DISTRIBUTED`), releasing the volunteer's active capacity slot.
2. Switch to **Admin** → **Beneficiary requests** and click **Mark fulfilled** (now unlocked because the matched donation is `DISTRIBUTED`).
3. Open notifications on **Donor** and **Beneficiary** to show `DONATION_DISTRIBUTED` and `BENEFICIARY_REQUEST_FULFILLED` updates.

### 8. AWS Integration Explanation
- Show [docs/architecture/architecture.md](architecture/architecture.md) Mermaid diagram and summarize the 5 DynamoDB tables, transactional guarantees (unique email reservation, assignment + capacity, 60-minute pickup slot reservation, exclusive whole-donation matching), and private S3 storage with no public/presigned URLs.
- Clearly note that the live demo runs on the `local` profile and production AWS deployment has not been executed.

### 9. Security & Testing Highlights
- Mention stateless HS256 JWT + BCrypt strength 12, fail-closed `SecurityConfig`, cross-role `403` / cross-user `404` isolation, magic-byte + 5 MB image validation with `413` JSON handling, and Phase 8 security scan confirming zero committed secrets.
- Highlight verification results: **168 backend tests passing** (`.\mvnw.cmd clean verify`), **7 frontend unit tests passing**, **Oxlint 0 warnings/0 errors**, and clean **Vite production build**.

### 10. Conclusion
- Recap how WarmConnect achieves safe, transparent, end-to-end winter donation coordination and mention key next steps for production rollout (AWS provisioning, HTTPS/CSP, pagination, and staging smoke test).

## Suggested 6–8 Minute Video Timeline

| Time | Segment | What to Show |
|---|---|---|
| `0:00 – 0:45` | Introduction | Problem statement, platform overview, landing page (`/`) |
| `0:45 – 1:25` | Architecture & Stack | Briefly show `docs/architecture/architecture.md` diagram and tech stack |
| `1:25 – 2:15` | Beneficiary Flow | Register, submit `BLANKET` request with photo, show stats & `PENDING` status |
| `2:15 – 3:05` | Donor Flow | Register, create matching `BLANKET` donation with photo, show edit/cancel & bell badge |
| `3:05 – 4:45` | Admin Coordination | Overview stats, provision volunteer, location discovery, approve & match request, assign volunteer, schedule pickup |
| `4:45 – 5:45` | Volunteer Fulfillment | View profile & assignment, start and complete scheduled pickup, show updated stats |
| `5:45 – 6:30` | Lifecycle Completion | Admin marks distributed & fulfilled; show Donor & Beneficiary notifications |
| `6:30 – 7:15` | Security, AWS & Testing | Briefly explain DynamoDB transactions, private S3 security, `168` backend tests, `7` frontend tests, clean lint/build |
| `7:15 – 7:45` | Conclusion | Recap achievements, note deployment readiness & next steps |
