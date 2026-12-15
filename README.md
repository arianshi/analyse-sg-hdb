# Analyse SG HDB

Explore HDB resale flat prices in Singapore, read cited insights about them, and ask questions in plain English.

**Live:** https://hdb.sgpolicyanalytics.com

- **Explorer:** filter the sales by town, flat type, model, storey, period and price. Headline numbers, five charts (each
  with a text summary and a table), and a sorted, paged transactions table with CSV export.
- **Insights:** computed, cited statements about the selection: growth, top and cheapest towns, biggest risers, lease and
  storey effects, unusual months, and the record sale.
- **Ask:** a question in plain English, answered in stages that you can watch. Every number in an answer is checked
  against the facts it cites before it is shown. It works with no API key.

The data is the HDB resale dataset on data.gov.sg (Singapore Open Data Licence v1.0). The page shows where the data came
from and when it was retrieved.

## Quick start

Needs JDK 21 or later (set `JAVA_HOME` if your default `java` is older), Node 20 or later, and curl.

```bash
make run            # builds the UI and the jar; serves the app on http://localhost:8080
make run-https      # the same on https://localhost:8443 with a self-signed certificate
make smoke          # checks a running server (BASE_URL=... to check another)
```

For development: `make backend` (API on :8080) and `make frontend` (UI on :3000) in two terminals.

The app starts from a committed snapshot of the data, so it runs with no network. With `APP_LIVE_DATA=true` (the default
in the cluster) it downloads the latest data from data.gov.sg and caches it for a day. If the download fails, the snapshot
is used and the page says so.

## Ask with Claude (optional)

Set `ANTHROPIC_API_KEY` to let Claude read questions and draft answers. Each draft is verified. A draft that fails is
rewritten once; if it still fails, the rule-based answer is shown instead, and the page says which was used. Without a key,
the rule-based pipeline answers and nothing leaves the app.

## Tests

```bash
make test           # backend: ./mvnw verify (288 tests, coverage gate 85 % line); frontend: npm test (99 tests)
```

[TESTING.md](TESTING.md) says what has been run, where, and what has not.

## Documentation

| Document | For |
|---|---|
| [docs/SYSTEM_DESIGN.md](docs/SYSTEM_DESIGN.md) | requirements, design decisions, failure modes |
| [ARCHITECTURE.md](ARCHITECTURE.md) | packages, data flow, the Ask pipeline |
| [docs/API.md](docs/API.md) | every endpoint and its parameters |
| [DATA_SOURCES.md](DATA_SOURCES.md) | the dataset, the download flow, cleaning and definitions |
| [TESTING.md](TESTING.md) | the test layers and what ran where |
| [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) | the AWS deployment, DNS, certificates, cost, teardown |

## Deployment

The app runs on AWS EKS and is served over HTTPS through a load balancer with a certificate for
`hdb.sgpolicyanalytics.com`. The image is built and tested on the cluster from the committed source.

The CloudFront front end is not in use yet: AWS has not verified the account for CloudFront. See
[docs/DEPLOYMENT.md](docs/DEPLOYMENT.md).

## Verification status

| Item | Status |
|---|---|
| Backend and frontend tests, lint, typecheck, build | passing locally and on the cluster |
| Local production jar and smoke test (HTTP and HTTPS) | passing |
| EKS deployment, public HTTPS address | live |
| GitHub Actions CI | never executed (the account is billing-locked) |
| Docker Compose | never executed (no Docker on the development machine) |
| Real Claude provider | not exercised with a live key; tests use a scripted model |

## Limits

- **One replica.** Ask runs are kept in the pod's memory.
- **No authentication.** Anyone can use the site. The data is public, so this is acceptable here, but it is not a design
  for private data.
- **The origin check is off** in production (see DEPLOYMENT.md). The certificate provides the encryption.
- **Certificate renewal** needs `amazon.com` in the domain's CAA records.
- **Data quality:** 319 exact duplicate rows are dropped; some may be genuine separate sales (see DATA_SOURCES.md).

## Credits

Architecture and the verified-numbers approach follow the author's policy-analytics take-home
(`policy-analytics-platform`).
