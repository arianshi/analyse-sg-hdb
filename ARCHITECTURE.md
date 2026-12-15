# Architecture

## Shape

One Spring Boot service serves everything from one origin: the REST API, the Server-Sent Events for Ask, and the Next.js
pages exported as static files. An embedded DuckDB database holds the sales in one file under the runtime directory.

```
Data.gov.sg --poll-download--> ingest (cache, retry, snapshot fallback, provenance)
                                  |
                         clean and validate  --> data-quality report
                                  |
                       DuckDB (resale table, rebuilt beside the live one and swapped)
                                  |  ResaleRepository (all SQL)
                 analytics ---> insights (Facts, each cited) ---> Ask pipeline --> verifier
                                  |
        REST API, SSE, static pages (one origin, one process)
```

## Packages

Packages are by feature, and the dependency direction is enforced by ArchUnit (`ArchitectureTest`):

| Package | Responsibility | May use |
|---|---|---|
| `ingest` | Data.gov.sg client, disk cache, snapshot, cleaning, provenance | the root package only |
| `data` | DuckDB, the one repository, filters, dataset state, the service that loads it | `ingest` |
| `analytics` | summary, trend, ranking, distribution, lease and storey, paged transactions, statistics | `data`, `ingest` |
| `insights` | `Fact` records and the factory that computes each insight | `analytics`, `data` |
| `ask` | intent parser, planner, pipeline, verifier, optional Claude client, run store, SSE state | everything below it |
| `web` | controllers, the filter argument resolver, error mapping, CORS, the origin check | everything |

## Key decisions

- **DuckDB, embedded.** Analytical SQL (median, windows) without a database server. Tests run against the real engine.
  The database file lives in the runtime directory; the table is rebuilt and swapped in one transaction.
- **Every number is computed.** A fact stores each value its statement prints. The statement is built from those values,
  so a reader can check it, and the verifier can check any text that cites it.
- **Thin samples are never ranked or quoted.** A town or window below the minimum sample is left out of rankings and facts.
- **The partial month is excluded.** The latest month, while still in progress, is labelled and never used in a
  year-on-year change, a ranking or a fact.
- **Ask is a fixed pipeline, not an agent loop.** Its stages are visible, and verification is mandatory: nothing reaches
  the user without passing it. A model writes the text only when a key is configured; the offline template always works.
- **Ask runs live in memory.** Bounded to the most recent runs. This is why the deployment has one replica.
- **One image.** The UI is exported at build time and copied into the jar, so no separate web server is needed.

## Ask, stage by stage

1. **understand:** the intent parser (rule-based; or a model reading, checked against the data's names).
2. **plan:** one analysis per requested kind, over the years asked about, clipped to the complete months.
3. **compute:** the facts, numbered F1, F2, ...
4. **draft:** one sentence per fact (offline), or the model's draft, which cites the facts it uses.
5. **verify:** every number, year, town and direction word must match a fact the sentence cites.
6. **publish:** only verified text. A model draft that fails is rewritten once, then replaced by the offline draft, with a
   warning.

## Security

- Traffic to the app is HTTPS through CloudFront, and the origin rejects requests that did not come through it.
- The refresh endpoint is disabled unless a key is configured, and compares keys in constant time.
- Secrets come from the environment only. None is committed.
- The container runs as a non-root user with a read-only root filesystem and all capabilities dropped.
