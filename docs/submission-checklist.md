# WarmConnect Final Submission Checklist

Use this checklist to verify repository readiness before final academic or project submission.

## 1. Repository & Code Quality
- [x] Phases 0–8 implemented without recreating or overwriting existing features.
- [x] Backend compiles cleanly with Java 21 and Spring Boot `4.2.1`.
- [x] Frontend lints cleanly (`npm run lint` — 0 warnings, 0 errors).
- [x] Frontend builds cleanly (`npm run build`).
- [x] `frontend/dist` was not modified manually.
- [x] `git diff --check` passes with zero whitespace errors (exit code 0).
- [ ] Optional local cleanup: remove stray untracked `backend/startup-error.txt` before final commit if not wanted in submission archive.
- [ ] Commit and push final changes (intentionally **not** performed automatically).

## 2. Automated Testing
- [x] Backend unit, repository, and integration tests pass via `.\mvnw.cmd clean verify` (168 tests, 0 failures, 0 errors, 0 skipped).
- [x] Frontend helper unit tests pass via `node --test tests/services.test.mjs` (7 tests, 3 suites, 0 failed).
- [x] Tests run without requiring live AWS resources or paid services.

## 3. Security Verification
- [x] Zero hardcoded credentials, AWS keys, private keys, or committed `JWT_SECRET` values in source or docs.
- [x] Zero unsafe frontend sinks (`dangerouslySetInnerHTML`, `innerHTML`, `eval(`, `new Function`).
- [x] Passwords hashed with BCrypt (strength 12); `passwordHash`, `imageKey`, and `matchedRequestId` excluded from JSON responses.
- [x] Unmapped routes fail closed in `SecurityConfig`.
- [x] Role-based access control and ownership checks enforced across all four roles.
- [x] File uploads validated (JPEG/PNG/WebP, magic bytes, 5 MB max, `413` JSON handler), stored with UUID keys and SSE-S3 `AES256`, served with `nosniff` and `no-store`.

## 4. Documentation Completeness
- [x] Root [README.md](../README.md) created with setup, stack, structure, env vars, testing, and limitations.
- [x] [System Architecture](architecture/architecture.md) updated with Mermaid diagram, S3/statistics/dashboard components, and fail-closed security notes.
- [x] [Data Model & DynamoDB Design](database/data-model.md) documents all 5 existing tables, keys, GSIs, relationships, access patterns, and Phase 8 parity notes.
- [x] [REST API Contracts](api/rest-api.md) updated to remove outdated starter-UI notes and reflect `GlobalExceptionHandler` / fail-closed routing.
- [x] [Frontend README](../frontend/README.md) updated to reflect all four implemented dashboards and tests.
- [x] [Local Setup Guide](local-setup-guide.md) created.
- [x] [AWS Deployment Preparation Guide](aws-deployment-guide.md) created (explicitly noting deployment has not been performed).
- [x] [Project Demo Guide](project-demo-guide.md) created with 6–8 minute video timeline.
- [x] [Team Contributions](team-contributions.md) template created with placeholders for 2 members.
- [x] Historical phase reports (`docs/PHASE0-REPORT.md` through `docs/phase8-final-testing-security.md`) preserved.

## 5. Manual Tasks Remaining Before Final Submission
- [ ] Fill in actual member names, IDs, assigned workstreams, and reflections in [team-contributions.md](team-contributions.md).
- [ ] Record the 6–8 minute demonstration video following [project-demo-guide.md](project-demo-guide.md) using the `local` profile.
- [ ] Confirm any course/institution-specific submission format (PDF export, ZIP archive, repo link, or slide deck).
- [ ] If later deploying to AWS, complete all prerequisites in [aws-deployment-guide.md](aws-deployment-guide.md) and perform a staging smoke test first.
