# Analyse SG HDB Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the Analyse SG HDB take-home: a Spring Boot + Next.js app that explores, summarises and answers questions about HDB resale prices from data.gov.sg, with tests, docs, and Terraform/Kubernetes for AWS EKS that is applied once, verified and destroyed.

**Architecture:** One Spring Boot 4.2 service (Java 21) loads the HDB resale CSV (live from Data.gov.sg, or the committed real snapshot) through cleaning and a data-quality report into an embedded DuckDB file. It serves REST, Server-Sent Events for the Ask pipeline, and the statically exported Next.js 16 UI from one origin. All SQL lives in one repository class; every number in insights and Ask reports is a computed `Fact`, and Ask drafts pass a mandatory verifier. AWS: Terraform (VPC, EKS, ECR, S3 source bucket, IAM with an IRSA role for the image builder, CloudFront) plus kubectl-applied manifests (one Deployment, one LoadBalancer Service). Tests and the image build run on the cluster itself (a test Job, then a Kaniko Job), because every CodeBuild concurrency quota in this account is 0.

**Tech Stack:** Java 21, Spring Boot 4.2.0 (webmvc, validation, actuator, jdbc), Maven wrapper, DuckDB JDBC 2.0.1.0, Commons CSV 1.14.1, Anthropic Java SDK 3.21.0 (optional), springdoc-openapi 3.3.0, JUnit 5 + AssertJ + MockMvc, JaCoCo 0.8.13, ArchUnit 1.4.1; Next.js 16.4.3, React 19.3.1, Recharts 3.10.1, Vitest 3; Terraform (aws `~> 6.0`, terraform-aws-modules vpc `~> 6.0`, eks `~> 21.0`); Kaniko (in-cluster image builds); kubectl.

**Spec:** `docs/superpowers/specs/2026-12-13-analyse-sg-hdb-design.md` (revision 2, approved 2026-12-13).

## Global Constraints

- Repo root `~/AI-OS/Projects/analyse-sg-hdb` (own git repo, branch `main`). The template `~/AI-OS/Projects/policy-analytics-platform` is read-only reference: never modify it.
- Package root `io.github.arianshi.hdb`; Maven `io.github.arianshi:analyse-sg-hdb`; Java release 21; Spring Boot 4.2.0 from start.spring.io (dependencies `web,validation,actuator,jdbc,configuration-processor`, giving `spring-boot-starter-webmvc`, `-validation`, `-actuator`, `-jdbc` and their `-test` starters).
- Local JDK is Homebrew OpenJDK 25: run Maven as `JAVA_HOME=$(brew --prefix openjdk)/libexec/openjdk.jdk/Contents/Home ./mvnw …` (written `./mvnw` below). Install no other runtimes, Docker or databases.
- Boot 4 uses Jackson 3 (`tools.jackson.*`; annotations stay `com.fasterxml.jackson.annotation.*`). `YearMonth` serialises as `"2024-12"`.
- Dataset id `d_8b84c4ee58e3cfc0ece0d773c8ca6abc`; Data.gov.sg base `https://api-open.data.gov.sg/v1/public/api`; licence "Singapore Open Data Licence v1.0"; `User-Agent: analyse-sg-hdb/1.0`; source id in facts `data.gov.sg:d_8b84c4ee58e3cfc0ece0d773c8ca6abc`.
- Settings are `app.*` (`AppProperties`). Defaults: `live-data=true`, `runtime-dir=./var`, `cache-ttl=24h`, `http-timeout=20s`, `http-retries=3`, `http-backoff=1s`, `min-sample=30`, `refresh-api-key=""`, `cors-origins=http://localhost:3000`, `ask.max-runs=100`, `ask.heartbeat=15s`, `ask.anthropic-api-key=${ANTHROPIC_API_KEY:}`. Tests: `live-data=false`, `min-sample=3`, `runtime-dir=${java.io.tmpdir}/hdb-test-${random.uuid}`.
- Errors are RFC 9457 `ProblemDetail`: invalid input 400, unknown Ask run 404, refresh without a valid key 403. Filters matching nothing return 200 with zero/empty/null values; JSON never contains `NaN`.
- Query params for explorer and insights: `town`, `flatType`, `flatModel`, `storeyRange` (repeatable), `from`, `to` (`yyyy-MM`), `priceMin`, `priceMax`.
- The latest month is partial when it equals the retrieval month in `Asia/Singapore`; it is flagged in outputs and excluded from YoY, growth, rankings and insights (windows end at `lastCompleteMonth`).
- Every number a fact's statement prints is one of that fact's `values`; Ask publishes only drafts that pass the verifier.
- Encryption in transit: on AWS, browsers reach the app only over HTTPS through CloudFront (`https://<id>.cloudfront.net`, default certificate, HTTP redirected to HTTPS). CloudFront adds `X-Origin-Verify: <secret>`, and the app returns 403 to any request without it when `app.security.origin-secret` is set (`/actuator/health/**` exempt). The Data.gov.sg client fetches `https` URLs only. Locally, `make run-https` serves `https://localhost:8443` with a self-signed certificate.
- JaCoCo gate: ≥ 85 % line coverage on `./mvnw verify` (from Task 13).
- AWS: account `566817817397`, region `ap-southeast-1`, names prefixed `analyse-sg-hdb`, tag `project = analyse-sg-hdb`. Never touch the `workflow-tracker` cluster. Never run `terraform apply` without Arian's explicit go-ahead at that moment.
- Never commit secrets, `.env`, Terraform state or plans, `node_modules`, `target/`, `var/`, `frontend/out/`, `backend/src/main/resources/static/`, or anything from `~/Downloads/test.pdf`.
- Every commit message from 2026-12-14 on ends with `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>` (Arian switched the session to Sonnet 5.5; commits made earlier keep the Opus 5.5 trailer and are not rewritten).

## Review Focus

1. Filters matching nothing (a town absent from the data, an impossible town × flat-type pair) → 200 with zeros/empties/nulls everywhere and an empty state in the UI. Tests: Task 5 `zeroMatchFiltersReturnEmptyNotNaN`, Task 7 `zeroMatchReturns200EverywhereWithoutNaN`, Task 14 `showsEmptyStateWhenNothingMatches`.
2. The in-progress latest month → flagged, never counted in YoY, growth, rankings or insights. Tests: Task 5 `partialLatestMonthIsExcludedFromYoy`, Task 8 `insightsCarryPartialMonthCaveat`.
3. Thin groups below `min-sample` → never ranked, never a "top" or "riser" town. Tests: Task 5 `rankingExcludesThinTowns`, Task 8 `thinGroupsNeverAppearInFacts`.
4. Ask questions the data cannot answer (unknown place, years outside coverage, rent/BTO/prediction, a selection with zero sales) → "cannot answer" with a reason and no numbers. Tests: Task 10 `unknownPlace`, `outOfScope`, `yearsOutsideCoverage`; Task 11 `zeroSaleSelectionCannotAnswer`.
5. Deep links and refreshes on `/insights` and `/ask` in the single image → the page, not 404. Tests: Task 7 `staticPagesForwardToExportedHtml`; Task 16 smoke check.

## Shared test fixture (defined in Task 4, used from Task 4 on)

`TestData.grid()`: towns ANG MO KIO (4 ROOM, 100 sqm, lease 1990, base S$500,000) and BISHAN (5 ROOM, 120 sqm, lease 2000, base S$700,000); flat model MODEL A; months 2022-01 to 2024-12 (m = 0..35); per town-month three sales at `base + 1,000·m + d`, d = −10,000 / 0 / +10,000 on storeys `01 TO 03` / `04 TO 06` / `07 TO 09`; `remainingLeaseMonths = (lease + 99)·12 − (year·12 + month − 1)`. 216 sales. `TestData.tiny()`: 2 SEMBAWANG 3 ROOM sales in 2024-12 at S$400,000, 70 sqm. `TestData.withSpike(2024-06, 200_000)`: grid with +S$200,000 on every sale that month. Hand-computed values used below: AMK median price 2024 = 529,500, 2023 = 517,500 (YoY +2.3188 %); BISHAN 2024 = 729,500, 2023 = 717,500 (+1.6725 %); all towns 2024 = 629,500, 2023 = 617,500 (+1.9433 %); AMK median $/sqm 2024 = 5,295; with retrieval 2024-12-15 (partial), AMK YoY = 528,500 / 516,500 − 1 = +2.3233 %.

---

### Task 1: Backend skeleton and settings

**Files:**
- Create: `backend/` from start.spring.io (`pom.xml`, `mvnw`, `.mvn/`), `backend/src/main/java/io/github/arianshi/hdb/{HdbApplication,AppProperties}.java`, `backend/src/main/resources/application.yml`, `backend/src/test/resources/application.yml`, `.gitignore`
- Modify: `backend/pom.xml` (add `org.duckdb:duckdb_jdbc:2.0.1.0`, `org.apache.commons:commons-csv:1.14.1`, `org.springdoc:springdoc-openapi-starter-webmvc-ui:3.3.0`, test `com.tngtech.archunit:archunit-junit5:1.4.1`)
- Test: `backend/src/test/java/io/github/arianshi/hdb/HealthTest.java`

**Interfaces:**
- Produces: `@ConfigurationProperties("app") record AppProperties(boolean liveData, Path runtimeDir, String snapshotLocation, String manifestLocation, Path snapshotOutDir, Duration cacheTtl, URI datagovBaseUrl, String datasetId, String userAgent, Duration httpTimeout, int httpRetries, Duration httpBackoff, int minSample, String refreshApiKey, List<String> corsOrigins, Ask ask)` with `record Ask(int maxRuns, Duration heartbeat, String anthropicApiKey, String anthropicModel)`. Snapshot defaults: `classpath:snapshots/hdb_resale_2017-onwards.csv.gz`, `classpath:snapshots/manifest.json`, out dir `src/main/resources/snapshots`. Actuator: health probes enabled, exposure `health,info`.

- [ ] **Step 1: Generate the project** into an empty scratch dir: `curl -sSfo starter.zip "https://start.spring.io/starter.zip?type=maven-project&language=java&bootVersion=4.2.0&groupId=io.github.arianshi&artifactId=analyse-sg-hdb&name=analyse-sg-hdb&packageName=io.github.arianshi.hdb&javaVersion=21&dependencies=web,validation,actuator,jdbc,configuration-processor"`, unzip, move to `backend/`, rename the main class to `HdbApplication` with `@ConfigurationPropertiesScan`.
- [ ] **Step 2: Write the failing test**

```java
// HealthTest (@SpringBootTest @AutoConfigureMockMvc)
livenessIsUp()      // GET /actuator/health/liveness → 200, $.status "UP"
propertiesBind()    // props.minSample()==3; props.datasetId()=="d_8b84c4ee58e3cfc0ece0d773c8ca6abc"; props.ask().heartbeat()==15s
```
- [ ] **Step 3:** `./mvnw -q test` → FAIL (`AppProperties` missing).
- [ ] **Step 4:** Implement `AppProperties`, both `application.yml` files (values from Global Constraints), the pom additions, and `.gitignore` (entries from Global Constraints plus `.terraform/`, `*.tfstate*`, `*.tfplan`, `.DS_Store`).
- [ ] **Step 5:** `./mvnw test` → PASS.
- [ ] **Step 6: Commit** `feat(backend): Spring Boot 4.2 skeleton with app settings`.

### Task 2: Parse and clean the CSV

**Files:**
- Create: `backend/src/main/java/io/github/arianshi/hdb/ingest/{Sale,RawRow,ResaleCsvParser,ResaleCleaner,CleanResult,DqReport,DqCode,DataSourceException}.java`
- Test: `backend/src/test/java/io/github/arianshi/hdb/ingest/{ResaleCsvParserTest,ResaleCleanerTest}.java`

**Interfaces:**
- Produces: `record Sale(YearMonth month, String town, String flatType, String block, String streetName, String storeyRange, double storeyMid, double floorAreaSqm, String flatModel, int leaseCommenceYear, Integer remainingLeaseMonths, long resalePrice, double pricePerSqm, int flatAge)`; `record RawRow(long line, Map<String,String> fields)`; `static List<RawRow> ResaleCsvParser.parse(byte[] payload)` (gzip detected by magic bytes); `CleanResult ResaleCleaner.clean(List<RawRow> rows, YearMonth maxMonth)`; `record CleanResult(List<Sale> sales, DqReport report)`; `record DqReport(int rowsIn, int rowsOut, Map<DqCode,Integer> counts, List<String> examples)` with `int count(DqCode)`, `int dropped()`; `enum DqCode { DUPLICATE_ROW, INVALID_PRICE, INVALID_AREA, INVALID_MONTH, INVALID_STOREY, INVALID_LEASE, MISSING_REMAINING_LEASE, LABEL_VARIANT }`; `DataSourceException extends RuntimeException` with `enum Code { UNAVAILABLE, RATE_LIMITED, TIMEOUT, NOT_FOUND, SCHEMA }`, `code()`, `retryable()`.
- Rules: the 11 dataset columns are required. Labels are trimmed, inner whitespace collapsed and upper-cased; `LABEL_VARIANT` counts only trim/whitespace changes (row kept). Valid: 0 < price ≤ 5,000,000; 20 ≤ area ≤ 400; month `yyyy-MM` in 2017-01..`maxMonth`; storey `NN TO NN` with lo ≤ hi (`storeyMid` = midpoint); lease year 1960..`maxMonth.year`. Remaining lease `N years M months` or `N years` → months; blank → `null`, counted as `MISSING_REMAINING_LEASE`, kept. Exact duplicates (all 11 fields) dropped after the first. `pricePerSqm = price / area`; `flatAge = month.year − leaseCommenceYear`. `examples` holds at most 20 lines like `"line 7: INVALID_PRICE '0'"`. Invariant `rowsIn == rowsOut + dropped()`.

- [ ] **Step 1: Write the failing tests**

```java
// ResaleCleanerTest — base row is the real sample: 2017-01, ANG MO KIO, 2 ROOM, 406, ANG MO KIO AVE 10, 10 TO 12, 44, Improved, 1979, 61 years 04 months, 232000
derivesFieldsFromRealSampleRow() // pricePerSqm 5272.73±0.01, storeyMid 11.0, remainingLeaseMonths 736, flatAge 38, flatModel "IMPROVED", count(LABEL_VARIANT)==0
parsesYearsOnlyLease()           // "61 years" → 732
keepsBlankRemainingLease()       // null; count(MISSING_REMAINING_LEASE)==1; rowsOut==1
dropsInvalidValues()             // price "0", area "abc", month "2O22-01", storey "HIGH", lease "19xx" → rowsOut 0, each code counted once
dropsExactDuplicates()           // two identical rows → rowsOut 1, count(DUPLICATE_ROW)==1
normalisesWhitespaceLabels()     // town " ang  mo kio " → "ANG MO KIO", count(LABEL_VARIANT)==1
accountsForEveryRow()            // the mixed rows above together → rowsIn == rowsOut + dropped()
// ResaleCsvParserTest
parsesGzipAndPlain()             // identical RawRows from gzip and plain bytes
missingColumnIsSchemaError()     // header without resale_price → DataSourceException SCHEMA
emptyPayloadIsSchemaError()
```
- [ ] **Step 2:** `./mvnw -q test -Dtest='Resale*Test'` → FAIL.
- [ ] **Step 3:** Implement the listed types (Commons CSV with header parsing).
- [ ] **Step 4:** Same command → PASS.
- [ ] **Step 5: Commit** `feat(ingest): CSV parsing, cleaning and data-quality report`.

### Task 3: Data.gov.sg client, cache, snapshot and loader

**Files:**
- Create: `ingest/{Provenance,DataGovClient,Download,Sleeper,DiskCache,SnapshotSource,ClasspathSnapshotSource,Snapshot,Manifest,DatasetLoader,LoadedDataset,SnapshotRefresher,IngestConfig}.java`; `backend/src/main/resources/snapshots/{hdb_resale_2017-onwards.csv.gz,manifest.json}` (real download)
- Test: `ingest/{DataGovClientTest,DatasetLoaderTest,SnapshotRefresherTest}.java`

**Interfaces:**
- Consumes: Task 2 `ResaleCsvParser`, `ResaleCleaner`, `DataSourceException`.
- Produces: `record Provenance(Mode mode, boolean degraded, String datasetId, String url, Instant retrievedAt, String sha256, String licence, List<String> notes)` with `enum Mode { LIVE, CACHE, SNAPSHOT }`; `DataGovClient(RestClient.Builder, AppProperties, Sleeper)` with `Download download(String datasetId)`, `record Download(byte[] bytes, String url)`; `interface Sleeper { void sleep(Duration d); }`; `DiskCache(Path dir, Duration ttl, Clock clock)` with `Optional<Cached> get(String key)`, `void put(String key, byte[] bytes, String url)`; `interface SnapshotSource { Snapshot load(); }`, `record Snapshot(byte[] bytes, Manifest manifest)`, `record Manifest(String datasetId, String title, String url, Instant retrievedAt, String sha256, long bytes, int rows, String licence)`; `LoadedDataset DatasetLoader.load()`, `record LoadedDataset(List<Sale> sales, Provenance prov, DqReport dq)`. `IngestConfig` builds the `RestClient.Builder` (JDK client, `http-timeout`, redirects followed).
- Rules: poll `GET {base}/datasets/{id}/poll-download` until `data.status == "DOWNLOAD_SUCCESS"` (max 5 polls, backoff), then GET `data.url`. `code != 0` → `NOT_FOUND`. HTTP 429 → sleep `Retry-After` seconds (else backoff), up to `http-retries`, then `RATE_LIMITED` (retryable). 5xx or I/O → backoff 1 s, 2 s, 4 s, then `UNAVAILABLE`. Only `https` URLs are fetched: a non-https base or download URL → `SCHEMA`, with no request made. Loader: `live-data=false` → snapshot (`SNAPSHOT`, not degraded, no client call); else a fresh cache entry → `CACHE`; else live → `LIVE` and cached; any `DataSourceException` from download or parse → snapshot, `degraded=true`, note `"live fetch failed: <CODE>"`. Cleaning `maxMonth` = retrieval month in Asia/Singapore. `SnapshotRefresher` is a `CommandLineRunner` under profile `refresh-snapshot`: download, gzip, SHA-256, count rows, write both files to `snapshot-out-dir`, exit.

- [ ] **Step 1: Write the failing tests**

```java
// DataGovClientTest — MockRestServiceServer.bindTo(builder), recording Sleeper
downloadsViaPollFlow()              // poll → {"code":0,"data":{"status":"DOWNLOAD_SUCCESS","url":"https://s3.test/x.csv"}} → GET x.csv → bytes; User-Agent "analyse-sg-hdb/1.0"
pollsUntilReady()                   // "DOWNLOAD_PENDING" twice, then success
retriesAfter429HonouringRetryAfter()// 429 (Retry-After: 2) then success → sleeps == [2s]
givesUpAfterRetries()               // 429 ×4 → RATE_LIMITED, retryable
nonZeroCodeIsNotFound()
refusesNonHttpsDownloadUrl()        // poll returns "url":"http://s3.test/x.csv" → SCHEMA; no request is made to that URL
// DatasetLoaderTest
offlineUsesSnapshotWithoutNetwork() // SNAPSHOT, degraded false, client never called
liveSuccessIsCachedThenServedFromCache() // first LIVE, second CACHE
liveFailureFallsBackDegraded()      // client throws RATE_LIMITED → SNAPSHOT, degraded, notes contain "RATE_LIMITED"
badLivePayloadFallsBack()           // live bytes "garbage" → SNAPSHOT, degraded, note contains "SCHEMA"
// SnapshotRefresherTest
writesGzAndManifest()               // fake download → files in @TempDir; manifest.rows == parsed rows; sha256 matches the gz
```
- [ ] **Step 2:** `./mvnw -q test -Dtest='DataGovClientTest,DatasetLoaderTest,SnapshotRefresherTest'` → FAIL.
- [ ] **Step 3:** Implement the listed types.
- [ ] **Step 4:** Same command → PASS.
- [ ] **Step 5: Download the real snapshot:** `./mvnw spring-boot:run -Dspring-boot.run.profiles=refresh-snapshot`. Expected: both files written; manifest `rows` about 247,000. If the gzip is over 10 MB, stop and ask Arian.
- [ ] **Step 6: Inspect real-data quirks** with a read-only command (`gzcat … | cut -d, -f10 | sed 's/[0-9]//g' | sort | uniq -c`, the same for label columns). Note the formats found in `docs/notes-data.md` for Task 20; for any unhandled format, add a cleaner test and handling, then re-run Task 2's tests.
- [ ] **Step 7:** Add `committedSnapshotMatchesManifest()` (SHA-256 and byte count of the classpath gzip equal the manifest) to `DatasetLoaderTest`; run → PASS.
- [ ] **Step 8: Commit** `feat(ingest): Data.gov.sg client with retry, cache, snapshot fallback; real snapshot`.

### Task 4: DuckDB store, dataset state and the test fixture

**Files:**
- Create: `data/{DuckDbDataSource,DataConfig,ResaleRepository,Filters,FilterSql,GroupBy,MetaInfo,DataService,DatasetState}.java`; test support `support/{TestData,TestDataConfig,AbstractAppTest}.java`
- Modify: `HealthTest` (extends `AbstractAppTest`)
- Test: `data/{DuckDbDataSourceTest,ResaleRepositoryTest,DataServiceTest}.java`

**Interfaces:**
- Consumes: Task 2 `Sale`, `DqReport`; Task 3 `DatasetLoader`, `Provenance`, `SnapshotSource`.
- Produces: `DuckDbDataSource(Path dbFile, Path tempDir) extends AbstractDataSource` (one root connection to `runtime-dir/hdb.duckdb`; `getConnection()` returns `root.duplicate()`; closes on shutdown). `record Filters(List<String> towns, List<String> flatTypes, List<String> flatModels, List<String> storeyRanges, YearMonth from, YearMonth to, Long priceMin, Long priceMax)`: `static Filters none()`, `Filters withMonths(YearMonth from, YearMonth to)`; the compact constructor maps null lists to empty and upper-cases/trims values, and throws `IllegalArgumentException` when `from > to`, `priceMin > priceMax` or a price is negative. `enum GroupBy { NONE, TOWN, FLAT_TYPE }`. `ResaleRepository`: `void replaceAll(List<Sale>)` (load into `resale_next`, swap in one transaction), `long count(Filters)`, `MetaInfo meta()`. `record MetaInfo(List<String> towns, List<String> flatTypes, List<String> flatModels, List<String> storeyRanges, YearMonth firstMonth, YearMonth latestMonth, long priceMin, long priceMax, long rows)` (storey ranges ordered by `storeyMid`). `record DatasetState(Provenance prov, DqReport dq, MetaInfo meta, boolean latestMonthPartial, YearMonth lastCompleteMonth, Instant loadedAt)` with `static DatasetState of(Provenance, DqReport, MetaInfo, Instant loadedAt)`. `DataService implements SmartInitializingSingleton` (`@Profile("!refresh-snapshot")`): loads at startup via `DatasetLoader.load()`, `DatasetState current()`, `synchronized DatasetState reload()` which calls the new `LoadedDataset DatasetLoader.loadFresh()` (added to `ingest/DatasetLoader.java` in this task: skips a fresh cache entry, fetches live, caches the result, and falls back to the snapshot like `load()`), so `POST /api/admin/refresh` never returns up-to-24-hour-old cached data. Inject the `Clock` bean that `IngestConfig` already defines (do not add a second one). All SQL lives in `ResaleRepository` and `FilterSql` (named parameters; empty lists add no clause).
- Test support: `TestData.grid()`, `tiny()`, `withSpike(YearMonth, long)`, `csvGz(List<Sale>)` as described above. `TestDataConfig` provides a `@Primary SnapshotSource` chosen by property `test.data` (`grid` by default, `grid+tiny`, `spike`) with a manifest `retrievedAt` from `test.retrieved-at` (default `2025-01-10T00:00:00Z`). `AbstractAppTest` is `@SpringBootTest @AutoConfigureMockMvc @Import(TestDataConfig.class)`.

- [ ] **Step 1: Write the failing tests**

```java
// DuckDbDataSourceTest
connectionsShareOneDatabase()     // create table on connection A, read it on connection B
// ResaleRepositoryTest (@TempDir database)
replaceAllRoundTrips()            // grid → count 216; meta firstMonth 2022-01, latestMonth 2024-12, towns [ANG MO KIO, BISHAN], storeyRanges [01 TO 03, 04 TO 06, 07 TO 09]
replaceAllSwapsNotAppends()       // grid then tiny → count 2
filtersCombineWithAnd()           // BISHAN + 4 ROOM → 0; BISHAN from 2024-01 → 36
priceRangeFilter()                // priceMin 740,000 → 6
filtersValidate()                 // from 2024-12 to 2024-01 → IAE; priceMin -1 → IAE
// DataServiceTest (extends AbstractAppTest)
loadsSnapshotAtStartup()          // meta.rows 216; prov.mode SNAPSHOT; latestMonthPartial false; lastCompleteMonth 2024-12
partialMonthWhenRetrievedMidMonth() // DatasetState.of(prov retrieved 2024-12-15T02:00Z, …) → partial true, lastCompleteMonth 2024-11
reloadSwapsState()                // reload() → later loadedAt, rows 216
reloadBypassesFreshCache()        // (DatasetLoaderTest) cache holds a fresh entry; loadFresh() still calls the client once and returns mode LIVE
```
- [ ] **Step 2:** `./mvnw -q test` → the new tests FAIL.
- [ ] **Step 3:** Implement the listed types; move `HealthTest` onto `AbstractAppTest`.
- [ ] **Step 4:** `./mvnw test` → PASS (all tests so far).
- [ ] **Step 5: Commit** `feat(data): DuckDB repository, dataset state, shared fixture`.

### Task 5: Summary, trend and ranking

**Files:**
- Create: `analytics/{Stats,Metric,Window,Summary,SummaryService,Point,Series,TrendService,TownRank,Ranking,RankingService}.java`
- Modify: `ResaleRepository` (add `GroupStat overall(Filters)`, `List<GroupStat> byTown(Filters)`, `List<MonthlyStat> monthly(Filters, GroupBy)`), with `record GroupStat(String group, long n, Double medianPrice, Double medianPsm)`, `record MonthlyStat(String group, YearMonth month, long n, Double medianPrice, Double medianPsm)`
- Test: `analytics/{StatsTest,SummaryServiceTest,TrendServiceTest,RankingServiceTest}.java`

**Interfaces:**
- Consumes: Task 4 `Filters`, `ResaleRepository`, `DataService.current()`.
- Produces: `Stats`: `Double pctChange(double from, double to)` (null if from == 0), `Double cagr(double from, double to, double years)`, `double[] robustZ(double[] xs)` (MAD × 1.4826; if MAD is 0, use 1.2533 × mean absolute deviation; if that is 0, all zeros), `Double pearson(double[] x, double[] y)` (null for constant input), `Double median(double[] xs)`. `enum Metric { MEDIAN_PRICE, MEDIAN_PSM, COUNT }`; `record Window(YearMonth from, YearMonth to)`. `record Summary(long transactions, Double medianPrice, Double medianPsm, Double yoyPct, YearMonth latestMonth, boolean latestMonthPartial)` from `SummaryService.summary(Filters)`: YoY is the median price of the 12 months ending `min(f.to, lastCompleteMonth)` against the 12 before, null when either window has n < `min-sample`. `record Point(YearMonth month, Double value, long n, boolean partial)`, `record Series(String name, List<Point> points)`, `TrendService.trend(Filters, Metric, GroupBy, int top)`: groups ranked by count (ties by name), 1 ≤ top ≤ 30 else IAE, the series name is `"All"` for `NONE`. `record TownRank(String town, double value, long n, int rank, Integer previousRank, Double changePct)`, `record Ranking(Metric metric, Window current, Window previous, int minSample, List<TownRank> towns)` from `RankingService.ranking(Filters, Metric, int windowMonths, int compareYears)`: metric must be `MEDIAN_PRICE` or `MEDIAN_PSM`; rank 1 is the highest; towns with n < `min-sample` in the current window are left out; `previousRank` and `changePct` are null when the previous window is thin or before the data.

- [ ] **Step 1: Write the failing tests**

```java
// StatsTest
pctChangeAndCagr()                 // pctChange(100,110)==10.0; pctChange(0,5)==null; cagr(100,121,2)==10.0±1e-9
robustZFlagsSpikeEvenWhenMadIsZero() // 33 zeros + [100,-100] → |z| of both spikes > 3.5, the rest 0
pearsonEdgeCases()                 // perfect line → 1.0; constant series → null
// SummaryServiceTest (AbstractAppTest)
summaryOfAmk2024()                 // AMK, 2024-01..2024-12 → transactions 36, medianPrice 529,500, medianPsm 5,295.0
yoyForAmkAndAll()                  // AMK → 2.3188±0.001; Filters.none() → 1.9433±0.001
partialLatestMonthIsExcludedFromYoy() // test.retrieved-at=2024-12-15T02:00:00Z → AMK yoyPct 2.3233±0.001, latestMonthPartial true
zeroMatchFiltersReturnEmptyNotNaN()   // town PUNGGOL → transactions 0, medianPrice null, medianPsm null, yoyPct null
// TrendServiceTest
monthlyMedianForAmk()              // MEDIAN_PRICE, NONE, AMK → 36 points; 2022-01 = 500,000; 2024-12 = 535,000; name "All"
groupByTownKeepsTopN()             // TOWN, top 1 → one series "ANG MO KIO" (tie broken by name)
partialPointFlagged()              // partial context → last point partial=true
topOutOfRangeRejected()            // top 0 and 31 → IAE
// RankingServiceTest
rankingByPrice2024()               // MEDIAN_PRICE, 12, 1 → [BISHAN rank 1 value 729,500 prev 1 change 1.6725±0.001; ANG MO KIO rank 2 value 529,500 prev 2 change 2.3188±0.001]; current 2024-01..2024-12; previous 2023-01..2023-12
rankingExcludesThinTowns()         // test.data=grid+tiny → no SEMBAWANG
previousRankNullBeforeData()       // compareYears 5 → previousRank null, changePct null
```
- [ ] **Step 2:** `./mvnw -q test -Dtest='StatsTest,SummaryServiceTest,TrendServiceTest,RankingServiceTest'` → FAIL.
- [ ] **Step 3:** Implement (DuckDB `median()` in SQL; YoY and rank windows computed in Java from `lastCompleteMonth`).
- [ ] **Step 4:** Same command → PASS.
- [ ] **Step 5: Commit** `feat(analytics): summary, trend and town ranking`.

### Task 6: Distribution, lease, storey and transactions

**Files:**
- Create: `data/{Bin,LeaseBin,StoreyStat,SaleRow}.java` (row records the repository returns, so `data` never depends on `analytics`), `analytics/{Histogram,DistributionService,LeaseEffect,LeaseService,PageResult,TransactionsService}.java`
- Modify: `ResaleRepository` (add `List<Bin> histogram(Filters, int bins)`, `List<LeaseBin> leaseBins(Filters, int binYears)`, `Double leaseCorrelation(Filters)`, `List<StoreyStat> storeyStats(Filters)`, `List<SaleRow> page(Filters, String sortColumn, boolean desc, int offset, int limit)`, `void forEachRow(Filters, Consumer<SaleRow>)`, `Optional<SaleRow> topSale(Filters)`)
- Test: `analytics/{DistributionServiceTest,LeaseServiceTest,TransactionsServiceTest}.java`

**Interfaces:**
- Produces: `record Bin(long lo, long hi, long count)`, `record Histogram(List<Bin> bins, long total)` from `DistributionService.histogram(Filters, int bins)` (1–100 bins, equal width over [min, max] price, last bin closed, empty → no bins and total 0). `record LeaseBin(int loYears, int hiYears, Double medianPsm, long n)`, `record LeaseEffect(List<LeaseBin> bins, Double correlation)` from `LeaseService.leaseEffect(Filters, int binYears)` (1–50; bin by `floor(months / 12)`; correlation of remaining-lease months with $/sqm, null when n < `min-sample`). `record StoreyStat(String storeyRange, double storeyMid, Double medianPsm, long n)` from `LeaseService.storeyPremium(Filters)`, ordered by `storeyMid`. `record SaleRow(YearMonth month, String town, String flatType, String block, String streetName, String storeyRange, double floorAreaSqm, String flatModel, int leaseCommenceYear, Integer remainingLeaseMonths, long resalePrice, double pricePerSqm)`, `record PageResult(List<SaleRow> rows, long total, int page, int size)` from `TransactionsService.page(Filters, String sort, String order, int page, int size)`: sort ∈ {month, price, psm, area, town, lease} (default month), order ∈ {asc, desc} (default desc), page ≥ 1, 1 ≤ size ≤ 200, otherwise IAE. `TransactionsService.writeCsv(Filters, OutputStream)` streams the header and rows through `forEachRow` without building a list.

- [ ] **Step 1: Write the failing tests**

```java
histogramCountsEveryRow()     // 30 bins → total 216, sum 216, bins[0].lo 490,000, last hi 745,000
emptyHistogram()              // town PUNGGOL → bins [], total 0
leaseBinsAndCorrelation()     // binYears 10 → [60,70): medianPsm 5,175.0, n 108; [70,80): 5,979.17±0.01, n 108; correlation > 0
storeyPremiumOrder()          // 01 TO 03: 5,500.0; 04 TO 06: 5,591.67±0.01; 07 TO 09: 5,683.33±0.01
pageSortedByPriceDesc()       // price desc, size 5 → total 216, rows[0].resalePrice 745,000
invalidPagingRejected()       // sort "foo", size 201, page 0 → IAE each
csvStreamsAllRows()           // writeCsv(none) → 217 lines; header starts "month,town,flat_type"
```
- [ ] **Step 2:** `./mvnw -q test -Dtest='DistributionServiceTest,LeaseServiceTest,TransactionsServiceTest'` → FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Same command → PASS.
- [ ] **Step 5: Commit** `feat(analytics): distribution, lease and storey effects, paged and CSV transactions`.

### Task 7: Explorer REST API

**Files:**
- Create: `web/{ExplorerController,AdminController,FiltersArgumentResolver,ApiExceptionHandler,WebConfig,MetaResponse,OriginVerifyFilter}.java`, `SecurityProperties.java` (root package); test resources `static/{index,insights,ask}.html` (placeholders)
- Test: `web/{ExplorerApiTest,AdminApiTest,StaticRoutesTest,OriginVerifyFilterTest}.java`

**Interfaces:**
- Consumes: the Task 5–6 services; `DataService`.
- Produces: `GET /api/meta` → `MetaResponse(towns, flatTypes, flatModels, storeyRanges, firstMonth, latestMonth, lastCompleteMonth, latestMonthPartial, priceMin, priceMax, rows, Provenance provenance, DqReport dataQuality)`; `GET /api/summary`; `GET /api/trend?metric=&groupBy=&top=8`; `GET /api/towns/ranking?metric=MEDIAN_PRICE&windowMonths=12&compareYears=5`; `GET /api/distribution?bins=30`; `GET /api/lease-effect?binYears=10`; `GET /api/storey-premium`; `GET /api/transactions?sort=month&order=desc&page=1&size=50`; `GET /api/transactions.csv` (`text/csv`, `attachment; filename="hdb-resale.csv"`, `StreamingResponseBody`); `POST /api/admin/refresh` with header `X-API-Key` → 200 `MetaResponse`, 403 when the key is unset or wrong. `FiltersArgumentResolver` builds `Filters` from the Global Constraints params. `ApiExceptionHandler` maps IAE, type mismatches (bad `YearMonth`, bad enum) and validation errors to 400 `ProblemDetail`. `WebConfig`: CORS on `/api/**` for `cors-origins`; view controllers forward `/insights` → `/insights.html` and `/ask` → `/ask.html`. `@ConfigurationProperties("app.security") record SecurityProperties(String originSecret)` (default `""`; a separate record so `AppProperties` keeps its signature). `OriginVerifyFilter` (`OncePerRequestFilter`): when `originSecret` is non-blank, a request whose `X-Origin-Verify` header is missing or different (constant-time comparison) gets 403 `application/problem+json`, except paths under `/actuator/health`.

- [ ] **Step 1: Write the failing tests**

```java
// ExplorerApiTest (AbstractAppTest, MockMvc)
everyEndpointAnswersOnFixture()   // all GETs 200; /api/summary?town=ANG MO KIO&from=2024-01&to=2024-12 → $.transactions 36, $.medianPrice 529500.0
metaDescribesData()               // $.latestMonth "2024-12", $.latestMonthPartial false, $.provenance.mode "SNAPSHOT", $.towns length 2
repeatableTownParam()             // town=ANG MO KIO&town=BISHAN → $.transactions 216
zeroMatchReturns200EverywhereWithoutNaN() // town=PUNGGOL on every endpoint → 200; no body contains "NaN"
badInputIs400ProblemDetail()      // from=2024-12&to=2024-01, from=2024-13, metric=FOO, size=500, sort=foo → 400 application/problem+json with $.detail
csvDownload()                     // text/csv, attachment, 217 lines
openApiDocsServed()               // GET /v3/api-docs → 200
corsAllowsDevOrigin()             // preflight from http://localhost:3000 → Access-Control-Allow-Origin set
// AdminApiTest
refreshDisabledWithoutKey()       // → 403
refreshNeedsTheRightKey()         // app.refresh-api-key=k: wrong → 403; right → 200 and loadedAt advances
// StaticRoutesTest
staticPagesForwardToExportedHtml() // GET /insights → forwardedUrl "/insights.html"; GET /ask → "/ask.html"
// OriginVerifyFilterTest (app.security.origin-secret=s3cret)
rejectsRequestsWithoutOriginHeader() // GET /api/meta and GET /insights without the header → 403 application/problem+json
acceptsMatchingOriginHeader()        // X-Origin-Verify: s3cret → 200
healthProbesBypassTheCheck()         // /actuator/health/liveness and /actuator/health/readiness → 200 without the header
checkOffWhenSecretBlank()            // default test config → GET /api/meta 200 without the header
```
- [ ] **Step 2:** `./mvnw -q test -Dtest='ExplorerApiTest,AdminApiTest,StaticRoutesTest,OriginVerifyFilterTest'` → FAIL.
- [ ] **Step 3:** Implement. If springdoc 3.3.0 does not start on Boot 4.2.0, remove it, delete `openApiDocsServed`, and record "write docs/API.md" for Task 20.
- [ ] **Step 4:** Same command → PASS; then `./mvnw test` → all PASS.
- [ ] **Step 5: Commit** `feat(web): explorer REST API, refresh, errors, static routes`.

### Task 8: Facts and insights

**Files:**
- Create: `insights/{Unit,FactValue,Scope,FactKind,Fact,Format,FactFactory,InsightService}.java`, `web/InsightsController.java`
- Test: `insights/{FormatTest,InsightServiceTest}.java`, `web/InsightsApiTest.java`

**Interfaces:**
- Consumes: the Task 5–6 services and repository, `Stats`, `Window`, `Metric`.
- Produces: `enum Unit { SGD, SGD_PER_SQM, PCT, COUNT, RATIO, YEARS }`; `record FactValue(double value, Unit unit, String display)`; `record Scope(String town, String flatType)` (null = all); `enum FactKind { GROWTH, TOP_TOWNS, CHEAPEST_TOWNS, RISERS, COMPARE, LEASE, STOREY, ANOMALIES, RECORD }`; `record Fact(String id, FactKind kind, String statement, Map<String,FactValue> values, Scope scope, Window period, List<String> sources, List<String> caveats, double importance)` with `Set<String> towns()` (the scope town plus town-keyed values). `Format`: `sgd(v)` (≥ 1,000,000 → `S$1.25M`; ≥ 10,000 → nearest thousand `S$530,000`; else `S$5,295`), `pct(v, signed)` (one decimal, `+2.3%`/`-6.8%`), `change(pct)` (`rose 2.3%`, `fell 6.8%`, or `was unchanged` when the absolute value is < 0.05), `month(YearMonth)` (`Jan 2024`), `town(String)` (`Ang Mo Kio`, `Kallang/Whampoa`). `FactFactory`, each method returning `Optional<Fact>`, empty when a window is thin: `growth(id, f, m, windowMonths, yearsBack)` (values current, previous, change, plus cagr when yearsBack ≥ 2), `trendChange(id, f, m, Window w)` (first vs last 12 months of `w` when ≥ 24 months, else first vs last month), `topTowns(id, f, m, windowMonths, n, highest)`, `risers(id, f, m, windowMonths, yearsBack, n)`, `compare(id, f, m, Window w, List<String> towns)` (per-town values plus difference % between the first two), `lease(id, f)`, `storey(id, f)`, `anomalies(id, f)` (months where the robust z of the month-on-month change in median $/sqm exceeds 3.5 in absolute value and n ≥ `min-sample`), `record(id, f)`. Every fact: `sources = ["data.gov.sg:d_8b84c4ee58e3cfc0ece0d773c8ca6abc"]`; `period` spans every month its numbers come from; every number its statement prints is in `values` (lease bin edges included as `YEARS`); caveat `"Latest month (yyyy-MM) is partial and excluded"` when partial. `InsightService.insights(Filters)` returns, in order and omitting empties, the ids `yoy` (growth 12/1, price), `growth-5y` (12/5), `top-towns` (3), `cheapest-towns` (3), `risers-5y` ($/sqm, 3), `lease-effect`, `storey-premium`, `anomalies`, `record-sale`. `GET /api/insights` (filter params) → `List<Fact>`.

- [ ] **Step 1: Write the failing tests**

```java
// FormatTest
sgdRounding()                   // 529,500 → "S$530,000"; 617,500 → "S$618,000"; 5,295 → "S$5,295"; 1,254,000 → "S$1.25M"
pctAndChange()                  // pct(2.3188,true) "+2.3%"; pct(-6.8,true) "-6.8%"; change(-6.8) "fell 6.8%"; change(0.04) "was unchanged"; town("ANG MO KIO") "Ang Mo Kio"
// InsightServiceTest
yoyInsight()                    // "yoy": values.change 1.9433±0.001, statement contains "rose 1.9%", "S$618,000", "S$630,000"; period 2023-01..2024-12
topAndCheapestTowns()           // top-towns first BISHAN; cheapest-towns first ANG MO KIO
growth5yOmittedWithoutHistory() // no "growth-5y", no "risers-5y"
anomalyFromSpike()              // test.data=spike → "anomalies" values contain key "2024-06"
thinGroupsNeverAppearInFacts()  // test.data=grid+tiny → no fact.towns() contains SEMBAWANG
insightsCarryPartialMonthCaveat() // test.retrieved-at=2024-12-15T02:00:00Z → every fact has a caveat containing "partial"
noNaNAnywhere()                 // every value is finite
// InsightsApiTest
insightsEndpoint()              // GET /api/insights → 200, ids include "yoy"; town=PUNGGOL → 200 []
```
- [ ] **Step 2:** `./mvnw -q test -Dtest='FormatTest,InsightServiceTest,InsightsApiTest'` → FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Same command → PASS.
- [ ] **Step 5: Commit** `feat(insights): computed, cited facts and insights endpoint`.

### Task 9: Verifier

**Files:**
- Create: `ask/{Claim,Draft,IssueType,VerificationIssue,Verification,Verifier}.java`
- Test: `ask/VerifierTest.java`

**Interfaces:**
- Consumes: Task 8 `Fact`.
- Produces: `record Claim(String text, List<String> factIds)`; `record Draft(List<Claim> claims, String source)` (source `offline-template`, `llm:<provider>` or `template-fallback`); `enum IssueType { NO_CITATION, UNKNOWN_FACT, NUMBER_MISMATCH, DIRECTION_MISMATCH, TOWN_NOT_IN_FACTS, YEAR_OUT_OF_RANGE }`; `record VerificationIssue(int claim, IssueType type, String detail)`; `record Verification(boolean passed, List<VerificationIssue> issues)` with `String feedback(int limit)`; `Verifier(Set<String> knownTowns)` with `Verification verify(Draft, List<Fact>)`.
- Rules: citations come from `factIds` (none → `NO_CITATION`; an unknown id → `UNKNOWN_FACT`). First remove storey ranges (`\d{2} TO \d{2}`) and flat types (`\d[- ]ROOM`, case-insensitive). Then extract, in order: `S$` amounts (`S$530,000`, `S$1.25M`, `S$5,295`), percentages, `yyyy-MM` and standalone years (1990–2099; checked against the cited facts' period years → `YEAR_OUT_OF_RANGE`), and remaining numbers that have ≥ 2 digits or a decimal point. Every number must equal a cited value within half a unit of its last shown digit: ±500 for whole thousands, ±5,000 for `S$x.xxM`, ±0.05 for one-decimal percentages. A percentage in the same clause as a rise word (rose, grew, increased, up, higher, climbed, more) or a fall word (fell, declined, decreased, dropped, down, lower, less) is compared by absolute value, and the sign must match the word; an explicitly signed percentage must match the signed value. Either mismatch is `DIRECTION_MISMATCH`. Known towns mentioned (case-insensitive) must be in the union of the cited facts' `towns()` → else `TOWN_NOT_IN_FACTS`.

- [ ] **Step 1: Write the failing tests** (F1 GROWTH, scope all, period 2024-01..2024-12, values change −6.8 PCT and current 529,500 SGD; F2 TOP_TOWNS, period 2024-01..2024-12, values BISHAN 729,500 and ANG MO KIO 529,500 SGD; known towns ANG MO KIO, BISHAN, PUNGGOL)

```java
passesFaithfulClaim()        // ("Median prices fell 6.8% to S$530,000 in 2024", [F1]) → passed
rejectsWrongDirection()      // "Median prices grew 6.8% in 2024" [F1] → DIRECTION_MISMATCH
rejectsWrongSign()           // "Prices changed +6.8% in 2024" [F1] → DIRECTION_MISMATCH
rejectsWrongNumber()         // "fell 7.5%" [F1] → NUMBER_MISMATCH
rejectsUncitedAndUnknown()   // [] → NO_CITATION; [F9] → UNKNOWN_FACT
rejectsTownNotInFacts()      // "Punggol prices fell 6.8%" [F1] → TOWN_NOT_IN_FACTS
rejectsYearOutsidePeriod()   // "fell 6.8% in 2019" [F1] → YEAR_OUT_OF_RANGE
acceptsRoundedMoney()        // "Bishan led at S$730,000" [F2] and "Bishan led at S$0.73M" [F2] pass; "S$740,000" [F2] → NUMBER_MISMATCH
ignoresStoreyAndFlatTypeDigits() // "4-room flats on storeys 07 TO 09 in Bishan cost S$730,000" [F2] → passed
feedbackListsIssues()        // feedback(6) names the claim index and issue type
```
- [ ] **Step 2:** `./mvnw -q test -Dtest=VerifierTest` → FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Same command → PASS.
- [ ] **Step 5: Commit** `feat(ask): number, direction, town and year verifier`.

### Task 10: Intent parser and planner

**Files:**
- Create: `ask/{AnalysisKind,Measure,Intent,Vocabulary,IntentParser,RuleBasedIntentParser,PlanStep,Plan,Planner}.java`
- Test: `ask/{RuleBasedIntentParserTest,PlannerTest}.java`

**Interfaces:**
- Consumes: Task 4 `Filters`, `MetaInfo`; Task 5 `Window`.
- Produces: `enum AnalysisKind { TREND, TOP_TOWNS, CHEAPEST_TOWNS, RISERS, COMPARE, LEASE, STOREY, ANOMALIES, RECORD }`; `enum Measure { PRICE, PRICE_PER_SQM }` with `Metric metric()`; `record Intent(boolean answerable, String reason, List<String> towns, List<String> flatTypes, Integer yearFrom, Integer yearTo, Measure measure, List<AnalysisKind> analyses)`; `record Vocabulary(List<String> towns, List<String> flatTypes, Map<String,String> aliases, YearMonth firstMonth, YearMonth lastCompleteMonth)` with `static Vocabulary from(MetaInfo, YearMonth lastCompleteMonth)` (aliases: AMK → ANG MO KIO, KALLANG and WHAMPOA → KALLANG/WHAMPOA, CENTRAL → CENTRAL AREA, kept only when the target exists); `interface IntentParser { Intent parse(String question); }`; `RuleBasedIntentParser(Supplier<Vocabulary>)`; `record PlanStep(AnalysisKind kind, Filters filters, Window window, Measure measure)`; `record Plan(List<PlanStep> steps)`; `Plan Planner.plan(Intent, Vocabulary)` (window from `yearFrom`-01 or `firstMonth` to `yearTo`-12 or `lastCompleteMonth`, clipped to `lastCompleteMonth`; no analyses → `[TREND]`).
- Keywords: compare/vs/versus → COMPARE (needs ≥ 2 towns, else dropped); most expensive/highest → TOP_TOWNS; cheapest/lowest/most affordable → CHEAPEST_TOWNS; rose most/fastest/biggest increase/grew most → RISERS; lease → LEASE; storey/floor → STOREY; unusual/spike/anomal → ANOMALIES; record/highest price ever → RECORD; trend/over time → TREND; per sqm/psm/per square metre → PRICE_PER_SQM; flat types from `N room`, `N-room`, `four room`, `exec`. Out of scope (answerable false): rent, rental, bto, condo, private, coe, mortgage, loan, predict, forecast, will be. Unknown place: a capitalised word after in/at/around/near/for that is not a town, alias, month, "Singapore" or "HDB".

- [ ] **Step 1: Write the failing tests** (vocabulary: ANG MO KIO, BISHAN, PUNGGOL, TAMPINES, KALLANG/WHAMPOA; 3 ROOM, 4 ROOM, 5 ROOM, EXECUTIVE; 2017-01 to 2024-12)

```java
risersSince2020()       // "Which towns rose most since 2020?" → answerable, [RISERS], yearFrom 2020, yearTo null
compareTwoTowns()       // "Compare Bishan and AMK 4-room prices since 2019" → towns [BISHAN, ANG MO KIO], flatTypes [4 ROOM], COMPARE ∈ analyses, yearFrom 2019
leaseQuestion()         // "How does remaining lease affect price per sqm?" → [LEASE], PRICE_PER_SQM
defaultsToTrend()       // "Punggol prices" → [TREND], towns [PUNGGOL]
unknownPlace()          // "Prices in Sentosa" → answerable false, reason contains "Sentosa"
outOfScope()            // "What is the rental yield in Tampines?" and "What will prices be in 2030?" → answerable false
yearsOutsideCoverage()  // "Prices in 2015" → answerable false, reason contains "2017-01" and "2024-12"
// PlannerTest
windowFromYears()       // yearFrom 2020 → 2020-01..2024-12; yearTo 2023 → ..2023-12
clipsToLastCompleteMonth() // lastCompleteMonth 2024-11, yearTo 2024 → to 2024-11
stepPerAnalysis()       // [COMPARE, TREND] → 2 steps carrying towns and flat types
```
- [ ] **Step 2:** `./mvnw -q test -Dtest='RuleBasedIntentParserTest,PlannerTest'` → FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Same command → PASS.
- [ ] **Step 5: Commit** `feat(ask): rule-based intent parser and planner`.

### Task 11: Ask pipeline, runs and SSE (offline)

**Files:**
- Create: `ask/{FactComputer,TemplateComposer,AskEvent,RunStatus,DataNote,AskResult,AskPipeline,AskRun,AskRunStore,AskService,AskConfig}.java`, `web/AskController.java`
- Test: `ask/{TemplateComposerTest,AskPipelineTest,AskRunStoreTest}.java`, `web/AskApiTest.java`

**Interfaces:**
- Consumes: Tasks 8–10, `TrendService`, `DataService`.
- Produces: `List<Fact> FactComputer.compute(Plan)` (ids `F1..Fn` in step order: TREND → `trendChange` per town, or once when no towns; COMPARE → `compare`; the others map to the same-named `FactFactory` method over the step window); `Draft TemplateComposer.compose(List<Fact>)` (one claim per fact: its statement and id; source `offline-template`); `record AskEvent(int seq, String stage, String message, Map<String,Object> data, Instant at)`; `enum RunStatus { RUNNING, COMPLETED, CANNOT_ANSWER, FAILED }`; `record DataNote(Provenance.Mode mode, boolean degraded, Instant retrievedAt, int rowsIn, int rowsOut)`; `record AskResult(RunStatus status, String question, Intent intent, List<Fact> facts, Draft report, Verification verification, List<Series> charts, DataNote data, String provider, String model, Integer inputTokens, Integer outputTokens, List<String> warnings, String reason)`; `AskResult AskPipeline.run(String question, Consumer<AskEvent> emit)` with stages `understand, plan, compute, draft, verify, publish`; `AskRunStore(int maxRuns)` (LRU) with `AskRun create(String question)`, `Optional<AskRun> get(String id)`; `AskService` with `String submit(String)`, `SseEmitter subscribe(String id)` (replays past events, then live; completes after `result`), `void heartbeat()` (`@Scheduled` every `ask.heartbeat`; sends `:heartbeat` to open emitters), `Optional<AskRun> get(String)`. Runs execute on virtual threads (`AskConfig` executor bean; tests replace it with a synchronous one). Endpoints: `POST /api/ask {"question"}` (3–300 chars) → 202 `{"id"}`; `GET /api/ask/{id}/events` (`text/event-stream`, events `stage` then `result`); `GET /api/ask/{id}` → `{id, question, status, result, events}`; `GET /api/ask/samples` → 5 sample questions.
- Rules: unanswerable intent → `CANNOT_ANSWER` with its reason and no facts; no facts → `CANNOT_ANSWER`, reason `"No sales match that selection"`; charts are the trend series of TREND/COMPARE steps; provider `offline`; a template draft that fails verification → `FAILED` (a bug, surfaced, never published).

- [ ] **Step 1: Write the failing tests**

```java
// TemplateComposerTest
templateDraftsAlwaysVerify()      // facts from InsightService.insights(none) on grid and on spike → Verifier passes
// AskPipelineTest (AbstractAppTest)
comparesTwoTowns()                // "Compare Bishan and Ang Mo Kio prices in 2024" → COMPLETED; a COMPARE fact with BISHAN 729,500 and ANG MO KIO 529,500; verification passed; provider "offline"
stagesInOrder()                   // stages == [understand, plan, compute, draft, verify, publish]
unknownPlaceCannotAnswer()        // "Prices in Sentosa" → CANNOT_ANSWER, facts empty, report null
zeroSaleSelectionCannotAnswer()   // "Bishan 4-room prices" → CANNOT_ANSWER, reason "No sales match that selection"
// AskRunStoreTest
evictsOldestBeyondMax()           // maxRuns 2, three runs → the first is gone
// AskApiTest
askLifecycle()                    // POST → 202 id; GET events → asyncStarted; asyncDispatch → body contains "event:stage" and "event:result"; GET /api/ask/{id} → $.status "COMPLETED"
questionValidation()              // "" and 301 chars → 400 ProblemDetail
unknownRunIs404()
heartbeatReachesOpenStreams()     // pipeline held on a latch; subscribe; askService.heartbeat(); release → body contains ":heartbeat"
```
- [ ] **Step 2:** `./mvnw -q test -Dtest='TemplateComposerTest,AskPipelineTest,AskRunStoreTest,AskApiTest'` → FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Same command → PASS; then `./mvnw test` → all PASS.
- [ ] **Step 5: Commit** `feat(ask): staged pipeline, run store, SSE stream`.

### Task 12: Claude as an optional provider

**Files:**
- Create: `ask/{LlmClient,LlmRequest,LlmReply,AnthropicLlmClient,LlmIntentParser,LlmDraftWriter}.java`
- Modify: `AskPipeline`, `AskConfig`, `backend/pom.xml` (`com.anthropic:anthropic-java:3.21.0`)
- Test: `ask/{LlmIntentParserTest,AskPipelineLlmTest}.java` (scripted `FakeLlmClient`, provider "fake")

**Interfaces:**
- Produces: `interface LlmClient { LlmReply complete(LlmRequest r); String provider(); String model(); }`; `record LlmRequest(String task, String system, String prompt, int maxTokens)` (task `intent`, `draft` or `revise`); `record LlmReply(String text, int inputTokens, int outputTokens)`; `LlmIntentParser(LlmClient, RuleBasedIntentParser, Supplier<Vocabulary>) implements IntentParser` (JSON → `Intent`; bad JSON, unknown towns or unknown flat types → rule-based result plus a warning); `LlmDraftWriter(LlmClient)` with `Draft draft(List<Fact>)` and `Draft revise(List<Fact>, Draft, Verification)` (JSON `{"claims":[{"text","facts":[ids]}]}`); `AnthropicLlmClient(AppProperties)`, a bean only when `ask.anthropic-api-key` is non-blank. Pipeline with an `LlmClient`: understand via `LlmIntentParser`; draft via the writer; verify; on failure revise once with `feedback(6)` (stage `revise`) and verify; on a second failure publish `TemplateComposer`'s draft with source `template-fallback` and the warning `"LLM draft failed verification twice; published the rule-based draft"`. Provider, model and summed tokens go into `AskResult`.

- [ ] **Step 1:** Invoke the `claude-api` skill. Take the model id and the Messages API call shape for SDK 3.21.0 from it, and set `app.ask.anthropic-model` in `application.yml`.
- [ ] **Step 2: Write the failing tests**

```java
llmIntentUsedWhenValid()                 // fake {"answerable":true,"towns":["BISHAN"],"analyses":["TREND"],...} → towns [BISHAN]
llmIntentWithUnknownTownFallsBack()      // fake towns ["ATLANTIS"] → rule-based intent; warnings non-empty
goodLlmDraftPublished()                  // faithful draft → report.source "llm:fake"; inputTokens == sum of fake replies
wrongDirectionTwiceFallsBackToTemplate() // draft says "fell 2.3%" for AMK's +2.32% twice → source "template-fallback"; verification passed; warning present
neverPublishesUnverifiedDraft()          // a wrong number in every LLM draft → every published claim passes Verifier
```
- [ ] **Step 3:** `./mvnw -q test -Dtest='LlmIntentParserTest,AskPipelineLlmTest'` → FAIL.
- [ ] **Step 4:** Implement.
- [ ] **Step 5:** Same command → PASS; `./mvnw test` → all PASS.
- [ ] **Step 6: Commit** `feat(ask): optional Claude provider with revise-once and template fallback`.

### Task 13: Backend quality gates

**Files:**
- Create: `RealSnapshotTest.java`, `PerformanceTest.java`, `ArchitectureTest.java` (under `src/test/java/io/github/arianshi/hdb/`), `scripts/spotcheck.py`
- Modify: `backend/pom.xml` (JaCoCo 0.8.13: `prepare-agent`, `report`, `check` with LINE COVEREDRATIO ≥ 0.85 bound to `verify`, excluding `HdbApplication`)

**Interfaces:**
- Consumes: the real classpath snapshot (these tests do not import `TestDataConfig`).

- [ ] **Step 1: Write the tests**

```java
// RealSnapshotTest (@SpringBootTest, app.live-data=false)
loadsRealSnapshot()        // rows > 240,000; dropped / rowsIn < 0.01 (if higher: record the real share and reason in docs/notes-data.md and set the bound to it rounded up); towns ≥ 20; latestMonth == manifest month; latestMonthPartial == (manifest retrieval month == latestMonth)
headlineNumbersAreSane()   // overall median price in [300,000, 1,000,000]; yoyPct in [-30, 30]
// PerformanceTest
filteredQueriesAreFast()   // 20 summary + trend calls with mixed filters finish in < 10 s
// ArchitectureTest (ArchUnit)
dependenciesPointInward()  // ingest → no other hdb package except the root; data ↛ analytics, insights, ask, web; analytics ↛ insights, ask, web; insights ↛ ask, web; nothing depends on web
```
- [ ] **Step 2:** `./mvnw verify` → tests PASS and the JaCoCo check passes. If coverage is below 85 %, add behaviour tests for the uncovered branches named in `target/site/jacoco/index.html`, then re-run.
- [ ] **Step 3: Spot-check:** `python3 -I scripts/spotcheck.py backend/src/main/resources/snapshots/hdb_resale_2017-onwards.csv.gz` prints the median resale price of the last 12 complete months and of ANG MO KIO 4 ROOM over the same window, computed independently. Compare with `/api/summary` on a local run; record both pairs in `docs/notes-data.md`.
- [ ] **Step 4: Commit** `test(backend): real-data, performance, architecture tests; coverage gate`.

### Task 14: Frontend explorer

**Files:**
- Create: `frontend/` from the template's `package.json` (renamed `analyse-sg-hdb-frontend`, same versions; lockfile regenerated by `npm install`), `tsconfig.json`, `eslint.config.mjs`, `next.config.ts`, `vitest.config.ts`, `vitest.setup.ts`, `src/app/globals.css`; new `src/lib/{types,api,filters,format,charts}.ts`, `src/hooks/useExplorer.ts`, `src/components/{Nav,FilterPanel,KpiRow,ChartCard,TrendChart,RankingChart,HistogramChart,LeaseChart,StoreyChart,TransactionsTable,EmptyState,ErrorBanner}.tsx`, `src/app/{layout,page}.tsx`
- Test: `src/__tests__/{lib.test.ts,explorer.test.tsx}`

**Interfaces:**
- Consumes: the Task 7 endpoints and JSON shapes (mirrored in `types.ts`).
- Produces: `type Filters = { towns: string[]; flatTypes: string[]; flatModels: string[]; storeyRanges: string[]; from?: string; to?: string; priceMin?: number; priceMax?: number }`; `toQuery(f: Filters, extra?: Record<string, string | number>): string` (repeated keys, empties omitted, backend param names); `API_URL = (process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8080").replace(/\/$/, "")`, where an empty value means same origin; the `api.ts` functions `getMeta, getSummary, getTrend, getRanking, getDistribution, getLeaseEffect, getStoreyPremium, getTransactions, transactionsCsvUrl, getInsights, askQuestion, askEventsUrl, getAskRun, getSamples`; `format.ts` with `sgd`, `pct`, `monthLabel` (same rules as the backend `Format`); `useExplorer(f)` → `{ meta, summary, trend, ranking, histogram, lease, storey, page, loading, error }` (parallel fetches, stale requests aborted). `ChartCard` renders a one-line text summary and a "Show table" toggle as the chart's text alternative.

- [ ] **Step 1: Write the failing tests**

```ts
toQueryRepeatsAndOmits()  // {towns:["ANG MO KIO","BISHAN"], flatTypes:[], from:"2024-01"} → "town=ANG+MO+KIO&town=BISHAN&from=2024-01"
formatMatchesBackend()    // sgd(529500)="S$530,000"; sgd(5295)="S$5,295"; sgd(1254000)="S$1.25M"; pct(-6.8,true)="-6.8%"; monthLabel("2024-12")="Dec 2024"
trendToChartData()        // two series → one row per month with a column per series
filterPanelEmitsChange()  // choosing BISHAN → onChange({...towns:["BISHAN"]})
showsEmptyStateWhenNothingMatches() // summary.transactions 0 → "No sales match these filters", no charts
showsErrorBanner()        // a rejected fetch → role="alert"
tableSortCallsBack()      // click the "Price" header → onSort("price","desc")
partialMonthIsLabelled()  // meta.latestMonthPartial → KPI row shows "Dec 2026 (partial)"
chartHasTextAlternative() // ChartCard shows its summary line; "Show table" reveals a table
```
- [ ] **Step 2:** `cd frontend && npm install && npm test` → FAIL.
- [ ] **Step 3:** Implement (reuse the template's `ChartCard`, `StatusBadge` styling and `format` patterns where they fit).
- [ ] **Step 4:** `npm run lint && npm run typecheck && npm test && npm run build` → all succeed.
- [ ] **Step 5: Commit** `feat(frontend): explorer with filters, KPIs, charts and table`.

### Task 15: Frontend insights and Ask

**Files:**
- Create: `src/app/insights/page.tsx`, `src/app/ask/page.tsx`, `src/components/{InsightCard,AskForm,StageTimeline,ReportView,FactList,VerificationBadge,ProviderBar,CannotAnswer}.tsx`, `src/hooks/useAskStream.ts`
- Test: `src/__tests__/{insights.test.tsx,ask.test.tsx}`

**Interfaces:**
- Consumes: Task 14 `api.ts`; Task 8 and Task 11 JSON shapes.
- Produces: `useAskStream(id: string | null)` → `{ events, result, error, done }`. It opens `EventSource(askEventsUrl(id))`: `stage` events append and `result` sets the result and closes. An error before `result` sets `error` to `"Connection lost"` and polls `getAskRun(id)` every 2 s until done.

- [ ] **Step 1: Write the failing tests**

```ts
streamCollectsStagesAndResult() // mock EventSource: 2 stage + result → events.length 2, done true
streamFallsBackToPolling()      // onerror → getAskRun polled → result set
reportShowsClaimsWithCitations()// claims render with fact chips that link to the fact list
cannotAnswerShowsReason()       // status CANNOT_ANSWER → reason shown, no report
insightCardShowsCaveat()        // a caveat is visible on the card
samplesFillQuestion()           // clicking a sample fills the input
```
- [ ] **Step 2:** `npm test` → FAIL.
- [ ] **Step 3:** Implement (adapt the template's `AgentTimeline`, `FactRefs`, `ProviderBar`).
- [ ] **Step 4:** `npm run lint && npm run typecheck && npm test && npm run build` → all succeed.
- [ ] **Step 5: Commit** `feat(frontend): insights page and streamed Ask page`.

### Task 16: Single image, local run, CI

**Files:**
- Create: `Dockerfile`, `.dockerignore`, `docker-compose.yml`, `Makefile`, `scripts/smoke.sh`, `.github/workflows/ci.yml`

**Interfaces:**
- Produces: `Dockerfile` stages: `node:22-bookworm-slim` (`npm ci`, `NEXT_OUTPUT=export NEXT_PUBLIC_API_URL= npm run build`) → `eclipse-temurin:21-jdk` (copy `backend/`, copy `out/` to `src/main/resources/static/`, `./mvnw -B -DskipTests package`) → `eclipse-temurin:21-jre` (user 10001, `/app/app.jar`, `APP_RUNTIME_DIR=/var/app`, `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75 -Djava.io.tmpdir=/tmp`, `EXPOSE 8080`). `Makefile` targets: `test`, `backend`, `frontend` (dev server against :8080), `web-export` (export and copy into the backend's static dir), `run` (web-export, package, `java -jar`), `run-https` (as `run`, but first generates `var/tls/cert.pem` and `var/tls/key.pem` with `openssl req -x509 -newkey rsa:2048 -nodes -days 30 -subj "/CN=localhost"` when missing, then starts the jar with `--server.port=8443 --server.ssl.bundle=local --spring.ssl.bundle.pem.local.keystore.certificate=file:var/tls/cert.pem --spring.ssl.bundle.pem.local.keystore.private-key=file:var/tls/key.pem`), `smoke`. `scripts/smoke.sh [--insecure] BASE_URL` (`--insecure` passes `-k` to curl, for the self-signed local certificate) prints PASS/FAIL per check and exits non-zero on any failure. Checks: readiness UP; `/api/meta` rows > 0; `/api/summary` transactions > 0; `/api/insights` non-empty; `/`, `/insights`, `/ask` return HTML 200; `POST /api/ask` then `GET /api/ask/{id}` reaches `COMPLETED` within 30 s. `ci.yml`: backend `./mvnw -B verify` (Temurin 21), frontend lint/typecheck/test/build (Node 22), infra `terraform fmt -check` + `validate`; a header comment says it has never run (account billing lock since 2026-11-06).

- [ ] **Step 1:** Write `scripts/smoke.sh` and the `Makefile`.
- [ ] **Step 2:** `make run` in the background; wait for readiness; `make smoke` → every check PASS. Stop the server. Then `make run-https` in the background and `scripts/smoke.sh --insecure https://localhost:8443` → every check PASS. Stop it.
- [ ] **Step 3:** Write `Dockerfile`, `.dockerignore`, `docker-compose.yml`, `ci.yml`. The image is built for the first time on the EKS cluster (Kaniko Job) in Task 19; do not claim it works before then.
- [ ] **Step 4: Commit** `build: single image, local run, smoke script, CI workflow (unexecuted)`.

### Task 17: Terraform for AWS

**Files:**
- Create: `infra/terraform/{versions,variables,vpc,eks,ecr,build,cdn,outputs}.tf`, starting from `~/AI-OS/Projects/workflow-tracker/deploy/terraform/{versions,main,build}.tf`

**Interfaces:**
- Produces: variables `region` ("ap-southeast-1"), `name` ("analyse-sg-hdb"), `kubernetes_version` (newest EKS-supported version), `node_instance_type` ("t3.medium"), `node_count` (2), `vpc_cidr` ("10.42.0.0/16"); provider default tags `project = "analyse-sg-hdb"`, `managed-by = "terraform"`. VPC module `~> 6.0` (2 AZs, public and private subnets, single NAT). EKS module `~> 21.0` (public endpoint, creator admin, one managed node group in private subnets). ECR `analyse-sg-hdb` (`force_delete = true`, scan on push, keep the last 10 images). Build (`build.tf`; no CodeBuild, since every CodeBuild concurrency quota in this account is 0): S3 source bucket (`force_destroy = true`, public access blocked, versioning off) and an IRSA role `analyse-sg-hdb-builder` for the in-cluster image builder, trusted by the cluster's OIDC provider for service account `system:serviceaccount:analyse-sg-hdb-build:builder`, with ECR `GetAuthorizationToken` on `*`, layer upload/`PutImage`/`BatchGetImage` on the `analyse-sg-hdb` repository, and S3 `GetObject` on `<bucket>/source/*`. CDN (`cdn.tf`): variable `origin_domain_name` (default `""`; the load balancer hostname, set on the second apply); `random_password.origin_secret` (32 characters, no specials, always created); `aws_cloudfront_distribution.app` with `count = var.origin_domain_name == "" ? 0 : 1`, `comment = "analyse-sg-hdb"`: one custom origin (`origin_domain_name`, `http-only`, port 80, `origin_read_timeout = 60`, custom header `X-Origin-Verify` = the secret); default behaviour `viewer_protocol_policy = "redirect-to-https"`, all seven methods allowed, GET/HEAD cached, managed policies looked up by name (`Managed-CachingDisabled`, `Managed-AllViewerExceptHostHeader`, `Managed-SecurityHeadersPolicy`), `compress = true`; `viewer_certificate { cloudfront_default_certificate = true }`; `price_class = "PriceClass_200"`; no geo restriction. Outputs `region`, `cluster_name`, `kubeconfig_command`, `ecr_repository_url`, `source_bucket`, `builder_role_arn`, `cloudfront_domain` (`""` until the distribution exists), `origin_secret` (sensitive).

- [ ] **Step 1:** Write the files.
- [ ] **Step 2:** `terraform -chdir=infra/terraform fmt -check && terraform -chdir=infra/terraform init && terraform -chdir=infra/terraform validate` → "Success! The configuration is valid."
- [ ] **Step 3:** `terraform -chdir=infra/terraform plan -out=tfplan` (read-only) → "N to add, 0 to change, 0 to destroy", with no CloudFront distribution. Then `terraform -chdir=infra/terraform plan -var origin_domain_name=example.ap-southeast-1.elb.amazonaws.com` (read-only) → the same plus one `aws_cloudfront_distribution.app[0]`. Keep the summaries for Task 19; do not commit plan files.
- [ ] **Step 4: Commit** `infra: Terraform for VPC, EKS, ECR, CodeBuild`.

### Task 18: Kubernetes manifests and in-cluster build

**Files:**
- Create: `deploy/k8s/{kustomization,namespace,configmap,deployment,service}.yaml`, `deploy/k8s/build/{builder,test-job,image-job}.yaml`, `deploy/build-in-cluster.sh` (adapted from `~/AI-OS/Projects/workflow-tracker/deploy/build-in-cluster.sh` and its `deploy/k8s/build/`)

**Interfaces:**
- Produces: namespace `analyse-sg-hdb`; Deployment `analyse-sg-hdb`, container `app`, 1 replica, image placeholder `analyse-sg-hdb:replace-me`, port 8080; `envFrom` ConfigMap `analyse-sg-hdb-config` (`APP_LIVE_DATA=true`, `APP_RUNTIME_DIR=/var/app`) and the optional Secret `analyse-sg-hdb-secrets` (`APP_REFRESH_API_KEY`, `APP_SECURITY_ORIGIN_SECRET`, `ANTHROPIC_API_KEY`). Security context: non-root, uid 10001, read-only root filesystem, no privilege escalation, drop ALL. `emptyDir` at `/tmp` (DuckDB extracts its native library there) and `/var/app`. `startupProbe` on `/actuator/health/liveness` (period 5 s, failureThreshold 36), `livenessProbe` the same path, `readinessProbe` on `/actuator/health/readiness`. Requests: CPU 250m, memory 1Gi; limit memory 1536Mi. Service `LoadBalancer` 80 → 8080. `deploy/k8s/kustomization.yaml` covers only the app manifests; `deploy/k8s/build/` is applied by the build script. `build/builder.yaml`: namespace `analyse-sg-hdb-build` and ServiceAccount `builder` (the script annotates it with `eks.amazonaws.com/role-arn` = the `builder_role_arn` output). `build/test-job.yaml`: a Job with `backoffLimit: 0` whose init containers run in order — `fetch` (`amazon/aws-cli`: downloads `s3://__BUCKET__/source/__TAG__.tar.gz` into an `emptyDir` and unpacks it), `backend-test` (`eclipse-temurin:21-jdk`, `./mvnw -B -ntp verify` in `backend/`), `frontend-test` (`node:22-bookworm-slim`, `npm ci`, lint, typecheck, test in `frontend/`) — and a no-op main container `done`; memory request 2Gi, limit 3Gi. `build/image-job.yaml`: a Job with `backoffLimit: 0`; init container `fetch` as above, then Kaniko (`gcr.io/kaniko-project/executor`, version pinned) with `--context=dir:///workspace`, `--destination=__ECR__:__TAG__`, `--cache=false`; memory request 2Gi, limit 3Gi. `build-in-cluster.sh`: refuses uncommitted changes; tag `<short-sha>-<UTC yyyymmddHHMMSS>` (ECR tags are immutable, so every run needs a fresh tag); `git archive` of `HEAD` → `s3://<source_bucket>/source/<tag>.tar.gz`; applies `builder.yaml` and annotates the service account; runs the test Job, then (only if it succeeded) the image Job, waiting on each and printing logs on failure; prints `Pushed: <repo>@<digest>` (digest from `aws ecr describe-images` by tag). Placeholders `__TAG__`, `__BUCKET__`, `__ECR__` are substituted with `sed` before `kubectl apply`.

- [ ] **Step 1:** Write the files.
- [ ] **Step 2:** `kubectl kustomize deploy/k8s` renders without errors (client-side, no cluster); `bash -n deploy/build-in-cluster.sh` → no output; each of `build/*.yaml` rendered with the `sed` placeholders passes `kubectl apply --dry-run=client --validate=false -f -`.
- [ ] **Step 3: Commit** `deploy: Kubernetes manifests, in-cluster test and image jobs`.

### Task 19: Deploy, verify, destroy (needs Arian's go-ahead)

**Files:**
- Modify: `docs/DEPLOYMENT.md` (results section)

- [ ] **Step 1: Quotas:** `aws ec2 describe-addresses --query 'length(Addresses)'`, `aws ec2 describe-vpcs --query 'length(Vpcs)'` and the EIP quota (`aws service-quotas get-service-quota --service-code ec2 --quota-code L-0263D0A3`). Expected: room for at least 1 EIP and 1 VPC; otherwise stop and tell Arian.
- [ ] **Step 2:** Re-run `terraform plan -out=tfplan`. Show Arian: the resource count, roughly US$0.30/hour while up (CloudFront adds cents for a demo), two applies (the second adds CloudFront once the load balancer exists), about 30 minutes in all, and teardown at the end.
- [ ] **Step 3: STOP.** Ask Arian for an explicit go-ahead to apply. Do nothing further without it.
- [ ] **Step 4:** `terraform -chdir=infra/terraform apply tfplan`; run the `kubeconfig_command` output; `kubectl config current-context` must contain `analyse-sg-hdb` (never `workflow-tracker`).
- [ ] **Step 5:** `deploy/build-in-cluster.sh` → `Pushed: …@sha256:…` (the test Job runs every backend and frontend test first; a failing test stops before any push). Fix and commit any build failure, then re-run (the script makes a fresh tag each run).
- [ ] **Step 6:** `kubectl apply -k deploy/k8s`; `kubectl -n analyse-sg-hdb create secret generic analyse-sg-hdb-secrets --from-literal=APP_REFRESH_API_KEY=$(openssl rand -hex 16) --from-literal=APP_SECURITY_ORIGIN_SECRET=$(terraform -chdir=infra/terraform output -raw origin_secret)`; `kubectl -n analyse-sg-hdb set image deployment/analyse-sg-hdb app=<repo>@<digest>`; `kubectl -n analyse-sg-hdb rollout status deployment/analyse-sg-hdb`.
- [ ] **Step 7:** Get the load balancer hostname. Second apply: `terraform -chdir=infra/terraform apply -var origin_domain_name=<hostname>`; wait until `aws cloudfront get-distribution` reports `Deployed`. Then `scripts/smoke.sh https://<cloudfront_domain>` → all PASS; `curl -sI http://<cloudfront_domain>/` → 301 to `https://`; `curl -s -o /dev/null -w '%{http_code}' http://<hostname>/api/meta` → 403; `curl -N` the events URL of a new Ask run over https shows `event:result`. Record pod restarts and memory use (`kubectl top` if available, otherwise the container's limits and the absence of OOMKilled).
- [ ] **Step 8:** Write the results into `docs/DEPLOYMENT.md`: date, EKS version, image digest, smoke output, timings, observations.
- [ ] **Step 9: Teardown:** `kubectl delete -k deploy/k8s`; wait until no load balancer for the cluster remains (`aws elb describe-load-balancers`, `aws elbv2 describe-load-balancers`); then `terraform -chdir=infra/terraform destroy -var origin_domain_name=<hostname>` → "Destroy complete!" (deleting the distribution can take several minutes).
- [ ] **Step 10: Leftovers:** `aws resourcegroupstaggingapi get-resources --tag-filters Key=project,Values=analyse-sg-hdb` → empty. EBS volumes tagged `kubernetes.io/cluster/analyse-sg-hdb` → none. Log group `/aws/eks/analyse-sg-hdb/cluster` → none (EKS can re-create it during teardown: delete it if present). The EKS KMS key stays `PendingDeletion` for 7 days (AWS-enforced): expected, record its alias in the results. `aws eks list-clusters` → only `workflow-tracker`. `aws cloudfront list-distributions` → no distribution with comment `analyse-sg-hdb`.
- [ ] **Step 11: Commit** `docs: record EKS deployment, verification and teardown`.

### Task 20: Documentation and handover

**Files:**
- Create: `README.md`, `ARCHITECTURE.md`, `DATA_SOURCES.md`, `TESTING.md`, `docs/DEPLOYMENT.md` (full), `docs/API.md` (only if springdoc was removed in Task 7)
- Modify: delete `docs/notes-data.md` after folding it into `DATA_SOURCES.md` and `TESTING.md`

- [ ] **Step 1:** Write the docs per spec section 7.
  - README: what it is; quick start (JDK 21+, Node 20+, `make run` → http://localhost:8080; dev mode); tests (`make test` with the real counts from the last runs); data (dataset, snapshot, live mode); Ask (offline default, optional Claude); AWS summary with the deploy-and-destroy date and cost, and how traffic is encrypted (CloudFront HTTPS, the origin header, the accepted plain-HTTP leg inside AWS, local `make run-https`).
  - README verification status table: ran locally, ran in the cluster's test Job, deployed on EKS on <date>, never executed (GitHub Actions; Docker Compose on a local Docker; the real Claude provider unless a key was used).
  - README limits and next steps: single replica, no auth, no custom domain (CloudFront's default certificate allows TLS 1.0 and cannot be raised without a custom domain, which would let you require TLS 1.2+), the CloudFront-to-load-balancer hop is plain HTTP inside AWS, local Terraform state. Credits: the template, the HDB licence.
- [ ] **Step 2:** `make test` → all pass; `git status` clean; `git grep -nE 'AKIA[0-9A-Z]{16}|sk-ant-|ANTHROPIC_API_KEY=.+'` → no output.
- [ ] **Step 3: Commit** `docs: README, architecture, data sources, testing, deployment`.
- [ ] **Step 4: Handover:** ask Arian for repo visibility and name (default: private `arianshi/analyse-sg-hdb`, reviewers invited). Only after his answer: `gh repo create`, push `main`, and give him the link.
