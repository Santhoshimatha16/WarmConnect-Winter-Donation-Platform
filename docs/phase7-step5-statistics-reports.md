# Phase 7 Step 5: Statistics and Reports

## Implemented

- Added JWT-scoped statistics endpoints for ADMIN, DONOR, VOLUNTEER, and BENEFICIARY.
- Aggregated all values from the existing repository records; no sample values, persistent statistics model, table, or index were introduced.
- Updated all four dashboards to read summary metrics from the statistics API, retain their existing operational lists, and show loading/error states.
- Added admin breakdowns for donation statuses, beneficiary-request statuses, pickup statuses, and donation item types.
- Refreshes update dashboard statistics after relevant donation, pickup, request, and volunteer-management operations.
- Added unit, repository-query, and authenticated integration coverage for counts, empty data, ownership, and role authorization.

## API Endpoints

| Method and path | Access | Response summary |
|---|---|---|
| `GET /api/admin/statistics` | ADMIN | Donation totals/statuses/item types; request totals/statuses; enabled volunteer count; pickup totals/statuses; completed distributions |
| `GET /api/donors/me/statistics` | DONOR | Current donor's donation total and status counts |
| `GET /api/volunteers/me/statistics` | VOLUNTEER | Current volunteer's donation history, active/assigned/picked-up counts, completed pickups, future scheduled pickups, and donation status counts |
| `GET /api/beneficiary/me/statistics` | BENEFICIARY | Current beneficiary's request total and status counts |

Non-admin identities are derived exclusively from the validated JWT subject. The APIs do not accept caller-supplied user IDs. See [REST API contracts](./api/rest-api.md).

## Metric Semantics

- Donation and request totals count records, not total item quantity.
- Donation item-type breakdowns count donation records by item type.
- Admin volunteer count includes enabled VOLUNTEER user accounts.
- Pickup schedule counts represent donation records with a stored schedule timestamp and the current/latest schedule state, not historical reschedules.
- Completed distributions count donations with `DISTRIBUTED` status.
- Volunteer active assignments count `ASSIGNED` and `PICKED_UP` donation records; the assigned and picked-up buckets remain separately available.
- Completed pickups count schedule `COMPLETED` records and donation records in `PICKED_UP` or `DISTRIBUTED`, covering scheduled and unscheduled pickup workflows.
- Upcoming pickups include only `SCHEDULED` records with a future timestamp.
- Known enum status and item-type buckets are returned as zero for empty categories. Unrecognized or missing values are grouped under `UNKNOWN`.

## Storage, Deployment, and Cost

No new AWS resource, table, GSI, stream, or IAM policy is required. Existing DynamoDB access is reused:

- Admin aggregates scan the donations, beneficiary-request, and users tables through existing paginated repository methods.
- Donor and beneficiary metrics use their existing owner indexes.
- Volunteer history queries the existing donations `volunteerId-index`, including completed/distributed records.
- Runtime permissions must already allow the corresponding existing `Scan` and `Query` operations.

Admin-wide scans consume reads proportional to table size and can increase latency and DynamoDB read costs as the platform grows. This implementation deliberately avoids stale counters or materialized totals; a future high-volume design should review consistency, reconciliation, and least-privilege access before adding an aggregation strategy. No live AWS writes, deployments, resource changes, or IAM changes were performed.

## Verification

Validation completed:

- `.\mvnw.cmd clean verify` from `backend`: **passed**, 155 tests, 0 failures, 0 errors, 0 skipped.
- `npm run lint` from `frontend`: **passed** with no warnings or errors.
- `npm run build -- --outDir ..\phase7-step5-build` from `frontend`: **passed**; output was outside `frontend/dist`.
- `git diff --check`: **passed**; Git emitted only line-ending conversion warnings.

Tests use local repositories or mocked DynamoDB clients; they do not access live AWS.

## Limitations

- Statistics are computed at request time and are not a historical reporting system.
- Schedule history is not persisted separately, so reschedules overwrite the current schedule and are not separately counted.
- Admin aggregate scans may become expensive for large tables.
- Upcoming pickup statistics change with wall-clock time; refresh requests to obtain current values.
