import { toQuery, type Filters } from "./filters";
import type {
  AskRun,
  Fact,
  GroupBy,
  Histogram,
  LeaseEffect,
  Meta,
  Metric,
  ProblemDetail,
  RankMetric,
  Ranking,
  Series,
  SortKey,
  SortOrder,
  StoreyStat,
  Summary,
  TransactionsPage,
} from "./types";

// An empty NEXT_PUBLIC_API_URL means the backend serves this page, so the API is on the same origin.
export const API_URL = (process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8080").replace(/\/$/, "");

/** Rows per page of the transactions table, and how many towns or flat types a grouped trend draws. */
export const PAGE_SIZE = 25;
export const TREND_TOP = 5;

/** A request the API refused, or could not be made (status 0). The message is fit to show to a user. */
export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
  ) {
    super(message);
    this.name = "ApiError";
  }
}

const isAbort = (e: unknown) => typeof e === "object" && e !== null && (e as { name?: unknown }).name === "AbortError";

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  // Content-Type only when there is a body: on a GET it would make a cross-origin dev request need a preflight.
  const headers = new Headers(init.headers);
  headers.set("accept", "application/json");
  if (init.body !== undefined) headers.set("content-type", "application/json");

  let res: Response;
  try {
    res = await fetch(`${API_URL}${path}`, { ...init, headers });
  } catch (e) {
    if (isAbort(e)) throw e; // the caller cancelled it: not a failure to report
    throw new ApiError(0, `Cannot reach the API${API_URL ? ` at ${API_URL}` : ""}. Is the backend running?`);
  }
  if (!res.ok) {
    const problem = (await res.json().catch(() => null)) as ProblemDetail | null; // a gateway may answer with HTML
    throw new ApiError(res.status, problem?.detail || problem?.title || `Request failed (${res.status})`);
  }
  try {
    return (res.status === 204 ? undefined : await res.json()) as T;
  } catch (e) {
    if (isAbort(e)) throw e;
    throw new ApiError(res.status, "The API sent a response that could not be read.");
  }
}

const get = <T>(path: string, signal?: AbortSignal) => request<T>(path, { signal });

/** "?a=1&b=2", or "" when there is nothing to send. */
function qs(f: Filters, extra?: Record<string, string | number>): string {
  const q = toQuery(f, extra);
  return q ? `?${q}` : "";
}

// ---- Explorer ---------------------------------------------------------------------------------------------------

export type TrendOptions = { metric?: Metric; groupBy?: GroupBy; top?: number };
export type RankingOptions = { metric?: RankMetric; windowMonths?: number; compareYears?: number };
export type TransactionsOptions = { sort?: SortKey; order?: SortOrder; page?: number; size?: number };

export const getMeta = (signal?: AbortSignal) => get<Meta>("/api/meta", signal);

export const getSummary = (f: Filters, signal?: AbortSignal) => get<Summary>(`/api/summary${qs(f)}`, signal);

export const getTrend = (
  f: Filters,
  { metric = "MEDIAN_PRICE", groupBy = "NONE", top = TREND_TOP }: TrendOptions = {},
  signal?: AbortSignal,
) => get<Series[]>(`/api/trend${qs(f, { metric, groupBy, top })}`, signal);

export const getRanking = (
  f: Filters,
  { metric = "MEDIAN_PRICE", windowMonths = 12, compareYears = 5 }: RankingOptions = {},
  signal?: AbortSignal,
) => get<Ranking>(`/api/towns/ranking${qs(f, { metric, windowMonths, compareYears })}`, signal);

export const getDistribution = (f: Filters, bins = 30, signal?: AbortSignal) =>
  get<Histogram>(`/api/distribution${qs(f, { bins })}`, signal);

export const getLeaseEffect = (f: Filters, binYears = 10, signal?: AbortSignal) =>
  get<LeaseEffect>(`/api/lease-effect${qs(f, { binYears })}`, signal);

export const getStoreyPremium = (f: Filters, signal?: AbortSignal) => get<StoreyStat[]>(`/api/storey-premium${qs(f)}`, signal);

export const getTransactions = (
  f: Filters,
  { sort = "month", order = "desc", page = 1, size = PAGE_SIZE }: TransactionsOptions = {},
  signal?: AbortSignal,
) => get<TransactionsPage>(`/api/transactions${qs(f, { sort, order, page, size })}`, signal);

/** The CSV of every sale matching the filters. A link target, not a fetch: the browser downloads it. */
export const transactionsCsvUrl = (f: Filters) => `${API_URL}/api/transactions.csv${qs(f)}`;

// ---- Insights and Ask -------------------------------------------------------------------------------------------

export const getInsights = (f: Filters, signal?: AbortSignal) => get<Fact[]>(`/api/insights${qs(f)}`, signal);

export const getSamples = (signal?: AbortSignal) => get<string[]>("/api/ask/samples", signal);

export const askQuestion = (question: string, signal?: AbortSignal) =>
  request<{ id: string }>("/api/ask", { method: "POST", body: JSON.stringify({ question }), signal });

/** The Server-Sent Events stream of a run: `stage` events, then one `result`. Opened with EventSource. */
export const askEventsUrl = (id: string) => `${API_URL}/api/ask/${encodeURIComponent(id)}/events`;

export const getAskRun = (id: string, signal?: AbortSignal) => get<AskRun>(`/api/ask/${encodeURIComponent(id)}`, signal);
