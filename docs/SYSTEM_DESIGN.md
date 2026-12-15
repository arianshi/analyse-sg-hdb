# System design

## Goal

Let anyone explore HDB resale flat prices, read cited insights about them, and ask questions in plain English, with every
number in every answer traceable to the data. The data is public, so the system optimises for correctness and
transparency rather than access control.

## Requirements

| Requirement | How it is met |
|---|---|
| Explore the data with filters | filter panel, KPIs, five charts, paged transactions table, CSV export |
| Insights that are true | every insight is computed from the data and carries its period and source; thin samples and the partial month are excluded |
| Ask questions in plain English | staged pipeline: understand, plan, compute, draft, verify, publish |
| Answers that match the data | a mandatory verifier checks every number, year, town and direction word against the facts a sentence cites |
| Works with no API key | the offline rule-based path is the default; Claude is optional |
| Runs locally with no Docker | `make run` builds one jar with the UI inside |
| Deployable on AWS | EKS, load balancer with a certificate, built and tested on the cluster |
| Honest about the data's limits | data-quality report, licence and retrieval time shown on every page |

## Context

```
   browser
      |  HTTPS (hdb.sgpolicyanalytics.com, DNS on Vercel)
      v
   AWS load balancer (TLS, ACM certificate)            port 443 only
      |  HTTP inside the cluster
      v
   analyse-sg-hdb pod (Spring Boot: API, Ask stream, pages)
      |
      +-- DuckDB file (sales, in the pod's runtime directory)
      |
      +-- Data.gov.sg (download on start, then daily cache; snapshot fallback)
      |
      +-- Anthropic API (only when a key is configured)
```

## Containers and components

One Spring Boot process, one container image. Packages, with their dependency rules enforced by ArchUnit:

- `ingest`: fetches the dataset and cleans it.
- `data`: the DuckDB database and the only SQL.
- `analytics`: summary, trend, ranking, distribution, lease, storey, transactions.
- `insights`: facts and the insight set.
- `ask`: intent parsing, planning, the pipeline, verification, the optional Claude client, runs and streams.
- `web`: controllers, error mapping, CORS and the front door checks.

The UI is a Next.js app exported to static files at build time and copied into the jar. It is not a separate server.

## Data flow

1. **Startup:** the dataset is read from the daily cache if fresh, otherwise downloaded from Data.gov.sg, otherwise taken
   from the committed snapshot (marked degraded). It is cleaned, loaded into DuckDB, and described in a dataset state.
2. **Explore:** the browser sends the filters; the analytics run SQL in DuckDB and return numbers. The page never does
   arithmetic on the data itself.
3. **Insights:** each insight is a fact computed from DuckDB, with the values it states stored alongside.
4. **Ask:** a question starts a run on a background thread. The run's stages stream to the browser. The answer is one
   sentence per computed fact (or a model's draft, checked and possibly rewritten), and it is published only if it
   passes the verifier.

## Key decisions and why

- **DuckDB, embedded.** The data is about a quarter of a million rows and the queries are analytical (medians, windows).
  An embedded engine needs no database server and runs the same in tests and in production.
- **One process, one origin.** Fewer moving parts, no CORS in production, and one image to build and scan.
- **Facts, not free text.** An insight is a computed fact with its values. A sentence can only cite facts, so a wrong
  number is a verifier failure, not a silent error.
- **Verification is mandatory.** A model may write the answer, but nothing reaches the reader without passing the
  verifier. A failed model draft is rewritten once, then replaced by the offline draft, and the reader is told.
- **Thin samples are never ranked.** A town or window below the minimum sample (30 sales by default) is left out of
  rankings and facts.
- **The partial month is excluded.** The latest month is labelled and not used in comparisons.
- **Build and test on the cluster.** The developer machine has no Docker; the image is built by Kaniko on EKS, after the
  full test suite passes on the same commit.

## Security

- Traffic is encrypted to the load balancer, which holds a certificate for `hdb.sgpolicyanalytics.com`. The load balancer
  listens on port 443 only.
- The data is public open data, so the app has no user accounts or sessions.
- The admin refresh needs a key, compared in constant time, and is off unless configured.
- The container runs as a non-root user with a read-only filesystem and no extra capabilities.
- The origin check (`X-Origin-Verify`) exists for a CloudFront front end. It is **off** in production, because there is no
  CloudFront yet. Turning it on again needs a front end that sends the header.
- Secrets live in the cluster secret store (Kubernetes secret) and in the local Terraform state, which is git-ignored.

## Scaling and limits

- **One replica.** Ask runs are held in the pod's memory, so a second replica could not see another pod's runs. The fix is
  a shared store for runs.
- **In-memory run store** is bounded to 100 runs.
- **Data refresh** is manual, through the admin endpoint. Startup takes a few minutes while the database is built.
- **No authentication**, which is acceptable for public data but not for private data.
- **Certificate renewal** needs `amazon.com` allowed in the domain's CAA records; see DEPLOYMENT.md.

## Failure modes

| Failure | What happens |
|---|---|
| Data.gov.sg is down at startup | the committed snapshot is used and the page says so |
| The Claude API is down or returns a bad answer | the rule-based answer is published, with a warning |
| A model draft fails verification twice | the rule-based draft is published, with a warning |
| The pod restarts | Ask runs in progress are lost; the data reloads from cache or snapshot |
| The load balancer's certificate expires | HTTPS fails; renewal needs the CAA record in place |
