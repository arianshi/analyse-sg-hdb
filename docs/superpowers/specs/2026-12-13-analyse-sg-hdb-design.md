# Analyse SG HDB: design

Status: **draft for approval** (2026-12-13). Nothing has been built. This is a new project, derived from `Projects/policy-analytics-platform` (the "template").

## 1. Intent

Arian has a take-home technical assessment (brief in `~/Downloads/test.png`; roughly a 3-day deadline, so about 2026-12-16, assuming the clock started today). The brief asks for a full-stack web app on a public data.gov.sg dataset, with:

1. a dataset selected and integrated,
2. a user-friendly interface to explore and interact with the data,
3. good frontend and backend design,
4. **Infrastructure as Code that defines the AWS infrastructure needed to deploy and operate the app**,
5. automated tests and technical documentation,
6. (optional) analysis of the dataset with meaningful insights or summaries.

Submission is a Git repository containing source, IaC, tests and a README with setup and run instructions. AWS deployment is **not required**, but the app **must run locally**. The reviewers are an engineer and a hiring manager; they judge design quality, IaC, tests and docs.

Arian chose to reuse the template's architecture (so the work shows a consistent engineering style and a verified-numbers approach), to analyse **SG HDB resale flat prices**, and to target **AWS EKS**.

## 2. Goals, non-goals, anti-goals

**Goals**
- G1. **Explorer**: filter HDB resale transactions (town, flat type, flat model, storey range, date range, price range) and see KPIs, price trends, town comparisons, distributions, a lease-vs-price view and a paginated, sortable, exportable transaction table.
- G2. **Insights** (requirement 6): a set of auto-computed findings (growth/CAGR, town rankings and rank changes, price-per-sqm, remaining-lease effect, storey premium, anomalous months, record transactions). Every number is computed by code and carries a citation to the dataset and filter used.
- G3. **Ask panel** (optional extra): natural-language questions ("which towns rose most since 2020?") answered by the template's agent flow (plan, extract, analyse, report). The report's numbers are verified against computed facts before display. Works with **no API key** on the rule-based offline model; a real LLM is optional.
- G4. **Runs locally with no keys and no Docker**, including when Data.gov.sg rate-limits (HTTP 429), using a real committed snapshot.
- G5. **AWS EKS IaC** (Terraform) plus Kubernetes manifests, validated offline, and then **actually applied once, verified, and destroyed** (see section 6).
- G6. Automated tests at every layer, and documentation a stranger can follow.

**Non-goals**
- No other datasets (SingStat, income, rental, mock Excel). One dataset, done well.
- No auth, user accounts, TLS/custom domain, autoscaling or multi-region. The data is public; the README lists these as next steps.
- No production-readiness claim. No persistent multi-user state beyond the single-pod Ask runs.
- No price prediction or "is this flat a good buy" advice.

**Anti-goals** (failure even if it technically works)
- Any number in a report, insight or chart that was not computed from the data.
- Claiming something works that was never executed (Docker images, GitHub Actions, real LLM providers, `terraform apply`). The docs say exactly what was and was not run.
- Leaving AWS resources running after verification, or touching the existing `workflow-tracker` cluster.
- Committing secrets, state files, or anything from `~/Downloads/test.pdf` (unrelated personal documents).

## 3. Constraints

- **Dataset**: Data.gov.sg "Resale flat prices based on registration date from Jan-2017 onwards", id `d_8b84c4ee58e3cfc0ece0d773c8ca6abc`, managed by HDB, Singapore Open Data Licence (keep attribution in citations). Verified 2026-12-13: public, no key, 246,901 rows, coverage 2017-01 to 2026-12, last updated 2026-12-13, 11 columns (`month, town, flat_type, block, street_name, storey_range, floor_area_sqm, flat_model, lease_commence_date, remaining_lease, resale_price`), about 24 MB as CSV. The template's `poll-download` flow already fetches Data.gov.sg CSVs; the API returns HTTP 429 under load.
- **No Docker daemon on this Mac** (Arian's rule: builds and infra-dependent tests run in the cloud, see memory `build-in-cloud-not-local`). Image builds and the full test run happen in **AWS CodeBuild**. Plain `pytest` and `npm test` run locally.
- **AWS**: account `566817817397`, region `ap-southeast-1`, credentials work. A cluster `workflow-tracker` (EKS, created 2026-10-29) already exists and bills; **this project must not modify or reuse it**, and all new resources are prefixed `analyse-sg-hdb` and tagged.
- `terraform apply` costs money: **never run without Arian's explicit go-ahead at that moment**. Expect roughly US$0.25/hour while a cluster of this shape exists (figure from the `workflow-tracker` docs; re-estimate before applying).
- GitHub Actions cannot run (account billing lock, 2026-11-06). A workflow file is still included, labelled unexecuted.
- Creating or pushing a GitHub repo is a publish: ask first (see section 9).

## 4. Approaches considered

**Scope (picked by Arian: C).** A: agentic Q&A only. B: explorer dashboard only. **C: explorer as the core, Ask panel as an add-on over the same analytics engine.** Reason: B satisfies the brief directly and is the safe base; the template's engine and number-verifier make A a cheap extra rather than a rewrite.

**AWS shape (picked by Arian: EKS).** Earlier options were ECS Fargate (recommended before), serverless (Lambda + CloudFront: poor fit for the template's WebSocket stream, 247k-row pandas cold starts, static-only Next.js) and a single EC2/App Runner (least to show). Arian chose **EKS**.

**EKS workload layout (my call).**
- *One image, one Deployment, one LoadBalancer Service* (the template's root `Dockerfile` already builds API + static Next.js export into one image, one origin, so no CORS and no ingress controller). **Chosen.**
- Separate API and UI deployments behind an ALB Ingress. More Terraform and IAM (AWS Load Balancer Controller), a CORS setup, and the WebSocket needs the API origin anyway. More to show, but more to break in 3 days.

**Deployment depth (picked by Arian: option 2).** Real deploy on a fresh cluster from this repo's Terraform, verify, then destroy. Alternatives were IaC-only (nothing proves it applies) and deploying onto the existing cluster (IaC not proven end to end).

## 5. Design

### 5.1 Reuse map

| Reuse near-verbatim | Rewrite for HDB | Drop |
|---|---|---|
| `datasources/http.py`, `cache.py`, `faults.py` (retry, 429 backoff, disk cache, fault injection) | `ontology.py` (towns, flat types, models, measures) | SingStat adapter, Excel mock, sector harmonisation, cross-source join |
| `agents/base.py` (ReAct loop), `workflow.py`, `context.py`, `events.py` | `datasources/catalog.py` + `normalise.py` (one dataset) | Azure, Gemini and Bedrock LLM providers |
| `llm/` router, offline, Anthropic, OpenAI providers; `pricing.py` | `analytics/engine.py` (HDB analyses) + `facts.py` | |
| `reporting/verify.py`, `export.py`, `template.py` (adapted to HDB facts) | `agents/intent.py`, `policies.py`, coordinator/extraction/analytics/reporter prompts and plans | |
| `data_quality.py` framework | frontend: explorer pages (new); keep stream hook, report view, chart components | |
| `api/ws.py`, `db.py` pattern, single-image `Dockerfile`, test harness layout | tests, docs, Terraform, Kubernetes manifests (all new) | |

LLM providers kept: **offline (default) + Anthropic + OpenAI**: small, already tested in the template. Dropped providers cut test and IAM surface. (My call.)

### 5.2 Layers and data flow

```
Data.gov.sg ──poll-download──▶ datasources (retry/cache/snapshot fallback)
                                   │
                           normalise + validate  ──▶ data-quality log
                                   │
                      SQLite (resale table, provenance, DQ log, Ask runs)
                                   │ loaded once into a cached pandas frame
                       analytics (pure functions) ──▶ facts (cited, typed)
                          │                              │
            REST: explorer, insights             Ask agents ─▶ report ─▶ verifier
                          └────────────── FastAPI ──────────────┘
                                   │  serves REST + WebSocket + static UI, one origin
                          Next.js 16 static export (React 19, Recharts)
```

- **Ingestion.** `LIVE_DATA=false` uses the committed snapshot only (default for tests and offline). Otherwise: disk cache (24 h TTL) then live fetch, falling back to the snapshot and marking the run "degraded". Provenance (`live | cache | snapshot`, URL, retrieved-at, SHA-256, licence) flows into every citation. Snapshot is a **real past download** (`data/snapshots/hdb_resale_2017-onwards.csv.gz` + manifest), never fabricated.
- **Cleaning.** Validate types and ranges (price > 0, plausible floor area, parseable month, storey range, lease dates); drop and **log** invalid rows and exact duplicates; derive `year`, `price_per_sqm`, `storey_mid`, `remaining_lease_months`, `flat_age`. Handle schema drift in `remaining_lease` and label variants, discovered at ingestion time and written to `DATA_SOURCES.md` (not assumed here).
- **Analytics.** Pure, unit-testable functions over a pandas frame: monthly median price and $/sqm (overall, by town, by flat type), YoY and CAGR, town ranking and rank change between windows, lease-bin and storey-bin $/sqm, correlation of price/sqm with remaining lease (controlling for flat type is the builder's call), month-level anomaly detection (z-score of month-on-month change), top transactions. Output typed `Fact` objects (value, unit, definition, filter, source).
- **Explorer API (REST, shape indicative).** `GET /api/health`, `/api/meta` (filter options, date bounds, provenance), `/api/summary`, `/api/trend`, `/api/towns/ranking`, `/api/distribution`, `/api/lease-effect`, `/api/transactions` (paging, sort, CSV export), `/api/insights`; `POST /api/refresh` (needs an API key; re-pulls live data). Ask: `POST /api/analyses`, `WS /ws/analyses/{id}`, `GET /api/analyses/{id}` and exports, as in the template.
- **Ask flow.** Coordinator parses the question into a schema-validated intent (towns, flat types, window, measures), plans analyses, the extraction agent loads the frame, the analytics agent computes facts, the reporter drafts, the **verifier checks every number, year, town and citation against the facts**, retries once, then falls back to the rule-based draft. **Known template gaps to fix in the port** (found 2026-11-12): the verifier ignores direction/sign ("grew 6.8%" for a -6.8% fact), and the reporter can publish an unverified draft if the model skips `verify_draft`. Both get a failing test first.
- **Ask runs are pod-local** (SQLite on the pod's ephemeral volume). Hence the Deployment runs **one replica**; this is documented as a known scaling limit with the fix (Postgres/Redis for runs).

### 5.3 UI (text sketch)

```
┌ Analyse SG HDB ──────────── Explorer | Insights | Ask ─── data: live/snapshot ┐
│ Filters            │ KPIs:  Transactions │ Median price │ Median $/sqm │ YoY  │
│ Town  [multi]      │ ┌ Median price over time (by town/flat type) ─────────┐  │
│ Flat type [multi]  │ │  line chart, brush to zoom, group-by selector       │  │
│ Flat model         │ └──────────────────────────────────────────────────────┘ │
│ Storey range       │ ┌ Town ranking (bar) ┐ ┌ Price distribution (histogram)┐ │
│ Dates  [2017→2026] │ └─────────────────────┘ └──────────────────────────────┘ │
│ Price  [min–max]   │ ┌ $/sqm vs remaining lease (scatter/bins) ────────────┐  │
│ [Reset] [Export]   │ └──────────────────────────────────────────────────────┘ │
│                    │ Transactions table: sortable, paged, CSV export          │
└────────────────────┴──────────────────────────────────────────────────────────┘
```
Insights page: ranked cards, each with its computed number, definition and citation. Ask page: question box, live step stream (thought, action, observation), then report, charts, data-quality notes, hallucination-check result, and LLM cost when a real model is used. Styling follows the template. Responsive down to phone width; keyboard-accessible controls; charts have text alternatives (summary line plus table). (My calls.)

### 5.4 Repository layout

```
analyse-sg-hdb/
├─ README.md  ARCHITECTURE.md  TESTING.md  DATA_SOURCES.md  Makefile
├─ backend/        app/ (datasources, analytics, agents, llm, reporting, api) · tests/ · data/snapshots/ · scripts/
├─ frontend/       Next.js 16 app, vitest tests
├─ Dockerfile      single image (API + static UI) · docker-compose.yml (local, optional)
├─ infra/terraform/   AWS: VPC, EKS, ECR, CodeBuild, IAM, outputs
├─ deploy/k8s/     namespace, config, Deployment, Service (+ optional refresh CronJob) · build-in-cloud.sh · buildspec
├─ docs/           DEPLOYMENT.md, design spec
└─ .github/workflows/ci.yml   (written, never executed: billing lock)
```

### 5.5 AWS / EKS

- **Terraform** (`infra/terraform`, local state, git-ignored; S3 backend noted as a next step): VPC with public and private subnets and **one** NAT gateway (cost), EKS cluster plus managed node group, ECR repository, CodeBuild project (tests, image build and push to ECR; source zipped from `HEAD` to S3), IAM roles, CloudWatch logs. Community modules (`terraform-aws-modules`) for VPC and EKS unless the builder finds raw resources clearer. Everything tagged `project=analyse-sg-hdb`.
- **Kubernetes** (`deploy/k8s`, applied with `kubectl`, so Terraform stays AWS-only): Namespace; ConfigMap (`LIVE_DATA`, provider order, runtime dir); Secret created out of band, never committed (refresh API key, optional LLM key); Deployment, 1 replica, with readiness/liveness on `/api/health`, resource requests and limits, non-root, read-only root filesystem where possible; Service type LoadBalancer. The pod builds SQLite from the baked snapshot at start (seconds); the data is public and read-only, so an emptyDir is fine. Optional refresh CronJob if time allows.
- **Node sizing**: measure API memory in CodeBuild, then choose (default t3.medium; variable). Cluster version: newest EKS-supported at apply time.
- **Build flow**: `deploy/build-in-cloud.sh` zips `HEAD` → S3 → CodeBuild (pytest with coverage gate, frontend lint/typecheck/test/build, image build, push) → digest printed → `kubectl set image` to that digest.
- **Deploy-verify-destroy** (Arian's choice 2): validate and plan first (free); **ask Arian for the go-ahead with a fresh cost estimate**; apply; build image; deploy; smoke-test through the load balancer (health, summary, one Ask run); record outcomes in `docs/DEPLOYMENT.md` with the date; **destroy** (`terraform destroy`, then check for leftovers: load balancer, ENIs, EBS, ECR images, log groups); confirm in the AWS console/CLI that nothing named `analyse-sg-hdb` remains. Teardown is part of done.
- **Quota check before apply** (VPC, Elastic IP and NAT limits) since two NAT gateways already exist in the region.

## 6. Testing and verification

- **Backend** (`pytest`, offline, snapshot-based, coverage gate ≥ 90 %): unit (ingestion/normalise/validate, stats, each analysis, ontology, intent, verifier, providers, router), integration (API with TestClient over the snapshot; end-to-end Ask on the offline model), data-quality tests with injected defects, LLM-behaviour tests (hallucination, accuracy against hand-computed values on a small fixture, consistency), and a light performance test (filtering 247k rows within a budget).
- **Frontend** (`vitest` + Testing Library): filter state, chart data mapping, table paging/sort, Ask stream hook, error and empty states.
- **Infrastructure**: `terraform fmt -check` and `validate`, a `plan` against the real account (read-only), and Kubernetes manifests checked with a schema validator or `kubectl apply --dry-run=client`.
- **Cloud**: the full test run inside CodeBuild before the image is pushed; failing tests block the push.
- **Real-data checks**: spot-check headline analytics against an independent computation on the raw CSV (done once, recorded in `TESTING.md`).
- **Honesty section** in the README and `TESTING.md`: what ran locally, what ran in CodeBuild, what was deployed and destroyed (with dates), and what never ran (GitHub Actions, real OpenAI provider, anything else found).

## 7. Documentation

`README.md` (what it is, quick start local, run tests, AWS deploy summary, verification status, limits), `ARCHITECTURE.md` (layers, agents, verifier, why the choices), `DATA_SOURCES.md` (dataset, API flow, licence, quirks found, snapshot provenance), `TESTING.md`, `docs/DEPLOYMENT.md` (Terraform + k8s + CodeBuild steps, cost, teardown). Docs are written for a reviewer who has never seen the template; the template is credited as the origin of the architecture, not required reading.

## 8. Work plan (about 3 days, order of work)

1. Day 1: scaffold from the template; HDB ingestion, validation, snapshot; analytics engine and facts; REST API; backend tests green.
2. Day 2: explorer UI and insights page; Ask port (intent, plan, verifier fixes) on the offline model; frontend tests; single-image build.
3. Day 3: Terraform and k8s; CodeBuild run; (with go-ahead) apply, deploy, smoke test, destroy; docs; final self-review; hand over the repo link.

If time runs short, cut in this order: optional CronJob, OpenAI provider, performance test, insights polish. Do not cut: IaC, tests, README, teardown.

## 9. Left to the builder / decided later

- **Builder's call**: REST route names and response shapes; chart library details; which Terraform modules; node size after measurement; exact analytics definitions (documented in `DATA_SOURCES.md`/`ARCHITECTURE.md`); whether the correlation controls for flat type.
- **Arian decides at submission time** (default in brackets): (a) repo visibility and name: it must be a Git repo the reviewers can access; [private repo under `arianshi`, invite reviewers when their handles are known; public is the alternative, as with the template]. (b) Whether the deployed demo uses a real LLM key: [no, offline model only; the README shows how to add a key].
- **Arian decides at apply time**: the explicit go-ahead for `terraform apply`, after seeing the plan and a cost estimate.
- Date assumption: deadline about 2026-12-16; correct me if the brief says otherwise.
