# Analyse SG HDB: design

Status: **revision 4 (as built: HTTPS on `hdb.sgpolicyanalytics.com` through a classic load balancer; CloudFront blocked by the account)** (2026-12-15). Revision 3a is kept below for history. Changes from here on follow the spec-driven steps in section 10. Revision 1 (FastAPI backend) was approved; revision 2 (Spring Boot backend) was approved; during the build Arian asked for all HTTP request and response data to be encrypted and chose the CloudFront default URL (section 5.6). New project, derived from `Projects/policy-analytics-platform` (the "template").

## 1. Intent

Arian has a take-home technical assessment (brief in `~/Downloads/test.png`; roughly a 3-day deadline, so about 2026-12-16, assuming the clock started today). The brief asks for a full-stack web app on a public data.gov.sg dataset, with:

1. a dataset selected and integrated,
2. a user-friendly interface to explore and interact with the data,
3. good frontend and backend design,
4. **Infrastructure as Code that defines the AWS infrastructure needed to deploy and operate the app**,
5. automated tests and technical documentation,
6. (optional) analysis of the dataset with meaningful insights or summaries.

Submission is a Git repository containing source, IaC, tests and a README with setup and run instructions. AWS deployment is **not required**, but the app **must run locally**. The reviewers are an engineer and a hiring manager; they judge design quality, IaC, tests and docs.

Arian chose: the template's architecture and its verified-numbers approach; **SG HDB resale flat prices** as the dataset; a **Spring Boot backend**; **AWS EKS** as the target.

## 2. Goals, non-goals, anti-goals

**Goals**
- G1. **Explorer**: filter HDB resale transactions (town, flat type, flat model, storey range, date range, price range) and see KPIs, price trends, town comparisons, distributions, a lease-vs-price view and a paginated, sortable, exportable transaction table.
- G2. **Insights** (requirement 6): a set of auto-computed findings (growth/CAGR, town rankings and rank changes, price-per-sqm, remaining-lease effect, storey premium, anomalous months, record transactions). Every number is computed by code and carries a citation to the dataset and filter used.
- G3. **Ask panel** (optional extra): natural-language questions ("which towns rose most since 2020?") answered by a staged pipeline (understand, plan, compute, draft, verify) whose steps stream to the UI. The report's numbers are verified against computed facts before display. Works with **no API key** on a rule-based offline model; Claude is optional.
- G4. **Runs locally with no keys and no Docker** (`./mvnw spring-boot:run` plus `npm run dev`), including when Data.gov.sg rate-limits (HTTP 429), using a real committed snapshot.
- G5. **AWS EKS IaC** (Terraform) plus Kubernetes manifests, validated offline, then **actually applied once, verified, and destroyed** (section 5.5).
- G6. Automated tests at every layer, and documentation a stranger can follow.
- G7. **Encryption in transit**: on AWS, browsers reach the app only over HTTPS (CloudFront); the app's own outbound calls use HTTPS only; locally, HTTPS is available with a self-signed certificate (section 5.6).

**Non-goals**
- No other datasets (SingStat, income, rental, mock Excel). One dataset, done well.
- No auth, user accounts, custom domain, autoscaling or multi-region. The data is public; the README lists these as next steps.
- No production-readiness claim. No persistent multi-user state beyond the single-pod Ask runs.
- No price prediction or "is this flat a good buy" advice.
- No generic agent framework: the template's ReAct loop is not ported (see section 4).

**Anti-goals** (failure even if it technically works)
- Any number in a report, insight or chart that was not computed from the data.
- Claiming something works that was never executed (Docker images, GitHub Actions, the real Claude provider, `terraform apply`). The docs say exactly what was and was not run.
- Leaving AWS resources running after verification, or touching the existing `workflow-tracker` cluster.
- Committing secrets, state files, or anything from `~/Downloads/test.pdf` (unrelated personal documents).

## 3. Constraints

- **Dataset**: Data.gov.sg "Resale flat prices based on registration date from Jan-2017 onwards", id `d_8b84c4ee58e3cfc0ece0d773c8ca6abc`, managed by HDB, Singapore Open Data Licence (keep attribution in citations). Verified 2026-12-13: public, no key, 246,901 rows, coverage 2017-01 to 2026-12, last updated 2026-12-13, 11 columns (`month, town, flat_type, block, street_name, storey_range, floor_area_sqm, flat_model, lease_commence_date, remaining_lease, resale_price`), about 24 MB as CSV. Download flow (as in the template): `GET https://api-open.data.gov.sg/v1/public/api/datasets/{id}/poll-download` returns a short-lived URL to the CSV. The API returns HTTP 429 under load. The latest month (2026-12) is **partial** while the month is in progress.
- **Java tooling on this Mac** (checked 2026-12-13): default `java` is JDK 17.0.1; Homebrew has OpenJDK 25.0.2 and OpenJDK 17.0.17; Maven 3.9.12; no Gradle. start.spring.io lists Spring Boot **4.2.0** as the current release, with Java 17, 21, 25 and 27.
- **No Docker daemon on this Mac** (Arian's rule: builds and infra-dependent tests run in the cloud, see memory `build-in-cloud-not-local`). Image builds and the full test run happen **on the EKS cluster itself** (a test Job, then a Kaniko Job), because every AWS CodeBuild concurrency quota in this account is 0 (checked 2026-12-14; the 2026-10-29 increase request was closed without change), and the sibling project `workflow-tracker` hit the same wall and solved it the same way. `./mvnw verify` and `npm test` also run locally because nothing in them needs Docker.
- **AWS**: account `566817817397`, region `ap-southeast-1`, credentials work. A cluster `workflow-tracker` (EKS, created 2026-10-29) already exists and bills; **this project must not modify or reuse it**, and all new resources are prefixed `analyse-sg-hdb` and tagged.
- `terraform apply` costs money: **never run without Arian's explicit go-ahead at that moment**. Expect roughly US$0.25/hour while a cluster of this shape exists (figure from the `workflow-tracker` docs; re-estimate before applying).
- GitHub Actions cannot run (account billing lock, 2026-11-06). A workflow file is still included, labelled unexecuted.
- Creating or pushing a GitHub repo is a publish: ask first (see section 9).

## 4. Approaches considered

**Scope (picked by Arian: C).** A: agentic Q&A only. B: explorer dashboard only. **C: explorer as the core, Ask panel as an add-on over the same analytics engine.**

**AWS shape (picked by Arian: EKS).** Alternatives were ECS Fargate, serverless (Lambda + CloudFront) and a single EC2/App Runner.

**Deployment depth (picked by Arian: option 2).** Real deploy on a fresh cluster from this repo's Terraform, verify, then destroy. Alternatives: IaC only; deploy onto the existing cluster.

**HTTPS (picked by Arian: CloudFront default URL).** Alternatives were a domain Arian owns with an ACM certificate (end-to-end trusted TLS, but needs DNS records at his provider), a self-signed certificate (encrypted end to end, browser warnings) and encrypting payloads inside the app (rejected: the browser must hold the key, so it adds nothing over TLS). Accepted trade-off: the CloudFront-to-load-balancer leg is plain HTTP inside AWS.

**Backend stack (picked by Arian: Spring Boot).** Consequence: none of the template's Python backend code carries over. What carries over is its design (layers, provenance, data-quality log, verified numbers), its frontend, its test cases as behaviour specs, and its documentation structure.

**Data engine (my call: embedded DuckDB through Spring `JdbcClient`).**
- *DuckDB, embedded, file in the runtime dir.* SQL with `median`, quantiles and window functions does the aggregations; it reads the gzipped CSV directly; no server, so `./mvnw spring-boot:run` works on any machine with a JDK, and tests run against the real engine. **Chosen.**
- *PostgreSQL + JPA + Flyway* (the "canonical" Spring stack). Needs a database server locally, so Docker or a local install, which conflicts with "must run locally" being easy for reviewers and with Arian's no-local-databases rule. JPA also fits aggregate analytics poorly.
- *H2.* Embedded and Spring-native, but weak for analytics (median and percentiles are limited, slower scans).
- *Plain in-memory Java collections.* Simplest, but every aggregation becomes hand-written stream code, and there is no data layer to show.

**Ask panel shape (my call: fixed staged pipeline).** The template's generic ReAct agent loop (`agents/base.py`) is about 1.5k lines of Python with policies per agent; porting it to Java would eat a day. A fixed pipeline (understand → plan → compute → draft → verify → publish) gives the same visible behaviour (streamed steps, verified report) with far less code, and makes verification a **mandatory stage**, which removes the template's "unverified draft published when the model skips verification" bug by construction.

**Workload layout on EKS (my call).** One image (Spring Boot serves the API, the event stream and the static Next.js export on one origin), one Deployment, one LoadBalancer Service. Rejected: separate API and UI deployments behind an ALB Ingress (more Terraform and IAM, CORS, more to break in 3 days).

## 5. Design

### 5.1 Stack

- **Backend**: Java 21 (LTS; built locally with Homebrew OpenJDK 25 using `--release 21`), Spring Boot 4.2.0, Maven with the Maven wrapper (`./mvnw`), generated from start.spring.io. Starters: web (Spring MVC), validation, actuator, jdbc; plus DuckDB JDBC, a CSV parser, and the official Anthropic Java SDK (optional provider). Records for DTOs; RFC 9457 `ProblemDetail` for errors; `@ConfigurationProperties` for settings; OpenAPI/Swagger UI via springdoc if a Boot 4.2-compatible release exists (otherwise a hand-written `docs/API.md`).
- **Frontend**: Next.js 16, React 19, TypeScript, Recharts, Vitest + Testing Library (the template's toolchain). Built as a static export and served by Spring Boot in the image; `npm run dev` against `localhost:8080` for development.
- **Package root**: `io.github.arianshi.hdb`, packaged by feature, not by layer:

| Package | Responsibility |
|---|---|
| `ingest` | Data.gov.sg client (poll-download, retry with `Retry-After`, 24 h disk cache), snapshot loader, provenance, cleaning and validation, data-quality report |
| `data` | DuckDB schema, `ResaleRepository` (all SQL lives here), atomic table swap on refresh |
| `analytics` | `Filters`, summary, trend, ranking, distribution, lease and storey effects, transactions paging/CSV export, small stats helpers (CAGR, regression, correlation, robust z-scores) |
| `insights` | `Fact` model (value, unit, definition, scope, period, source, caveats) and the insight builder |
| `ask` | intent parser (rule-based, optional LLM), planner, pipeline, `LlmClient` (offline + Anthropic), report composer, **verifier**, in-memory run store, SSE streaming |
| `web` | REST controllers, request/response records, `ProblemDetail` advice, CORS for dev, static UI routing |

### 5.2 Layers and data flow

```
Data.gov.sg ──poll-download──▶ ingest (retry/cache/snapshot fallback, provenance)
                                   │
                           clean + validate  ──▶ data-quality report
                                   │
                    DuckDB file (resale table; built at start, swapped on refresh)
                                   │  ResaleRepository (SQL)
                     analytics services ──▶ insights (Facts, cited)
                          │                         │
           REST: explorer, insights          Ask pipeline ─▶ draft ─▶ verifier ─▶ report
                          └──────── Spring Boot (one origin) ───────┘
                           REST + SSE + static Next.js export (classpath:/static)
```

- **Ingestion.** `app.live-data=false` uses the committed snapshot only (default for tests and offline). Otherwise: disk cache (24 h TTL), then live fetch, falling back to the snapshot and marking the data "degraded". Provenance (`live | cache | snapshot`, URL, retrieved-at, SHA-256, licence) flows into every citation. The snapshot is a **real past download** (`hdb_resale_2017-onwards.csv.gz` + `manifest.json`, packaged on the classpath, path overridable), never fabricated.
- **Cleaning.** Validate types and ranges (price > 0, plausible floor area, parseable month, storey range, lease dates); drop and **log** invalid rows and exact duplicates; derive `year`, `price_per_sqm`, `storey_mid`, `remaining_lease_months`, `flat_age`. Handle format drift in `remaining_lease` and label variants as discovered at ingestion time, recorded in `DATA_SOURCES.md` (not assumed here).
- **Storage.** One DuckDB file in `app.runtime-dir` (an `emptyDir` on EKS). Built from the snapshot or live data at startup (seconds for ~247k rows); a refresh loads into a new table and swaps it atomically. **Verify first**: pooled JDBC connections to the same file must share one database instance (the first data task includes this check; fall back to a single shared connection if not).
- **Analytics.** Monthly median price and $/sqm (overall, by town, by flat type), YoY and CAGR over complete periods, town ranking and rank change between windows with a **minimum sample size** (default 30 sales per town per window), lease-bin and storey-bin $/sqm, correlation of $/sqm with remaining lease, month-level anomalies (robust z-score of month-on-month change in median $/sqm), top transactions. The partial latest month is shown, flagged, and excluded from YoY/CAGR and insights.
- **Explorer API (shape indicative).** `GET /api/meta` (filter options, date bounds, provenance, data-quality summary, partial-month flag), `/api/summary`, `/api/trend`, `/api/towns/ranking`, `/api/distribution`, `/api/lease-effect`, `/api/storey-premium`, `/api/transactions` (paging, sort), `/api/transactions.csv` (streamed), `/api/insights`; `POST /api/admin/refresh` (needs an API key; disabled when no key is set). All filters are query parameters. Invalid input returns 400 `ProblemDetail`; filters that match nothing return 200 with zero counts.
- **Ask flow.** `POST /api/ask` returns a run id; `GET /api/ask/{id}/events` streams **Server-Sent Events** (stage, message, data), with a heartbeat every 15 s (the AWS load balancer's default idle timeout is 60 s); `GET /api/ask/{id}` returns the final result. Stages: understand (rule-based parser; Claude returns JSON validated against the same schema when a key is set, falling back to the parser), plan (choose analyses from the intent), compute (analytics services → facts), draft (Claude, or the rule-based template), **verify** (every number, year, town, citation and **direction word** checked against the facts: "rose 6.8%" must not pass a −6.8% fact), revise once, otherwise publish the rule-based draft (also verified). Unanswerable questions (unknown town, years outside the data, not about HDB resale) end in a "cannot answer" result with a reason and no numbers.
- **Ask runs are pod-local** (bounded in-memory store). Hence the Deployment runs **one replica**; this is documented as a known scaling limit with the fix (a shared store such as Postgres or Redis).
- **LLM providers**: offline (default, deterministic) and Anthropic (optional, via `ANTHROPIC_API_KEY`). The UI shows which one answered and the token counts. Model id and request parameters are set from the claude-api reference at implementation time.

### 5.3 UI (text sketch)

```
┌ Analyse SG HDB ──────────── Explorer | Insights | Ask ─── data: live/snapshot ┐
│ Filters            │ KPIs:  Transactions │ Median price │ Median $/sqm │ YoY  │
│ Town  [multi]      │ ┌ Median price over time (by town/flat type) ─────────┐  │
│ Flat type [multi]  │ │  line chart, brush to zoom, group-by selector       │  │
│ Flat model         │ └──────────────────────────────────────────────────────┘ │
│ Storey range       │ ┌ Town ranking (bar) ┐ ┌ Price distribution (histogram)┐ │
│ Dates  [2017→2026] │ └─────────────────────┘ └──────────────────────────────┘ │
│ Price  [min–max]   │ ┌ $/sqm vs remaining lease (bins) ────────────────────┐  │
│ [Reset] [Export]   │ └──────────────────────────────────────────────────────┘ │
│                    │ Transactions table: sortable, paged, CSV export          │
└────────────────────┴──────────────────────────────────────────────────────────┘
```
Insights page: ranked cards, each with its computed number, definition and citation. Ask page: question box with sample questions, live stage stream, then report, supporting charts, data-quality notes, verification result, provider and tokens. Styling follows the template. Responsive down to phone width; keyboard-accessible controls; charts have text alternatives (summary line plus table). Static export routes (`/insights`, `/ask`) are mapped explicitly in Spring so deep links and refreshes work. (My calls.)

### 5.4 Repository layout

```
analyse-sg-hdb/
├─ README.md  ARCHITECTURE.md  TESTING.md  DATA_SOURCES.md  Makefile
├─ backend/        Spring Boot (Maven): pom.xml, mvnw, src/main/java/io/github/arianshi/hdb/…, src/main/resources (application.yml, snapshot), src/test/…
├─ frontend/       Next.js 16 app, Vitest tests
├─ Dockerfile      multi-stage: Node (UI export) → JDK (./mvnw package) → JRE 21 runtime (glibc base, non-root)
├─ docker-compose.yml   for reviewers who have Docker (written; the image is built and verified on the cluster)
├─ infra/terraform/     AWS: VPC, EKS, ECR, S3 source bucket, IAM (IRSA builder role), CloudFront, outputs
├─ deploy/k8s/     namespace, config, Deployment, Service · build/ (in-cluster test and image Jobs) · build-in-cluster.sh
├─ docs/           DEPLOYMENT.md, API.md (if no Swagger UI), design spec, plan
└─ .github/workflows/ci.yml   (written, never executed: billing lock)
```

### 5.5 AWS / EKS

- **Terraform** (`infra/terraform`, local state, git-ignored; S3 backend noted as a next step): VPC with public and private subnets and **one** NAT gateway (cost), EKS cluster plus managed node group, ECR repository (force-delete so teardown works), an S3 source bucket (force-destroy) that receives the archived `HEAD`, an IRSA role for the in-cluster image builder (no CodeBuild: every CodeBuild concurrency quota in this account is 0), IAM roles, CloudWatch logs. Community modules (`terraform-aws-modules`) for VPC and EKS unless raw resources prove clearer. Everything tagged `project=analyse-sg-hdb`.
- **Kubernetes** (`deploy/k8s`, applied with `kubectl`, so Terraform stays AWS-only): Namespace; ConfigMap (`APP_LIVE_DATA`, runtime dir, JVM options such as `-XX:MaxRAMPercentage=75`); Secret created out of band, never committed (refresh API key, optional `ANTHROPIC_API_KEY`); Deployment, 1 replica, Actuator liveness and readiness probes (`/actuator/health/liveness`, `/actuator/health/readiness`), resource requests and limits (start at 1 GiB, measured), non-root, read-only root filesystem with an `emptyDir` for the runtime dir; Service type LoadBalancer.
- **Node sizing**: measure memory in the in-cluster test Job or a local run, then choose (default t3.medium; variable). Cluster version: newest EKS-supported at apply time.
- **Build flow**: `deploy/build-in-cluster.sh` archives `HEAD` → S3 → a test Job on the cluster (`./mvnw verify` with the coverage gate; frontend lint, typecheck and tests) → a Kaniko Job (image build and push to ECR, with a unique tag per run because ECR tags are immutable) → digest printed → `kubectl set image` to that digest. A failing test stops the build before anything is pushed.
- **Deploy-verify-destroy** (Arian's choice 2): validate and plan first (free); **ask Arian for the go-ahead with a fresh cost estimate**; apply; build the image; deploy; smoke-test through the load balancer (health, summary, one Ask run with its event stream); record outcomes in `docs/DEPLOYMENT.md` with the date; delete the Service first so the load balancer is released, then `terraform destroy`; check for leftovers (load balancers, ENIs, EBS volumes, ECR, log groups, S3) and confirm nothing named `analyse-sg-hdb` remains. Teardown is part of done.
- **Quota check before apply** (VPC, Elastic IP and NAT limits), since two NAT gateways already exist in the region.
- **CloudFront** in front of the load balancer (section 5.6). The load balancer is created by the Kubernetes Service, so its hostname exists only after the app is deployed: Terraform applies twice — first without the distribution (`origin_domain_name` empty), then with `origin_domain_name` set to the load balancer hostname. Teardown destroys the distribution with everything else.

### 5.6 Encryption in transit

- **Browser → CloudFront**: HTTPS with CloudFront's default `*.cloudfront.net` certificate; HTTP is redirected to HTTPS; the managed security-headers response policy adds HSTS. Caching is disabled (managed `CachingDisabled`), and the managed `AllViewerExceptHostHeader` origin request policy forwards query strings and headers, so filters, POSTs and the event stream behave as they do locally. All HTTP methods are allowed. The origin read timeout is 60 s; the Ask stream's 15 s heartbeat keeps it open.
- **CloudFront → load balancer → pod**: plain HTTP inside AWS (accepted trade-off). To stop anyone using the load balancer directly, CloudFront adds a secret `X-Origin-Verify` header (a Terraform `random_password`, also stored in the Kubernetes Secret), and the app rejects every request without the matching header with 403, except `/actuator/health/**` (the kubelet's probes). The check is off when `app.security.origin-secret` is blank (local runs, tests).
- **App → Data.gov.sg**: HTTPS only; a non-HTTPS base or download URL is refused (treated like any failed fetch, so the snapshot is used).
- **Local**: `make run-https` serves the app on `https://localhost:8443` with a self-signed certificate generated on first use (browser warning expected); `make run` stays plain HTTP on 8080.

## 6. Testing and verification

- **Backend** (`./mvnw verify`, offline, no Docker): JUnit 5 + AssertJ. Unit tests for cleaning and validation (injected defects), stats helpers, each analytics service against a small hand-computed fixture, the insight builder, the intent parser, the planner and the **verifier** (including direction words and unknown towns); `ResaleRepository` against real DuckDB; Data.gov.sg client with `MockRestServiceServer` (poll flow, 429 with `Retry-After`, bad bodies, fallback to snapshot); MockMvc tests for every endpoint, including errors, empty results and SSE; an end-to-end Ask run on the offline model; a real-snapshot test (load + headline numbers within expected ranges); a light performance check (filtered queries over the full snapshot within a time budget). JaCoCo gate: **≥ 85 % line coverage** (my call: Java records and configuration make 90 % cost time better spent on behaviour tests).
- **Frontend** (Vitest + Testing Library): filter state and query building, chart data mapping, table paging/sort, the SSE stream hook, error and empty states.
- **Infrastructure**: `terraform fmt -check` and `validate`, a `plan` against the real account (read-only), and manifest checks (kubeconform if installable, otherwise `kubectl apply --dry-run=client`).
- **Encryption**: tests for the origin-header filter (403 without the header, 200 with it, health probes exempt, off when the secret is blank) and for the client refusing non-HTTPS URLs; on the deployed stack, the smoke test runs over `https://<id>.cloudfront.net`, `http://` is shown to redirect, and the load balancer's own hostname returns 403.
- **Cloud**: the full backend and frontend tests run in an in-cluster Job before the image is built; failing tests block the push.
- **Real-data checks**: spot-check headline analytics against an independent computation on the raw CSV (done once, recorded in `TESTING.md`).
- **Honesty section** in the README and `TESTING.md`: what ran locally, what ran in the cluster's test Job, what was deployed and destroyed (with dates), and what never ran (GitHub Actions, the real Claude provider unless a key is used, anything else found).

## 7. Documentation

`README.md` (what it is, quick start local, run tests, AWS deploy summary, verification status, limits), `ARCHITECTURE.md` (packages, data flow, Ask pipeline, verifier, why DuckDB and why one image), `DATA_SOURCES.md` (dataset, API flow, licence, quirks found, snapshot provenance), `TESTING.md`, `docs/DEPLOYMENT.md` (Terraform + k8s + in-cluster build steps, cost, teardown). Written for a reviewer who has never seen the template; the template is credited as the origin of the design, not required reading.

## 8. Work plan (about 3 days, order of work)

1. Day 1: Spring Boot skeleton; ingestion, cleaning, snapshot; DuckDB repository; analytics services; explorer REST API; backend tests green.
2. Day 2: insights; Ask pipeline with the verifier on the offline model; explorer and insights UI; frontend tests.
3. Day 3: Ask UI; single image; Terraform and k8s; in-cluster build; (with go-ahead) apply, deploy, smoke test, destroy; docs; final self-review; hand over the repo link.

If time runs short, cut in this order: Swagger UI, the Anthropic provider (offline only), storey premium, the revise-once step, performance test, insights polish. Do not cut: IaC, tests, README, teardown, the verifier.

## 9. Left to the builder / decided later

- **Builder's call**: REST route names and response shapes; CSV parser library; which Terraform modules; node size after measurement; exact analytics definitions (documented in `DATA_SOURCES.md`/`ARCHITECTURE.md`); whether the lease correlation controls for flat type; springdoc availability.
- **Arian decides at submission time** (default in brackets): (a) repo visibility and name: it must be a Git repo the reviewers can access [private repo under `arianshi`, invite reviewers when their handles are known; public is the alternative, as with the template]. (b) Whether the deployed demo uses a real Claude key [no, offline model only; the README shows how to add one].
- **Arian decides at apply time**: the explicit go-ahead for `terraform apply`, after seeing the plan and a cost estimate.
- Date assumption: deadline about 2026-12-16; correct me if the brief says otherwise.

## 10. Revision 4: as built, and the rule for changes

Revision 4 records what is running on 2026-12-15, the decisions made since revision 3a, and the process for every later change.

### 10.1 Decisions since revision 3a

| # | Decision | Why | Where it lives now |
|---|---|---|---|
| D1 | CloudFront is not used. The account is not verified for CloudFront (`AccessDenied`). | AWS account block; only AWS Support can lift it | DEPLOYMENT.md, Terraform `cdn.tf` (second stage, not applied) |
| D2 | The app is public through a classic load balancer on port 443 only. TLS uses an ACM certificate for `hdb.sgpolicyanalytics.com`. There is no port 80 listener. | The user asked for a public HTTPS URL on their own domain | `deploy/k8s/service.yaml` |
| D3 | The origin check (`X-Origin-Verify`) is off in production (`APP_SECURITY_ORIGIN_SECRET` empty). The code path stays, and is covered by tests. | Without CloudFront nothing can send the header; the user approved turning it off | DEPLOYMENT.md, SYSTEM_DESIGN.md security section |
| D4 | DNS stays on Vercel. The domain's zone was emptied and restored on 2026-12-15; the cause is unknown. | The domain is hosted by Vercel | DEPLOYMENT.md "DNS" and "Earlier issue" |
| D5 | The `hdb` subdomain has no CAA record. Certificate renewal will need `amazon.com` in the root CAA records. | A CNAME cannot share a name with a CAA record; the user chose to delete them | DEPLOYMENT.md "Certificate renewal" (open: decision needed) |
| D6 | The Ask panel is one centred column. The Explorer and Insights columns size to their content, not to the widest child, so the page has no sideways scroll. | Layout bugs reported by the user on a phone and on desktop | `frontend/src/app/globals.css` |
| D8 | API rate limit, one token bucket per client address. Data endpoints: 60 requests a minute, bursts of 60. `POST /api/ask`: 5 a minute, bursts of 5. Over the limit: `429` with `Retry-After` and an RFC 9457 problem. The client address is the last `X-Forwarded-For` entry (the one the load balancer appends), otherwise the remote address. Health probes are exempt. Idle buckets are dropped, so memory stays bounded. Status: built (2026-12-15, commit on this branch; see the plan). | Abuse protection for a public endpoint that runs the Ask pipeline, which is the expensive path | `docs/superpowers/plans/2026-12-15-rate-limit.md` (once written) |
| D7 | Architecture diagrams (context, components, startup, Ask run, deployment, request path) are in SYSTEM_DESIGN.md. | Requested | `docs/SYSTEM_DESIGN.md` |

Open items from these decisions: renewal CAA (D5) and duplicate root DNS rows on Vercel (D4). Both need the user's decision.

### 10.2 The rule for every later change

1. **Spec first.** Add the change to this document as a numbered decision (section 10.1 for now, or a new revision), with the reason and what it replaces. Nothing is built before the spec says what is wanted.
2. **Plan.** Write the tasks that deliver the spec change, each with the tests to write first, in `docs/superpowers/plans/`.
3. **Build and check.** Test first; then `make test`; then the cluster build; then the live check.
4. **Record.** Mark the decision as built in this section with the commit, and update DEPLOYMENT.md, TESTING.md and the README where the change affects them.

Exceptions need the user's go-ahead first: anything that changes security controls, DNS, AWS account settings, or costs money.

