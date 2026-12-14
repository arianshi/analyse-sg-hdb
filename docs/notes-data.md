# Data notes (scratch)

Findings about the real dataset and the download flow, collected while building the ingest package. Task 13 appends its
spot-check numbers here; Task 20 folds everything into `DATA_SOURCES.md` and `TESTING.md` and deletes this file.

Dataset `d_8b84c4ee58e3cfc0ece0d773c8ca6abc`, "Resale flat prices based on registration date from Jan-2017 onwards",
Singapore Open Data Licence v1.0. Snapshot downloaded 2026-12-13T16:03:37Z (2026-12-14 00:03 in Singapore).

## The download flow, as observed

- `GET https://api-open.data.gov.sg/v1/public/api/datasets/{id}/poll-download` needs no key. It answers **HTTP 201**,
  not 200, with `application/json; charset=utf-8`, in about 0.3 s, through Cloudflare. Any 2xx must count as success.
- Body: `{"code":0,"data":{"status":"DOWNLOAD_SUCCESS","url":"<signed S3 URL>"},"errorMsg":""}` (the reply saved in
  Task 2, and what the refresher received). A `DOWNLOAD_PENDING` reply was never observed; its handling comes from the
  brief and is tested against fakes only.
- The signed URL points at S3 (`s3.ap-southeast-1.amazonaws.com/table-downloads-ingest.data.gov.sg/<id>/<hash>.csv`) and
  carries about 1.6 KB of `X-Amz-*` query. It is short-lived and carries a signature, so the code never stores or logs
  it: provenance and the manifest cite the stable poll-download URL, and error messages cut the query.
- The file is plain CSV: 24,428,198 bytes, 3,093,928 bytes gzipped (12.7 %). Two downloads hours apart (Task 2 and
  Task 3) had exactly the same size and row count.
- HTTP 429 and `Retry-After` were **not** seen. The 429, 5xx, I/O error, pending and non-zero `code` paths are tested
  against `MockRestServiceServer` only; the real flow ran end to end once, through `SnapshotRefresher`.
- The client only speaks https (Arian's rule): an `http` base URL or an `http` download URL is refused with `SCHEMA`
  before any request is made.

## What the file looks like

| Property | Finding |
|---|---|
| Framing | UTF-8, ASCII only, no BOM, no CR, no quoted fields, every line has exactly 11 fields (so `cut -d,` is safe) |
| Rows | 246,901 data rows, 120 distinct months, 2017-01 to 2026-12 |
| Order | **Not in month order**: 3,277 places where the month goes backwards (for example line 84,862 goes 2020-12 to 2020-11, line 117,704 goes 2022-12 to 2022-01). Nothing may rely on file order |
| Latest month | 2026-12 has 935 rows; 2026-08 to 2026-11 have 2,106 to 2,518 each. It is the month in progress when the file was taken, so it is partial |
| `month` | always `yyyy-MM` |
| `town` | 26 values, all upper case, no whitespace variants |
| `flat_type` | 7 values: `1 ROOM` (89 rows), `2 ROOM`, `3 ROOM`, `4 ROOM`, `5 ROOM`, `EXECUTIVE`, `MULTI-GENERATION` (94). All upper case |
| `block` | digits with an optional letter A to M (`406`, `10A`); no whitespace |
| `street_name` | 580 values, upper case, only `A-Z 0-9 space ' / . -` |
| `storey_range` | always `NN TO NN`; 17 values, `01 TO 03` to `49 TO 51` |
| `floor_area_sqm` | `N` (116,612 rows), `N.N` (64), `N.NN` (130,225, including values like `163.00`). Range 31 to 366.7 |
| `flat_model` | 21 values in **mixed case** (`Model A`, `Improved`, `New Generation`, `2-room`, `3Gen`, `Multi Generation` ...); 242,998 rows differ from their upper-case form, so the cleaner upper-cases them without counting a variant |
| `lease_commence_date` | always a 4-digit year, 1966 to 2023 |
| `remaining_lease` | **three** shapes: `N years N months` 206,699; `N years` 20,242; `N years N month` (singular, e.g. `62 years 01 month`) 19,960. Never blank |
| `resale_price` | whole dollars in 246,831 rows; **70 rows have cents** (`888888.88`, `1010000.88`; 65 with two decimals, 5 with one). Range 140,000 to 1,818,000 |

## What cleaning does to it

`ResaleCleaner` on the snapshot (retrieval month 2026-12): `rowsIn` 246,901, `rowsOut` 246,582, `dropped` 319, all of
them `DUPLICATE_ROW`. Every `INVALID_*` code is 0, `MISSING_REMAINING_LEASE` is 0, `LABEL_VARIANT` is 0. Parsing takes
about 0.8 s and cleaning about 0.9 s; the parsed rows take about 70 MB of heap (Task 2 measured the whole parse and clean
fitting in `-Xmx160m`).

- Prices with cents are rounded half-up to the dollar, not dropped (an early version dropped them as `INVALID_PRICE`).
- The singular `month` in `remaining_lease` is accepted; a strict parser would have nulled 8 % of the rows.
- **The 319 duplicates.** 318 distinct rows are repeated (one three times), identical in all 11 fields. They are dropped
  as the spec requires, but the source has no unit number, so some may be genuine separate sales of similar flats at the
  same price in the same month. 172 of the 319 extra copies are in 2017 (months 2017-04 to 2017-10 have 15 to 19 each);
  every later year has 9 to 30. By flat type the repeated rows are 4 ROOM 182, 5 ROOM 68, 3 ROOM 54, EXECUTIVE 7,
  2 ROOM 6, 1 ROOM 1. That is 0.13 % of the rows. State it plainly in `DATA_SOURCES.md`.
- Nothing in the real file needed a new cleaner rule, so Task 2's tests were not touched.

## Loader behaviour worth documenting

- `live-data=false` reads the committed snapshot only and never touches the network or the disk cache.
- Otherwise: a fresh cache entry (`<runtime-dir>/cache`, 24 h), then a live download (cached only after it parsed into
  at least one valid sale), else the snapshot with `degraded=true` and the note `live fetch failed: <CODE>`.
- A live payload with a header but no rows, or with no valid sale at all, counts as `SCHEMA` and falls back. So does a
  truncated or corrupt gzip, an HTML error page, and a changed header.
- Rows are cleaned against the retrieval month in `Asia/Singapore`: a sale dated after it is invalid. The same rule
  applies to the snapshot, using the manifest's `retrievedAt`, not today's date.
- Refreshing the snapshot: `cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=refresh-snapshot`. It writes
  `src/main/resources/snapshots/{hdb_resale_2017-onwards.csv.gz,manifest.json}` and ends the JVM. Nothing is written
  unless the download parses as the dataset's CSV with at least one data row.
