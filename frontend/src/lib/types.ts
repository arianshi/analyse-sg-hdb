// The backend's JSON, field for field (the Java records' component names). A YearMonth is "YYYY-MM"; an Instant is an
// ISO-8601 string; a Double the backend may not know is null. Errors are RFC 9457 problems (see ProblemDetail).

export type YearMonth = string;

// ---- Explorer ---------------------------------------------------------------------------------------------------

export type ProvenanceMode = "LIVE" | "CACHE" | "SNAPSHOT";

export interface Provenance {
  mode: ProvenanceMode;
  degraded: boolean;
  datasetId: string;
  url: string;
  retrievedAt: string;
  sha256: string;
  licence: string;
  notes: string[];
}

export interface DqReport {
  rowsIn: number;
  rowsOut: number;
  /** Rows dropped or noted, by code (DUPLICATE_ROW, INVALID_PRICE, ...); zero counts may be missing. */
  counts: Record<string, number>;
  examples: string[];
}

export interface Meta {
  towns: string[];
  flatTypes: string[];
  flatModels: string[];
  storeyRanges: string[];
  firstMonth: YearMonth;
  latestMonth: YearMonth;
  lastCompleteMonth: YearMonth;
  latestMonthPartial: boolean;
  priceMin: number;
  priceMax: number;
  rows: number;
  provenance: Provenance;
  dataQuality: DqReport;
}

export interface Summary {
  transactions: number;
  medianPrice: number | null;
  medianPsm: number | null;
  yoyPct: number | null;
  latestMonth: YearMonth | null;
  latestMonthPartial: boolean;
}

export type Metric = "MEDIAN_PRICE" | "MEDIAN_PSM" | "COUNT";
/** The two measures a town ranking can use. */
export type RankMetric = "MEDIAN_PRICE" | "MEDIAN_PSM";
export type GroupBy = "NONE" | "TOWN" | "FLAT_TYPE";

export interface Point {
  month: YearMonth;
  value: number | null;
  n: number;
  /** True for the month still in progress. */
  partial: boolean;
}

export interface Series {
  /** "All" when not grouped, else the (upper-case) town or flat type. */
  name: string;
  points: Point[];
}

export interface Window {
  from: YearMonth;
  to: YearMonth;
}

export interface TownRank {
  town: string;
  value: number;
  n: number;
  rank: number;
  previousRank: number | null;
  changePct: number | null;
}

export interface Ranking {
  metric: string;
  current: Window;
  previous: Window;
  minSample: number;
  towns: TownRank[];
}

export interface HistogramBin {
  lo: number;
  hi: number;
  count: number;
}

export interface Histogram {
  bins: HistogramBin[];
  total: number;
}

export interface LeaseBin {
  loYears: number;
  hiYears: number;
  medianPsm: number | null;
  n: number;
}

export interface LeaseEffect {
  bins: LeaseBin[];
  correlation: number | null;
}

export interface StoreyStat {
  storeyRange: string;
  storeyMid: number;
  medianPsm: number | null;
  n: number;
}

export interface SaleRow {
  month: YearMonth;
  town: string;
  flatType: string;
  block: string;
  streetName: string;
  storeyRange: string;
  floorAreaSqm: number;
  flatModel: string;
  leaseCommenceYear: number;
  remainingLeaseMonths: number | null;
  resalePrice: number;
  pricePerSqm: number;
}

export interface TransactionsPage {
  rows: SaleRow[];
  total: number;
  page: number;
  size: number;
}

export type SortKey = "month" | "price" | "psm" | "area" | "town" | "lease";
export type SortOrder = "asc" | "desc";

// ---- Insights ---------------------------------------------------------------------------------------------------

export type FactKind =
  "GROWTH" | "TOP_TOWNS" | "CHEAPEST_TOWNS" | "RISERS" | "COMPARE" | "LEASE" | "STOREY" | "ANOMALIES" | "RECORD";

export type Unit = "SGD" | "SGD_PER_SQM" | "PCT" | "COUNT" | "RATIO" | "YEARS";

export interface FactValue {
  value: number;
  unit: Unit;
  /** The value as the statement prints it (for example "S$530,000"). */
  display: string;
}

export interface Fact {
  id: string;
  kind: FactKind;
  statement: string;
  values: Record<string, FactValue>;
  /** null means all. */
  scope: { town: string | null; flatType: string | null };
  period: Window;
  sources: string[];
  caveats: string[];
  importance: number;
}

// ---- Ask --------------------------------------------------------------------------------------------------------

export type AskStatus = "RUNNING" | "COMPLETED" | "CANNOT_ANSWER" | "FAILED";
export type AskStage = "understand" | "plan" | "compute" | "draft" | "revise" | "verify" | "publish";

export interface AskEvent {
  seq: number;
  stage: AskStage;
  message: string;
  data: Record<string, unknown>;
  at: string;
}

export interface Intent {
  answerable: boolean;
  reason: string | null;
  towns: string[];
  flatTypes: string[];
  yearFrom: number | null;
  yearTo: number | null;
  measure: "PRICE" | "PRICE_PER_SQM";
  analyses: string[];
}

export interface Claim {
  text: string;
  factIds: string[];
}

export interface VerificationIssue {
  claim: number;
  type: string;
  detail: string;
}

export interface AskResult {
  status: AskStatus;
  question: string;
  intent: Intent | null;
  facts: Fact[];
  report: { claims: Claim[]; source: string } | null;
  verification: { passed: boolean; issues: VerificationIssue[] } | null;
  charts: Series[];
  data: { mode: ProvenanceMode; degraded: boolean; retrievedAt: string; rowsIn: number; rowsOut: number };
  provider: string;
  model: string | null;
  inputTokens: number | null;
  outputTokens: number | null;
  warnings: string[];
  reason: string | null;
}

export interface AskRun {
  id: string;
  question: string;
  status: AskStatus;
  result: AskResult | null;
  events: AskEvent[];
}

// ---- Errors -----------------------------------------------------------------------------------------------------

/** An RFC 9457 problem as Spring's ProblemDetail serialises it. */
export interface ProblemDetail {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
}
