import { describe, expect, it, vi } from "vitest";
import {
  API_URL,
  ApiError,
  askEventsUrl,
  askQuestion,
  getAskRun,
  getDistribution,
  getInsights,
  getLeaseEffect,
  getMeta,
  getRanking,
  getSamples,
  getStoreyPremium,
  getSummary,
  getTransactions,
  getTrend,
  transactionsCsvUrl,
} from "@/lib/api";
import {
  histogramSummary,
  histogramTable,
  leaseSummary,
  rankingSummary,
  rankingTable,
  storeySummary,
  trendSummary,
  trendTable,
  trendToChartData,
} from "@/lib/charts";
import { EMPTY_FILTERS, activeFilterCount, monthRange, toQuery } from "@/lib/filters";
import {
  compactSgd,
  count,
  dateLabel,
  monthLabel,
  pct,
  remainingLease,
  sgd,
  sgdExact,
  storeyLabel,
  titleCase,
} from "@/lib/format";
import { HISTOGRAM, LEASE, META, RANKING, STOREY, TREND, TREND_BY_TOWN, filters, jsonResponse, mockApi } from "./fixtures";

describe("toQuery", () => {
  it("repeats keys and omits empties", () => {
    // brief: toQueryRepeatsAndOmits
    const f = { ...EMPTY_FILTERS, towns: ["ANG MO KIO", "BISHAN"], flatTypes: [], from: "2024-01" };
    expect(toQuery(f)).toBe("town=ANG+MO+KIO&town=BISHAN&from=2024-01");
  });

  it("uses the backend's parameter names, in a fixed order, then the extras", () => {
    const f = filters({
      towns: ["BISHAN"],
      flatTypes: ["4 ROOM"],
      flatModels: ["MODEL A"],
      storeyRanges: ["01 TO 03"],
      from: "2024-01",
      to: "2024-12",
      priceMin: 400000,
      priceMax: 900000,
    });
    expect(toQuery(f, { metric: "MEDIAN_PSM", top: 5 })).toBe(
      "town=BISHAN&flatType=4+ROOM&flatModel=MODEL+A&storeyRange=01+TO+03&from=2024-01&to=2024-12" +
        "&priceMin=400000&priceMax=900000&metric=MEDIAN_PSM&top=5",
    );
  });

  it("encodes the slash in KALLANG/WHAMPOA and gives an empty string when nothing is set", () => {
    expect(toQuery(filters({ towns: ["KALLANG/WHAMPOA"] }))).toBe("town=KALLANG%2FWHAMPOA");
    expect(toQuery(EMPTY_FILTERS)).toBe("");
    expect(toQuery(filters({ from: "" }), {})).toBe("");
  });

  it("keeps a price of 0 but drops one that is not a number", () => {
    expect(toQuery(filters({ priceMin: 0 }))).toBe("priceMin=0");
    expect(toQuery(filters({ priceMax: Number.NaN }))).toBe("");
  });
});

describe("filter helpers", () => {
  it("counts the groups that have something selected", () => {
    expect(activeFilterCount(EMPTY_FILTERS)).toBe(0);
    expect(activeFilterCount(filters({ towns: ["BISHAN", "ANG MO KIO"], flatTypes: ["4 ROOM"] }))).toBe(2);
    expect(activeFilterCount(filters({ from: "2024-01", to: "2024-06" }))).toBe(1);
    expect(activeFilterCount(filters({ priceMin: 0 }))).toBe(1);
  });

  it("lists the months from one to another, inclusive", () => {
    expect(monthRange("2024-11", "2025-02")).toEqual(["2024-11", "2024-12", "2025-01", "2025-02"]);
    expect(monthRange("2025-02", "2024-11")).toEqual([]);
  });
});

describe("format", () => {
  it("formatMatchesBackend", () => {
    // brief: formatMatchesBackend
    expect(sgd(529500)).toBe("S$530,000");
    expect(sgd(617500)).toBe("S$618,000");
    expect(sgd(5295)).toBe("S$5,295");
    expect(sgd(1254000)).toBe("S$1.25M");
    expect(pct(-6.8, true)).toBe("-6.8%");
    expect(monthLabel("2024-12")).toBe("Dec 2024");
  });

  it("rounds halves up, as the backend does", () => {
    expect(sgd(6120.5)).toBe("S$6,121");
    expect(sgd(1255000)).toBe("S$1.26M");
    expect(sgd(1000000)).toBe("S$1.00M");
    expect(pct(1.95, true)).toBe("+2.0%");
    expect(pct(-1.95, true)).toBe("-2.0%");
  });

  it("shows n/a for a missing value and never a negative zero", () => {
    expect(sgd(null)).toBe("n/a");
    expect(sgd(undefined)).toBe("n/a");
    expect(sgd(0)).toBe("S$0");
    expect(pct(null)).toBe("n/a");
    expect(pct(-0.04, true)).toBe("0.0%");
    expect(pct(0.04, true)).toBe("0.0%");
    expect(count(null)).toBe("n/a");
    expect(remainingLease(null)).toBe("n/a");
  });

  it("signs a percentage only when asked", () => {
    expect(pct(2.3188, true)).toBe("+2.3%");
    expect(pct(2.3188)).toBe("2.3%");
    expect(pct(-6.84)).toBe("-6.8%");
  });

  it("prints exact prices, grouped counts and compact axis labels", () => {
    expect(sgdExact(745000)).toBe("S$745,000");
    expect(sgdExact(1818000)).toBe("S$1,818,000");
    expect(count(246582)).toBe("246,582");
    expect(compactSgd(600000)).toBe("S$600k");
    expect(compactSgd(1200000)).toBe("S$1.2M");
    expect(compactSgd(4500)).toBe("S$4.5k");
    expect(compactSgd(5000)).toBe("S$5k");
    expect(compactSgd(0)).toBe("S$0");
  });

  it("labels months and leaves anything it cannot read alone", () => {
    expect(monthLabel("2017-01")).toBe("Jan 2017");
    expect(monthLabel("2026-13")).toBe("2026-13");
    expect(monthLabel("")).toBe("");
  });

  it("title-cases the API's upper-case labels", () => {
    expect(titleCase("ANG MO KIO")).toBe("Ang Mo Kio");
    expect(titleCase("KALLANG/WHAMPOA")).toBe("Kallang/Whampoa");
    expect(titleCase("MULTI-GENERATION")).toBe("Multi-Generation");
    expect(titleCase("4 ROOM")).toBe("4 Room");
    expect(titleCase("2-ROOM")).toBe("2-Room");
    expect(titleCase("3GEN")).toBe("3Gen");
    expect(titleCase("TYPE S1")).toBe("Type S1");
    expect(titleCase("MODEL A-MAISONETTE")).toBe("Model A-Maisonette");
    expect(titleCase("ST. GEORGE'S RD")).toBe("St. George's Rd");
    expect(titleCase("DBSS")).toBe("DBSS");
    expect(titleCase("")).toBe("");
    expect(storeyLabel("01 TO 03")).toBe("01 to 03");
  });

  it("writes a remaining lease in years and months", () => {
    expect(remainingLease(633)).toBe("52 yrs 9 mths");
    expect(remainingLease(745)).toBe("62 yrs 1 mth");
    expect(remainingLease(744)).toBe("62 yrs");
    expect(remainingLease(5)).toBe("5 mths");
  });

  it("dates an instant in Singapore time", () => {
    expect(dateLabel("2026-12-13T16:03:37Z")).toBe("14 Dec 2026");
  });
});

describe("chart data", () => {
  it("trendToChartData", () => {
    // brief: trendToChartData
    const { rows, names, partialMonth } = trendToChartData(TREND_BY_TOWN);
    expect(names).toEqual(["BISHAN", "ANG MO KIO"]);
    expect(partialMonth).toBe("2026-12");
    expect(rows).toEqual([
      { month: "2026-09", BISHAN: null, "ANG MO KIO": 600000 },
      { month: "2026-10", BISHAN: 880000, "ANG MO KIO": 610000 },
      { month: "2026-11", BISHAN: 890000, "ANG MO KIO": 620000 },
      { month: "2026-12", BISHAN: 900000, "ANG MO KIO": null },
    ]);
  });

  it("has no partial month when every point is complete, and copes with no series", () => {
    expect(
      trendToChartData([{ name: "All", points: [{ month: "2024-01", value: 1, n: 5, partial: false }] }]).partialMonth,
    ).toBeNull();
    expect(trendToChartData([])).toEqual({ rows: [], names: [], partialMonth: null });
  });

  it("summarises one series by its first and last complete month and says the partial month is left out", () => {
    const text = trendSummary(TREND, "MEDIAN_PRICE");
    expect(text).toContain("Median price rose 3.2% from S$610,000 in Jun 2026 to S$630,000 in Nov 2026.");
    expect(text).toContain("Dec 2026 is partial");
  });

  it("summarises a count and a fall in the same words", () => {
    const falling = [
      {
        name: "All",
        points: [
          { month: "2026-01", value: 2000, n: 2000, partial: false },
          { month: "2026-02", value: 1500, n: 1500, partial: false },
        ],
      },
    ];
    expect(trendSummary(falling, "COUNT")).toBe("Number of sales fell 25.0% from 2,000 in Jan 2026 to 1,500 in Feb 2026.");
  });

  it("summarises several series by the highest and lowest in the latest complete month", () => {
    const text = trendSummary(TREND_BY_TOWN, "MEDIAN_PRICE");
    expect(text).toContain("In Nov 2026, Bishan was highest at S$890,000 and Ang Mo Kio lowest at S$620,000.");
    expect(text).toContain("Dec 2026 is partial");
  });

  it("says so when there is nothing to summarise", () => {
    expect(trendSummary([], "MEDIAN_PRICE")).toBe("No sales match these filters.");
    const one = [{ name: "All", points: [{ month: "2026-01", value: 5, n: 5, partial: false }] }];
    expect(trendSummary(one, "MEDIAN_PRICE")).toBe("Not enough complete months to compare.");
  });

  it("tabulates the trend with a partial month marked, one column per series", () => {
    const table = trendTable(TREND_BY_TOWN, "MEDIAN_PRICE");
    expect(table.head).toEqual(["Month", "Bishan", "Ang Mo Kio"]);
    expect(table.rows[0]).toEqual(["Sep 2026", "n/a", "S$600,000"]);
    expect(table.rows[3]).toEqual(["Dec 2026 (partial)", "S$900,000", "n/a"]);
  });

  it("summarises and tabulates the town ranking", () => {
    expect(rankingSummary(RANKING, "MEDIAN_PRICE")).toBe(
      "Bishan is highest at S$880,000 and Punggol lowest at S$600,000 (Dec 2025 to Nov 2026; towns with at least 30 sales).",
    );
    const table = rankingTable(RANKING, "MEDIAN_PRICE");
    expect(table.head).toEqual(["Rank", "Town", "Median price", "Sales", "Previous rank", "Change"]);
    expect(table.rows[0]).toEqual(["1", "Bishan", "S$880,000", "320", "2", "+38.5%"]);
    expect(table.rows[3]).toEqual(["4", "Punggol", "S$600,000", "900", "n/a", "n/a"]);
    expect(rankingSummary({ ...RANKING, towns: [] }, "MEDIAN_PRICE")).toBe("No town has enough sales to rank.");
  });

  it("summarises and tabulates the price distribution", () => {
    expect(histogramSummary(HISTOGRAM)).toBe("220 sales. The most common price band is S$600,000 to S$700,000 (90 sales, 41%).");
    expect(histogramTable(HISTOGRAM).rows[2]).toEqual(["S$600,000 to S$700,000", "90"]);
    expect(histogramSummary({ bins: [], total: 0 })).toBe("No sales to chart.");
  });

  it("summarises the lease effect with the correlation, and copes without one", () => {
    const text = leaseSummary(LEASE);
    expect(text).toContain("from S$4,800 with 50–59 years of lease left to S$7,200 with 90–99 years left");
    expect(text).toContain("rises");
    expect(text).toContain("0.46");
    expect(leaseSummary({ ...LEASE, correlation: null })).toContain("too few sales");
    expect(leaseSummary({ bins: [], correlation: null })).toBe("Not enough sales to compare remaining leases.");
  });

  it("summarises the storey premium by the lowest and highest storey bands", () => {
    expect(storeySummary(STOREY)).toBe(
      "Median price per sqm rises 4.5% from S$5,500 on storeys 01 to 03 (800 sales) to S$5,750 on storeys 07 to 09 (700 sales).",
    );
    expect(storeySummary([])).toBe("Not enough sales to compare storeys.");
  });
});

describe("api client", () => {
  it("builds one URL per endpoint from the filters", async () => {
    const api = mockApi({ "/api/insights": [], "/api/ask/samples": ["q"] });
    const f = filters({ towns: ["BISHAN"], from: "2024-01" });
    await getMeta();
    await getSummary(f);
    await getTrend(f, { metric: "MEDIAN_PSM", groupBy: "TOWN", top: 5 });
    await getRanking(f, { metric: "MEDIAN_PRICE" });
    await getDistribution(f);
    await getLeaseEffect(f);
    await getStoreyPremium(f);
    await getTransactions(f, { sort: "price", order: "desc", page: 2, size: 25 });
    await getInsights(f);
    await getSamples();
    expect(api.urls()).toEqual([
      "/api/meta",
      "/api/summary?town=BISHAN&from=2024-01",
      "/api/trend?town=BISHAN&from=2024-01&metric=MEDIAN_PSM&groupBy=TOWN&top=5",
      "/api/towns/ranking?town=BISHAN&from=2024-01&metric=MEDIAN_PRICE&windowMonths=12&compareYears=5",
      "/api/distribution?town=BISHAN&from=2024-01&bins=30",
      "/api/lease-effect?town=BISHAN&from=2024-01&binYears=10",
      "/api/storey-premium?town=BISHAN&from=2024-01",
      "/api/transactions?town=BISHAN&from=2024-01&sort=price&order=desc&page=2&size=25",
      "/api/insights?town=BISHAN&from=2024-01",
      "/api/ask/samples",
    ]);
  });

  it("returns the parsed body and sends no Content-Type on a GET, so a cross-origin dev request needs no preflight", async () => {
    const api = mockApi();
    expect(await getMeta()).toEqual(META);
    const init = api.calls[0]?.init;
    expect(new Headers(init?.headers).has("content-type")).toBe(false);
    expect(new Headers(init?.headers).get("accept")).toBe("application/json");
  });

  it("points the CSV link and the event stream at the API without calling it", () => {
    const api = mockApi();
    expect(transactionsCsvUrl(filters({ towns: ["BISHAN"] }))).toBe(`${API_URL}/api/transactions.csv?town=BISHAN`);
    expect(transactionsCsvUrl(EMPTY_FILTERS)).toBe(`${API_URL}/api/transactions.csv`);
    expect(askEventsUrl("abc")).toBe(`${API_URL}/api/ask/abc/events`);
    expect(api.calls).toHaveLength(0);
  });

  it("posts a question and reads a run", async () => {
    const api = mockApi({
      "/api/ask": () => jsonResponse({ id: "abc" }, 202),
      "/api/ask/abc": { id: "abc", status: "RUNNING" },
    });
    expect(await askQuestion("Which towns rose most?")).toEqual({ id: "abc" });
    const init = api.calls[0]?.init;
    expect(init?.method).toBe("POST");
    expect(init?.body).toBe(JSON.stringify({ question: "Which towns rose most?" }));
    expect(new Headers(init?.headers).get("content-type")).toBe("application/json");
    expect(await getAskRun("abc")).toEqual({ id: "abc", status: "RUNNING" });
  });

  it("passes the abort signal on", async () => {
    const api = mockApi();
    const ctrl = new AbortController();
    await getSummary(EMPTY_FILTERS, ctrl.signal);
    expect(api.calls[0]?.init?.signal).toBe(ctrl.signal);
  });

  it("turns an RFC 9457 problem into an ApiError that carries its detail", async () => {
    mockApi({
      "/api/summary": () =>
        jsonResponse({ title: "Bad Request", status: 400, detail: "from must not be after to" }, 400, "application/problem+json"),
    });
    await expect(getSummary(EMPTY_FILTERS)).rejects.toMatchObject({
      name: "ApiError",
      status: 400,
      message: "from must not be after to",
    });
  });

  it("falls back to the title, then to the status, when the error has no detail or is not JSON", async () => {
    mockApi({
      "/api/summary": () => jsonResponse({ title: "Service Unavailable", status: 503 }, 503, "application/problem+json"),
      "/api/trend": () => new Response("<html>bad gateway</html>", { status: 502 }),
    });
    await expect(getSummary(EMPTY_FILTERS)).rejects.toMatchObject({ status: 503, message: "Service Unavailable" });
    await expect(getTrend(EMPTY_FILTERS)).rejects.toMatchObject({ status: 502, message: "Request failed (502)" });
  });

  it("reports an unreachable server in plain words", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("Failed to fetch")));
    const err = await getMeta().catch((e: unknown) => e);
    expect(err).toBeInstanceOf(ApiError);
    expect(err).toMatchObject({ status: 0, message: `Cannot reach the API at ${API_URL}. Is the backend running?` });
  });

  it("lets an abort through untouched, so callers can tell it from a failure", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new DOMException("The operation was aborted.", "AbortError")));
    const err = await getMeta().catch((e: unknown) => e);
    expect(err).not.toBeInstanceOf(ApiError);
    expect(err).toMatchObject({ name: "AbortError" });
  });

  it("treats an empty NEXT_PUBLIC_API_URL as the page's own origin", async () => {
    vi.stubEnv("NEXT_PUBLIC_API_URL", "");
    vi.resetModules();
    const fresh = await import("@/lib/api");
    const api = mockApi();
    expect(fresh.API_URL).toBe("");
    await fresh.getMeta();
    expect(api.fn.mock.calls[0]?.[0]).toBe("/api/meta");
    expect(fresh.askEventsUrl("x")).toBe("/api/ask/x/events");
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("Failed to fetch")));
    await expect(fresh.getMeta()).rejects.toMatchObject({ message: "Cannot reach the API. Is the backend running?" });
  });

  it("drops a trailing slash from the configured URL and defaults to the local backend", async () => {
    vi.stubEnv("NEXT_PUBLIC_API_URL", "https://hdb.example.com/");
    vi.resetModules();
    expect((await import("@/lib/api")).API_URL).toBe("https://hdb.example.com");
    vi.unstubAllEnvs();
    vi.resetModules();
    expect((await import("@/lib/api")).API_URL).toBe("http://localhost:8080");
  });
});
