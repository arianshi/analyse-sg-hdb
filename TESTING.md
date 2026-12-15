# Testing

## What runs where

| Check | Where | Status |
|---|---|---|
| Backend unit, integration and architecture tests (288) | locally, `cd backend && ./mvnw verify` | passes |
| Coverage gate: at least 85 % line coverage, JaCoCo | locally, as part of `verify` | passes |
| Frontend tests (99), lint, typecheck, Prettier, production build | locally, `cd frontend && npm test` etc. | pass |
| Frontend security audit | `npm audit --omit=dev` | 0 vulnerabilities (Next.js pinned to 16.4.6) |
| Backend and frontend tests, on the cluster | the test Job in `deploy/k8s/build/test-job.yaml` | passed (2026-12-15) |
| Container image build | the Kaniko Job | built and pushed to ECR (2026-12-15) |
| GitHub Actions workflow | `.github/workflows/ci.yml` | **never executed**: the account is billing-locked |
| Docker Compose | `docker-compose.yml` | **never executed**: no Docker on the development Mac |
| Real Claude provider | `ANTHROPIC_API_KEY` | **never executed**: tests use a scripted model |
| AWS deployment | Terraform and manifests | EKS running; CloudFront blocked by account verification |

## The test layers

- **Ingest:** cleaning rules with injected defects, the Data.gov.sg client against mocked HTTP (retries, 429, pending,
  bad payloads, the HTTPS-only rule), the disk cache, and the snapshot loader. The committed snapshot's checksum is tested.
- **Data:** DuckDB connections share one database; the repository's SQL is exercised against a small hand-checkable
  dataset (`TestData`, whose expected medians are worked out by hand in the test comments).
- **Analytics and insights:** each statistic and each fact against the same fixture; thin samples never ranked; the
  partial month excluded from every comparison.
- **Ask:** the rule-based intent parser, the planner, the verifier (numbers, directions, towns, years), the pipeline's
  stages, the scripted-model paths (a valid reading, an unknown town, an unreadable reply, a draft that fails twice),
  the run store, and the SSE endpoints (including keep-alive comments).
- **Web:** every endpoint's JSON shape, bad input as RFC 9457 problems, CSV download, CORS, the refresh key, the
  CloudFront origin check.
- **Real data:** the committed snapshot is loaded and checked for size, drop rate and the partial latest month.
- **Performance:** twenty mixed filtered summary and trend requests finish within ten seconds on the real snapshot.
- **Architecture:** ArchUnit enforces the layer order (ingest, data, analytics, insights, ask, web).
- **Frontend:** the explorer (filters, KPIs, five charts with text alternatives, the transactions table), the Ask stream
  (events, result, polling after a dropped connection), the answer views, and the insight cards.

## Results at the time of writing

- Backend: 288 tests, 0 failures, coverage gate met (`./mvnw verify`, JDK 25).
- Frontend: 99 tests, 0 failures; lint, typecheck, Prettier and the static build pass.
- `make test` (both suites, end to end): passes.

## Local run (Task 16)

- `make run` (production jar with the UI inside) on http://localhost:8080: `scripts/smoke.sh` passed all 8 checks: the
  readiness probe, the meta and summary endpoints, the insights list, the three pages, and an Ask run that completed
  within 30 seconds.
- `make run-https` on https://localhost:8443 with a self-signed certificate: `scripts/smoke.sh --insecure` passed all 8 checks.

## Independent checks

- `scripts/spotcheck.py` recomputes the headline medians with the standard library. Its results are in DATA_SOURCES.md.
