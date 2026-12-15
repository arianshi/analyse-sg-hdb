# Analyse SG HDB

An explorer and question-answering app for HDB resale flat prices in Singapore, built on the data.gov.sg dataset.

- **Explorer:** filter the sales by town, flat type, model, storey, period and price. Headline numbers, five charts (each
  with a text summary and a table), and a sorted, paged transactions table with CSV export.
- **Insights:** computed, cited statements about the selection (growth, top and cheapest towns, biggest risers, lease and
  storey effects, unusual months, the record sale). Every number is worked out by the server and carries its period.
- **Ask:** a question in plain English, answered by a staged pipeline (understand, plan, compute, draft, verify,
  publish). The stages stream to the page. Every number in an answer is checked against the facts it cites before it is
  shown. It works with no API key; Claude can be enabled with one.

## Quick start

Needs JDK 21 or later, Node 20 or later, and curl.

```bash
make run            # builds the frontend and the jar, serves UI and API on http://localhost:8080
make run-https      # the same on https://localhost:8443 (self-signed certificate; the browser will warn)
make smoke          # checks a running server
```

If the default `java` on your PATH is older than 21, set `JAVA_HOME` to a newer JDK first.

For development, run `make backend` (API on :8080) and `make frontend` (UI on :3000) in two terminals.

The app runs with no network access: it loads the committed snapshot of the dataset. With `APP_LIVE_DATA=true` (the
default in the container) it downloads the latest data from data.gov.sg and caches it for a day, falling back to the
snapshot if the download fails. The fallback is always labelled on the page.

## Ask with Claude (optional)

Set `ANTHROPIC_API_KEY` in the environment. Claude then reads questions and drafts answers; each draft is verified, and
one failed draft is rewritten once before the rule-based answer is shown instead, marked as such. Without a key the
rule-based pipeline answers, and nothing is sent to any external service.

## Tests

```bash
make test           # backend: ./mvnw verify (288 tests, coverage gate 85 % line); frontend: npm test (99 tests)
```

See [TESTING.md](TESTING.md) for what is run where, including what has not run.

## Data

The dataset is "Resale flat prices based on registration date from Jan-2017 onwards" (HDB, data.gov.sg), licensed under
the Singapore Open Data Licence v1.0. See [DATA_SOURCES.md](DATA_SOURCES.md) for the download flow, the cleaning rules
and the definitions.

## Architecture

See [ARCHITECTURE.md](ARCHITECTURE.md). In short: one Spring Boot service (Java 21) with an embedded DuckDB database,
serving the REST API, the Ask event stream and the exported Next.js pages from one origin.

## Deployment

**Partly deployed.** The EKS cluster is running and serves the app (verified through its load balancer). It is not
public: the CloudFront distribution is blocked until AWS verifies the account. See
[docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) for the status, the next step and the teardown.

## Verification status

| Item | Status |
|---|---|
| Backend and frontend tests, lint, typecheck, build, locally | passing |
| Production jar run locally, smoke test | see TESTING.md |
| Tests and image build on the cluster | passed (test Job 4 min 29 s; image pushed to ECR) |
| EKS deployment | running; not public until CloudFront is available |
| GitHub Actions CI | never executed (the account is billing-locked) |
| Docker Compose | never executed (no Docker on the development machine) |
| Real Claude provider | never executed (tests use a scripted model) |

## Limits and next steps

- **One replica.** Ask runs are held in the pod's memory, so a second replica would not see another pod's runs. The fix
  is a shared store.
- **No authentication or custom domain.** Anyone who can reach the site can use it. The data is public, so this is a
  choice for a demo, not a production design.
- **TLS.** Browsers connect over HTTPS through CloudFront's default certificate, which allows TLS 1.0 and cannot be
  raised without a custom domain. The hop from CloudFront to the load balancer is plain HTTP inside AWS.
- **Terraform state** is local. An S3 backend with locking is the next step.
- **The data** includes exact duplicate rows (319 of 246,901), which are dropped. Some may be genuine separate sales;
  see DATA_SOURCES.md.

## Credits

The architecture and the verified-numbers approach follow the author's policy-analytics take-home (`policy-analytics-platform`).
