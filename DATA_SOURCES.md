# Data sources

## The dataset

- **Name:** "Resale flat prices based on registration date from Jan-2017 onwards" (HDB, via data.gov.sg)
- **Dataset id:** `d_8b84c4ee58e3cfc0ece0d773c8ca6abc`
- **Licence:** Singapore Open Data Licence v1.0. Every citation in the app names the source and the licence.
- **Coverage (snapshot):** 246,901 rows, 120 months, 2017-01 to 2026-12. The snapshot was retrieved on 2026-12-13
  (Singapore time 2026-12-14), so 2026-12 is partial.

## How the data is obtained

1. `GET https://api-open.data.gov.sg/v1/public/api/datasets/{id}/poll-download` needs no key. It answers **HTTP 201**
   (not 200) with a short-lived signed S3 URL for the CSV. Any 2xx counts as success.
2. The CSV is downloaded from that signed URL. The client only speaks HTTPS, and it refuses an `http` URL.
3. Retries honour `Retry-After` (capped at 30 s). HTTP 429 and 5xx retry with backoff. A live download is cached on disk
   for 24 hours, and only after it has parsed into at least one valid sale.

**Not observed in practice:** HTTP 429 and `Retry-After` were never seen against the live API. Those paths are tested
against mocked responses only.

## Modes

| Mode | When | Provenance |
|---|---|---|
| `LIVE` | `app.live-data=true` and the download works | the poll-download URL, the time fetched, the SHA-256 of the CSV |
| `CACHE` | a live download is less than 24 hours old | as for `LIVE`, with the original fetch time |
| `SNAPSHOT` | `live-data=false`, or the live fetch failed | the committed snapshot's manifest; `degraded=true` if a live fetch failed, with the reason |

The committed snapshot (`backend/src/main/resources/snapshots/`) is a real past download, not a fabricated file. Its
SHA-256 and size are checked against `manifest.json` by a test.

## What the file looks like

| Property | Finding |
|---|---|
| Framing | UTF-8, ASCII, no BOM, no CR, no quoted fields, 11 fields per line |
| Order | **Not in month order** (3,277 places where the month goes backwards). Nothing relies on file order |
| Latest month | 2026-12 has 935 rows against 2,100 to 2,500 for earlier months: it is partial |
| `town` | 26 values, upper case |
| `flat_type` | 7 values, including `MULTI-GENERATION` |
| `floor_area_sqm` | integers, `N.N` and `N.NN`. Range 31 to 366.7 |
| `flat_model` | mixed case in the source (`Model A`, `Improved`, `2-room`); the cleaner upper-cases it |
| `remaining_lease` | three shapes: `N years N months`, `N years`, and the singular `N years N month` (19,960 rows) |
| `resale_price` | whole dollars, except 70 rows with cents (`888888.88`), which are rounded half-up |

## What cleaning does

`ResaleCleaner` on the snapshot: 246,901 rows in, 246,582 kept, 319 dropped. All 319 are exact duplicates. No row failed
a validity rule (`INVALID_*` is 0) and no remaining lease was missing.

- **The 319 duplicates** are identical in all 11 fields. They are dropped, as the specification requires. The source has
  no unit number, so some may be separate genuine sales of similar flats at the same price in the same month. The
  count is 0.13 % of the rows. 172 of the extra copies are from 2017.
- **Prices with cents** are rounded to the dollar, not dropped.
- **The singular `month`** in `remaining_lease` is accepted. A strict parser would have discarded about 8 % of the rows.

Validity rules: a month from 2017-01 up to the retrieval month; a storey range `NN TO NN`; a floor area of 20 to 400 sqm;
a lease start year from 1960 up to the latest year; a price that is a positive number. A sale dated after the retrieval
month is invalid.

## Derived fields and definitions

- **Price per sqm** = resale price divided by floor area.
- **Remaining lease (months)** comes from the remaining-lease text. Years of lease left in a band are `floor(months / 12)`.
- **Median** is DuckDB's `median`, the mean of the two middle values for an even count.
- **Year-on-year** compares the median of the twelve months ending at the last complete month with the twelve before.
  The latest, partial month is never used.
- **Minimum sample** (`app.min-sample`, default 30) is the fewest sales a town or window needs before it is ranked or
  quoted in a fact. Tests use 3.

## Spot-check against an independent computation

`scripts/spotcheck.py` reads the snapshot with the standard library only and shares no code with the application. For
the twelve complete months 2025-12 to 2026-11, after removing exact duplicates:

| Measure | Independent script | Application (`/api/summary`) |
|---|---|---|
| Median resale price, all towns | S$635,000 (25,913 sales) | S$635,000 (25,913 sales), matches |
| Median resale price, ANG MO KIO 4 ROOM | S$615,000 (300 sales) | S$615,000 (300 sales), matches |
