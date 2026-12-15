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

See the diagrams at the end of this document for the same picture in Mermaid.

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

## Diagrams

### 1. System context

```mermaid
flowchart LR
    user([Visitor's browser])
    dns[Vercel DNS<br/>sgpolicyanalytics.com]
    lb[AWS load balancer<br/>HTTPS 443 only, ACM certificate]
    app[analyse-sg-hdb pod<br/>Spring Boot + DuckDB + UI]
    dgov[(Data.gov.sg<br/>HDB resale dataset)]
    claude[(Anthropic API<br/>optional)]

    user -- "DNS lookup" --> dns
    user -- "HTTPS" --> lb
    lb -- "HTTP inside cluster" --> app
    app -- "download on startup, cached 24 h" --> dgov
    app -. "only if API key is set" .-> claude
```

### 2. Components inside the app

```mermaid
flowchart TB
    subgraph web [web: HTTP]
        ctl[Explorer, Insights, Ask, Admin controllers]
        filt[Filter argument resolver]
        err[Error mapping RFC 9457]
    end
    subgraph ask [ask: question answering]
        parser[Intent parser<br/>rules, or model checked against names]
        planner[Planner]
        pipe[Pipeline<br/>understand, plan, compute, draft, verify, publish]
        ver[Verifier]
        runs[Run store + SSE]
    end
    subgraph insights [insights]
        facts[Fact factory<br/>each fact carries its values]
    end
    subgraph analytics [analytics]
        sum[Summary]
        trend[Trend]
        rank[Ranking]
        dist[Distribution, lease, storey]
        tx[Transactions and CSV]
        stats[Statistics helpers]
    end
    subgraph data [data]
        repo[ResaleRepository<br/>all SQL]
        dsvc[DataService<br/>current dataset state]
        duck[(DuckDB file)]
    end
    subgraph ingest [ingest]
        client[Data.gov.sg client]
        cache[Disk cache 24 h]
        snap[Committed snapshot]
        clean[Cleaner and validator]
    end

    ctl --> filt
    ctl --> sum & trend & rank & dist & tx
    ctl --> facts
    ctl --> runs
    runs --> pipe
    pipe --> parser & planner & ver
    pipe --> facts
    facts --> sum & trend & rank & dist & tx
    sum & trend & rank & dist & tx --> repo
    facts --> repo
    repo --> duck
    dsvc --> repo
    dsvc --> client & cache & snap
    client --> clean
    cache --> clean
    snap --> clean
    clean --> dsvc
```

### 3. Startup: getting the data into the database

```mermaid
flowchart TD
    start([App starts]) --> live{app.live-data?}
    live -- false --> snapshot
    live -- true --> fresh{Cache entry<br/>under 24 h?}
    fresh -- yes --> cached[Read cache<br/>provenance: CACHE]
    fresh -- no --> download[Download from Data.gov.sg]
    download -- ok --> store[Write cache<br/>provenance: LIVE]
    download -- fails --> snapshot[Committed snapshot<br/>degraded = true, reason noted]
    store --> clean
    cached --> clean
    snapshot --> clean[Clean and validate<br/>drop duplicates, record every drop]
    clean --> check{Any valid sales?}
    check -- no --> fallback[Use snapshot instead]
    check -- yes --> load[Rebuild the resale table<br/>and swap it in one transaction]
    fallback --> load
    load --> state[Dataset state:<br/>provenance, data-quality report,<br/>latest complete month]
    state --> ready([Ready])
```

### 4. An Ask run, end to end

```mermaid
sequenceDiagram
    autonumber
    participant B as Browser
    participant API as Ask API
    participant R as Run (background thread)
    participant P as Pipeline
    participant F as Fact factory
    participant V as Verifier
    participant M as Claude (optional)

    B->>API: POST /api/ask {question}
    API->>R: start run on a virtual thread
    API-->>B: 202 {id}
    B->>API: GET /api/ask/{id}/events (SSE)
    API-->>B: replays events so far
    R->>P: run question
    P-->>R: stage understand
    alt model configured
        P->>M: read the question (JSON intent)
        M-->>P: intent
        Note over P: checked against the data's towns and flat types;<br/>unknown names fall back to the rule-based reading
    end
    P-->>R: stage plan
    P->>F: compute facts for the plan
    F-->>P: facts F1..Fn
    P-->>R: stage compute
    alt model configured
        P->>M: draft sentences that cite facts
        M-->>P: draft
        P->>V: verify draft
        alt fails
            P->>M: revise, with the problems listed
            M-->>P: revised draft
            P->>V: verify again
        end
    else offline
        P->>P: one sentence per fact
    end
    alt still failing
        P->>P: use the offline draft, add a warning
    end
    P->>V: verify final draft
    alt passes
        P-->>R: stage publish, status COMPLETED
    else fails
        P-->>R: status FAILED, nothing published
    end
    R-->>B: SSE stage events, then result
```

### 5. Deployment

```mermaid
flowchart LR
    dev[Developer's Mac<br/>git, Terraform, kubectl]
    gh[(GitHub<br/>arianshi/analyse-sg-hdb)]
    subgraph aws [AWS ap-southeast-1, account 566817817397]
        s3[(S3 source bucket)]
        ecr[(ECR repository)]
        subgraph eks [EKS cluster analyse-sg-hdb]
            subgraph build [namespace analyse-sg-hdb-build]
                tjob[Test Job<br/>all backend and frontend tests]
                kjob[Kaniko Job<br/>builds the image]
            end
            subgraph app [namespace analyse-sg-hdb]
                pod[App pod, 1 replica<br/>non-root, read-only filesystem]
                svc[Service: LoadBalancer<br/>443 to 8080]
            end
        end
        elb[Load balancer<br/>ACM certificate]
    end

    dev -- "git archive HEAD" --> s3
    dev -- "kubectl apply Jobs" --> tjob
    s3 --> tjob
    tjob -- "pass" --> kjob
    s3 --> kjob
    kjob -- "push digest" --> ecr
    dev -- "kubectl set image" --> pod
    ecr -- "pull digest" --> pod
    svc --> pod
    elb --> svc
    gh -. "source is pushed here" .- dev
```

### 6. A request, from the browser to the data

```mermaid
flowchart LR
    b([Browser]) -- "/api/summary?town=BISHAN" --> lb[Load balancer<br/>TLS ends here]
    lb --> ctl[ExplorerController]
    ctl --> res[FiltersArgumentResolver<br/>builds Filters, rejects bad input 400]
    res --> svc[SummaryService]
    svc --> repo[ResaleRepository<br/>SQL with named parameters]
    repo --> duck[(DuckDB)]
    duck --> repo --> svc
    svc -- "numbers, year-on-year only from complete months" --> ctl
    ctl -- "JSON" --> b
```
