# Phase 7 Step 2: Location Discovery and Service Areas

## Implementation

- Volunteers continue to create and update their own service areas through the existing self-profile APIs.
- ADMIN can view volunteer service areas in the volunteer list and manage a volunteer's availability, service areas, and capacity through the existing admin profile API.
- ADMIN can find eligible volunteers for a donation pickup location from the donation assignment view, and can search any pickup location from the new Volunteer Management discovery panel. Discovery only returns eligible volunteers; it does not assign them.
- Available volunteers continue to be filtered by availability and remaining assignment capacity. The existing explicit admin assignment action and conditional capacity updates remain required.

## Location matching approach

Service-area names and pickup-location text are normalized using Unicode compatibility decomposition, diacritic removal, lower-case conversion, punctuation separation, and whitespace collapse. Matching requires the entire normalized service-area phrase to occur at a word boundary in the normalized pickup-location text. For example, `North Shore` matches `42 Main Road, NORTH-SHORE`, but not `Northshore`.

The backend uses the same matcher in eligible-volunteer discovery and assignment checks. DynamoDB assignment reads the profile to identify a matching stored service-area value, then requires that value to remain in the profile in the atomic donation/capacity transaction. No geocoding, distance calculation, mapping service, new AWS resource, or new index is introduced.

## API endpoints

| Method and path | Role | Purpose |
|---|---|---|
| `POST /api/volunteers/me/profile` | VOLUNTEER | Create own profile with one or more service areas |
| `GET /api/volunteers/me/profile` | VOLUNTEER | View own profile and service areas |
| `PUT /api/volunteers/me/profile` | VOLUNTEER | Update own service areas, availability, and capacity |
| `GET /api/admin/volunteers` | ADMIN | View volunteer profiles and service areas |
| `PUT /api/admin/volunteers/{volunteerId}/profile` | ADMIN | Manage a volunteer profile and service areas |
| `GET /api/admin/volunteers/eligible?pickupLocation=...` | ADMIN | Discover available volunteers matching a pickup location |
| `POST /api/admin/donations/{donationId}/assignment` | ADMIN | Explicitly assign a donation to an eligible volunteer |

Service areas must contain letters or numbers, are limited to 100 characters each, and must have 1–50 entries. Pickup-location search text is required and limited to 500 characters. Invalid or empty search values return `400 Bad Request`.

## Security

- `/api/volunteers/**` remains VOLUNTEER-only; self-service profile identity comes from the authenticated JWT subject.
- `/api/admin/**` remains ADMIN-only, including profile management, eligible-volunteer discovery, and donation assignment.
- Donors, beneficiaries, and unauthenticated callers cannot access administrative service-area management or discovery.
- Location discovery never causes automatic assignment. Assignment remains a separate ADMIN action that rechecks availability, capacity, donation state, and location eligibility.

## Deployment prerequisites

- No schema migration, DynamoDB table/GSI change, IAM permission change, or AWS resource creation is required.
- Existing volunteer profile `serviceAreas` values remain readable; matching normalizes legacy values at comparison time. New or updated values are stored in normalized form.
- Deploy the frontend and backend versions together to expose the new admin discovery panel and use the updated matching behavior.
- Existing deployment permissions must continue to allow the current volunteer profile read/update, availability-index query, and conditional transaction operations.

## Verification

- `.\mvnw.cmd clean verify` — passed; 131 tests, 0 failures, 0 errors, 0 skipped.
- `npm run lint` — passed.
- `npm run build -- --outDir <temporary directory> --emptyOutDir` — passed; output was outside `frontend/dist`.
- `git diff --check` — passed.
- Tests use the `local` profile or mocked DynamoDB clients; no live AWS writes were performed.

## Known limitations

- Matching is lexical phrase containment, not geographic distance. It cannot infer nearby neighborhoods, postal-code equivalence, or misspellings unless those names are explicitly entered as service areas.
- Eligible-volunteer discovery uses the existing availability GSI and filters service-area phrases and capacity in application code; it may read every available profile as the profile count grows.
- The UI displays the backend's eligible results and does not guarantee a volunteer remains eligible until the admin completes assignment; backend conditional checks are authoritative.
