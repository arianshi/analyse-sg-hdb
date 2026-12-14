import { vi } from "vitest";
import { EMPTY_FILTERS, type Filters } from "@/lib/filters";
import type { Histogram, LeaseEffect, Meta, Ranking, SaleRow, Series, StoreyStat, Summary, TransactionsPage } from "@/lib/types";

export const filters = (over: Partial<Filters> = {}): Filters => ({ ...EMPTY_FILTERS, ...over });

/** A small, internally consistent stand-in for the real data: Dec 2026 is the month in progress. */
export const META: Meta = {
  towns: ["ANG MO KIO", "BISHAN", "KALLANG/WHAMPOA", "PUNGGOL"],
  flatTypes: ["3 ROOM", "4 ROOM", "5 ROOM", "EXECUTIVE"],
  flatModels: ["IMPROVED", "MODEL A", "NEW GENERATION"],
  storeyRanges: ["01 TO 03", "04 TO 06", "07 TO 09"],
  firstMonth: "2017-01",
  latestMonth: "2026-12",
  lastCompleteMonth: "2026-11",
  latestMonthPartial: true,
  priceMin: 140000,
  priceMax: 1818000,
  rows: 246582,
  provenance: {
    mode: "SNAPSHOT",
    degraded: false,
    datasetId: "d_8b84c4ee58e3cfc0ece0d773c8ca6abc",
    url: "https://api-open.data.gov.sg/v1/public/api/datasets/d_8b84c4ee58e3cfc0ece0d773c8ca6abc/poll-download",
    retrievedAt: "2026-12-13T16:03:37Z",
    sha256: "0".repeat(64),
    licence: "Singapore Open Data Licence v1.0",
    notes: [],
  },
  dataQuality: { rowsIn: 246901, rowsOut: 246582, counts: { DUPLICATE_ROW: 319 }, examples: [] },
};

export const SUMMARY: Summary = {
  transactions: 246582,
  medianPrice: 629500,
  medianPsm: 6120.5,
  yoyPct: 1.9433,
  latestMonth: "2026-12",
  latestMonthPartial: true,
};

export const ZERO_SUMMARY: Summary = {
  transactions: 0,
  medianPrice: null,
  medianPsm: null,
  yoyPct: null,
  latestMonth: null,
  latestMonthPartial: false,
};

const point = (month: string, value: number | null, n = 2000, partial = false) => ({ month, value, n, partial });

export const TREND: Series[] = [
  {
    name: "All",
    points: [
      point("2026-06", 610000),
      point("2026-07", 615000),
      point("2026-08", 620000),
      point("2026-09", 622500),
      point("2026-10", 625000),
      point("2026-11", 629500),
      point("2026-12", 631000, 935, true),
    ],
  },
];

/** Two towns that cover different months, to check the merge into one row per month. */
export const TREND_BY_TOWN: Series[] = [
  {
    name: "BISHAN",
    points: [point("2026-10", 880000), point("2026-11", 890000), point("2026-12", 900000, 40, true)],
  },
  {
    name: "ANG MO KIO",
    points: [point("2026-09", 600000), point("2026-10", 610000), point("2026-11", 620000)],
  },
];

export const RANKING: Ranking = {
  metric: "MEDIAN_PRICE",
  current: { from: "2025-12", to: "2026-11" },
  previous: { from: "2020-12", to: "2021-11" },
  minSample: 30,
  towns: [
    { town: "BISHAN", value: 880000, n: 320, rank: 1, previousRank: 2, changePct: 38.5 },
    { town: "KALLANG/WHAMPOA", value: 850000, n: 410, rank: 2, previousRank: 1, changePct: 30 },
    { town: "ANG MO KIO", value: 640000, n: 480, rank: 3, previousRank: 3, changePct: 28.4 },
    { town: "PUNGGOL", value: 600000, n: 900, rank: 4, previousRank: null, changePct: null },
  ],
};

export const HISTOGRAM: Histogram = {
  bins: [
    { lo: 400000, hi: 500000, count: 10 },
    { lo: 500000, hi: 600000, count: 40 },
    { lo: 600000, hi: 700000, count: 90 },
    { lo: 700000, hi: 800000, count: 60 },
    { lo: 800000, hi: 900000, count: 20 },
  ],
  total: 220,
};

export const LEASE: LeaseEffect = {
  bins: [
    { loYears: 50, hiYears: 60, medianPsm: 4800, n: 100 },
    { loYears: 60, hiYears: 70, medianPsm: 5300, n: 400 },
    { loYears: 70, hiYears: 80, medianPsm: 5900, n: 600 },
    { loYears: 80, hiYears: 90, medianPsm: 6600, n: 500 },
    { loYears: 90, hiYears: 100, medianPsm: 7200, n: 300 },
  ],
  correlation: 0.46,
};

export const STOREY: StoreyStat[] = [
  { storeyRange: "01 TO 03", storeyMid: 2, medianPsm: 5500, n: 800 },
  { storeyRange: "04 TO 06", storeyMid: 5, medianPsm: 5600, n: 900 },
  { storeyRange: "07 TO 09", storeyMid: 8, medianPsm: 5750, n: 700 },
];

export const SALE: SaleRow = {
  month: "2026-11",
  town: "ANG MO KIO",
  flatType: "4 ROOM",
  block: "406",
  streetName: "ANG MO KIO AVE 10",
  storeyRange: "10 TO 12",
  floorAreaSqm: 92,
  flatModel: "NEW GENERATION",
  leaseCommenceYear: 1979,
  remainingLeaseMonths: 633,
  resalePrice: 580000,
  pricePerSqm: 6304.35,
};

export const TRANSACTIONS: TransactionsPage = {
  rows: [
    SALE,
    { ...SALE, month: "2026-10", town: "KALLANG/WHAMPOA", block: "12A", resalePrice: 745000, remainingLeaseMonths: null },
  ],
  total: 2106,
  page: 1,
  size: 25,
};

/** What every endpoint answers when no sale matches: 200 with zeros, empties and nulls. */
export const NOTHING = {
  summary: ZERO_SUMMARY,
  trend: [] as Series[],
  ranking: { ...RANKING, towns: [] },
  histogram: { bins: [], total: 0 },
  lease: { bins: [], correlation: null },
  storey: [] as StoreyStat[],
  transactions: { rows: [], total: 0, page: 1, size: 25 },
};

export function jsonResponse(body: unknown, status = 200, type = "application/json"): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": type } });
}

/** A handler is a fixed body, or a function of the request (it may return a Response or a promise). */
type Handler = unknown | ((url: URL, init?: RequestInit) => unknown);

export type Call = { url: URL; init?: RequestInit };

/**
 * Stubs `fetch` with the explorer endpoints. `overrides` is keyed by path and replaces a default. A handler that
 * throws makes `fetch` reject (a network failure); one that returns a `Response` is passed through as it is.
 */
export function mockApi(overrides: Record<string, Handler> = {}) {
  const routes: Record<string, Handler> = {
    "/api/meta": META,
    "/api/summary": SUMMARY,
    "/api/trend": TREND,
    "/api/towns/ranking": RANKING,
    "/api/distribution": HISTOGRAM,
    "/api/lease-effect": LEASE,
    "/api/storey-premium": STOREY,
    "/api/transactions": TRANSACTIONS,
    ...overrides,
  };
  const calls: Call[] = [];
  const fn = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = new URL(String(input), "http://localhost");
    calls.push({ url, init });
    if (!(url.pathname in routes))
      return jsonResponse({ title: "Not Found", status: 404, detail: `No route ${url.pathname}` }, 404);
    const handler = routes[url.pathname];
    const out = await (typeof handler === "function" ? handler(url, init) : handler);
    return out instanceof Response ? out : jsonResponse(out);
  });
  vi.stubGlobal("fetch", fn);
  return {
    fn,
    calls,
    /** Path and query of every request so far, in order. */
    urls: () => calls.map((c) => c.url.pathname + c.url.search),
    /** The requests so far to one path. */
    to: (path: string) => calls.filter((c) => c.url.pathname === path),
  };
}

export function deferred<T>() {
  let resolve!: (v: T) => void;
  const promise = new Promise<T>((r) => {
    resolve = r;
  });
  return { promise, resolve };
}
