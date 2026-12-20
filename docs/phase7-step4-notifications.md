# Phase 7 Step 4: In-App Notifications

## Delivered

- Added a notification domain model, enum, response DTOs, repository interface, local in-memory implementation, and DynamoDB implementation.
- Added JWT-scoped notification APIs for listing, unread counts, marking one notification read, and marking all notifications read.
- Added notification creation after successful donation, assignment, pickup scheduling/progress/cancellation, beneficiary request submission/review, matching, distribution, and fulfillment operations.
- Added a notification bell, unread badge, refresh, timestamps, read/unread styling, and mark-read actions to the authenticated site navigation.
- Updated the REST API, architecture, and data-model documentation.

## API

| Method | Path | Access | Behavior |
|---|---|---|---|
| `GET` | `/api/notifications` | DONOR, VOLUNTEER, BENEFICIARY, ADMIN | Return only the authenticated user's notifications |
| `GET` | `/api/notifications/unread-count` | All four roles | Return the caller's `unreadCount` |
| `PATCH` | `/api/notifications/{notificationId}/read` | All four roles | Mark the caller's notification read; another user's or missing ID returns `404` |
| `PUT` | `/api/notifications/read-all` | All four roles | Mark all unread notifications belonging to the caller; return `markedRead` |

Recipient identity comes exclusively from the validated JWT subject. ADMIN users can only see and change their own notification records; no endpoint lists notifications for another user.

The response contains `notificationId`, `type`, `title`, `message`, optional `referenceType`/`referenceId`, `createdAt`, `readAt`, and `read`. It does not expose `recipientId`. Notification types cover donation creation, volunteer assignment, pickup lifecycle, beneficiary request submission/review, donation matching/distribution, and request fulfillment.

## Persistence and Deployment

The default repository is DynamoDB; the `local` profile uses an in-memory concurrent map. Configure the notification table with `AWS_DYNAMODB_NOTIFICATIONS_TABLE` (default `WarmConnectNotifications`). The required table key schema is:

- Partition key: `recipientId` (String)
- Sort key: `notificationId` (String)
- No GSI is required.

The application role needs least-privilege `dynamodb:PutItem`, `dynamodb:Query`, `dynamodb:GetItem`, and `dynamodb:UpdateItem` access to that table. Donation and request submission alerts are also sent to enabled administrators; their IDs are found by a paginated scan of the configured users table, which requires `dynamodb:Scan` scoped to that table. Do not grant these permissions to the browser or end users.

Writes use stable event/recipient-derived notification IDs and conditional DynamoDB puts to avoid duplicate records where practical. Read updates are conditional and recipient-scoped. The application does not create tables, update IAM, or write live AWS data.

## Verification

- `backend`: `.\mvnw.cmd clean verify` — passed; 148 tests, 0 failures, 0 errors, 0 skipped.
- `frontend`: `npm run lint` — passed with no warnings or errors.
- `frontend`: `npm run build -- --outDir <temporary-directory>` — passed; output was kept outside `frontend/dist`.
- `git diff --check` — passed; Git reported only existing line-ending normalization notices.

Notification repository tests use mocked DynamoDB clients and local repositories. The authenticated integration test exercises role access, recipient isolation, notification creation, unread counts, individual read, and mark-all-read using the local profile.

## Limitations

- Notifications are in-app only; email, SMS, push delivery, and real-time transport are not included.
- The list response is unpaginated, and unread counts query the recipient's notification partition. Read cost and response size grow with per-user history.
- Finding administrator recipients scans the users table for each new donation or request event. A dedicated admin index or event-driven fan-out is preferable at larger scale.
- Notification persistence is synchronous after the primary lifecycle operation. If notification storage is unavailable or the required DynamoDB permissions are missing, the request can report an error after its primary record has already been saved or changed.
- The bell refreshes its unread count on authenticated mount and refreshes the list/count when opened or manually refreshed; there is no background polling or push update.
