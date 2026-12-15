# API reference

Base URL: `https://hdb.sgpolicyanalytics.com` (production) or `http://localhost:8080` (local `make run`). Every response is
JSON, except the CSV download and the Ask event stream. Errors are RFC 9457 problems (`application/problem+json`): invalid
input is `400`, an unknown Ask run is `404`, a refused refresh is `403`, and a client over its rate limit gets `429` with a
`Retry-After` header.

The live, machine-readable description is at `/v3/api-docs` (OpenAPI) and `/swagger-ui.html` (Swagger UI).

## Rate limits

Each client address gets a token bucket: 60 requests a minute for the API, and 5 a minute for `POST /api/ask`. The
client address is the last `X-Forwarded-For` entry that the load balancer adds. Health probes are not limited.

## Filters

Every data endpoint takes the same query parameters. An empty selection means no restriction.

| Parameter | Meaning |
|---|---|
| `town` | a town name; repeat for several, e.g. `town=BISHAN&town=PUNGGOL` |
| `flatType` | e.g. `4 ROOM`; repeatable |
| `flatModel` | e.g. `NEW GENERATION`; repeatable |
| `storeyRange` | e.g. `01 TO 03`; repeatable |
| `from`, `to` | months, `yyyy-MM`, inclusive |
| `priceMin`, `priceMax` | resale price bounds in S$, whole numbers |

Names are matched whatever their case or spacing. A selection that matches nothing returns `200` with zeros, empty lists
and `null` values, never `NaN`.

## Explorer

| Method and path | Returns |
|---|---|
| `GET /api/meta` | the filter options, the months covered, the latest complete month, the partial-month flag, the data's provenance, and the data-quality report |
| `GET /api/summary` (filters) | transaction count, median price, median price per sqm, the year-on-year change, and the latest month |
| `GET /api/trend?metric=MEDIAN_PRICE\|MEDIAN_PSM\|COUNT&groupBy=NONE\|TOWN\|FLAT_TYPE&top=8` | monthly series, one per group when grouped (the top groups by sales) |
| `GET /api/towns/ranking?metric=MEDIAN_PRICE\|MEDIAN_PSM&windowMonths=12&compareYears=5` | towns ranked by the measure, with the change against the same months years earlier |
| `GET /api/distribution?bins=30` | price histogram, 1 to 100 bands of equal width |
| `GET /api/lease-effect?binYears=10` | median price per sqm by years of lease left, and the correlation with lease |
| `GET /api/storey-premium` (filters) | median price per sqm for each storey range |
| `GET /api/transactions?sort=month\|price\|psm\|area\|town\|lease&order=asc\|desc&page=1&size=50` | one page of sales, `size` 1 to 200 |
| `GET /api/transactions.csv` (filters) | every matching sale as a CSV download |

## Insights

| Method and path | Returns |
|---|---|
| `GET /api/insights` (filters) | the computed, cited statements for the selection; each has an `id`, a `statement`, its `values`, its `period`, its `sources` and any `caveats` |

## Ask

| Method and path | Returns |
|---|---|
| `POST /api/ask` with `{"question": "..."}` (3 to 300 characters) | `202` and `{"id": "..."}`; the run starts in the background |
| `GET /api/ask/{id}/events` | a Server-Sent Events stream: `stage` events as the run progresses, then one `result` event; a comment line `:heartbeat` keeps the connection open |
| `GET /api/ask/{id}` | the run's `status` (`RUNNING`, `COMPLETED`, `CANNOT_ANSWER`, `FAILED`), its `result` and all its `events` |
| `GET /api/ask/samples` | five sample questions |

Ask runs are kept in memory, for the most recent 100 runs.

## Admin

| Method and path | Returns |
|---|---|
| `POST /api/admin/refresh` with header `X-API-Key` | fetches the dataset again from Data.gov.sg and returns the new meta. Disabled (`403`) unless the server has a refresh key configured. |

## Health

| Path | Use |
|---|---|
| `/actuator/health/liveness` | the process is alive |
| `/actuator/health/readiness` | the data is loaded and the app can serve requests |

## Pages

`/`, `/insights` and `/ask` are the web pages; the API lives under `/api`.
