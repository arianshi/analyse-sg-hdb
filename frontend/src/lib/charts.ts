import { count, monthLabel, pct, sgd, sgdExact, storeyLabel, titleCase } from "./format";
import type { Histogram, LeaseBin, LeaseEffect, Metric, RankMetric, Ranking, Series, StoreyStat } from "./types";

// Chart data, and the words that go with it. Every chart on the page has a one-line summary and a table built here from
// the same numbers it draws, so the picture is never the only way to read it.

/** A chart's data as a table of ready-to-print cells. */
export type DataTable = { head: string[]; rows: string[][] };

export const SERIES_COLORS = ["var(--c1)", "var(--c2)", "var(--c3)", "var(--c4)", "var(--c5)"];
export const colorFor = (i: number) => SERIES_COLORS[i % SERIES_COLORS.length] as string;

/** Shared look of the Recharts axes and tooltips, in the page's theme variables so dark mode follows. */
export const AXIS_TICK = { fill: "var(--muted)", fontSize: 12 };
export const GRID_STROKE = "var(--grid)";
export const TOOLTIP_STYLE = {
  contentStyle: { background: "var(--surface)", border: "1px solid var(--border)", borderRadius: 8, color: "var(--text)" },
  labelStyle: { color: "var(--text)", fontWeight: 600 },
  itemStyle: { color: "var(--text)" },
};

const METRIC_LABEL: Record<Metric, string> = {
  MEDIAN_PRICE: "Median price",
  MEDIAN_PSM: "Median price per sqm",
  COUNT: "Number of sales",
};
export const metricLabel = (m: Metric) => METRIC_LABEL[m];

/** A value of a measure as text: S$ for the prices, a plain count for the number of sales. */
export const formatMetric = (m: Metric, v: number | null | undefined) => (m === "COUNT" ? count(v) : sgd(v));

const complete = (s: Series) => s.points.filter((p) => !p.partial && p.value !== null);
const partialMonthOf = (series: Series[]) => series.flatMap((s) => s.points).find((p) => p.partial)?.month ?? null;
const partialNote = (series: Series[]) => {
  const month = partialMonthOf(series);
  return month ? ` ${monthLabel(month)} is partial (month in progress) and not used here.` : "";
};

type Verbs = { up: string; down: string; same: string };

/** How a value moved, in words: "rose 4.5%", "fell 25.0%", or `same` when the change rounds to zero. */
function moved(from: number, to: number, verbs: Verbs): string {
  if (from === 0) return to === 0 ? verbs.same : "changed"; // no percentage of nothing
  const change = ((to - from) / from) * 100;
  return pct(change) === "0.0%" ? verbs.same : `${change > 0 ? verbs.up : verbs.down} ${pct(Math.abs(change))}`;
}

const PAST: Verbs = { up: "rose", down: "fell", same: "was unchanged" };
const PRESENT: Verbs = { up: "rises", down: "falls", same: "is unchanged" };

// ---- Trend ------------------------------------------------------------------------------------------------------

export type TrendRow = { month: string } & Record<string, string | number | null>;
export type TrendData = { rows: TrendRow[]; names: string[]; partialMonth: string | null };

/** One row per month with a column per series (a gap is null), sorted by month. */
export function trendToChartData(series: Series[]): TrendData {
  const byMonth = new Map<string, TrendRow>();
  for (const s of series) {
    for (const p of s.points) {
      const row = byMonth.get(p.month) ?? { month: p.month };
      row[s.name] = p.value;
      byMonth.set(p.month, row);
    }
  }
  const names = series.map((s) => s.name);
  const rows = [...byMonth.values()].sort((a, b) => a.month.localeCompare(b.month));
  for (const row of rows) for (const name of names) row[name] ??= null;
  return { rows, names, partialMonth: partialMonthOf(series) };
}

export function trendSummary(series: Series[], metric: Metric): string {
  if (series.every((s) => s.points.length === 0)) return "No sales match these filters.";
  const note = partialNote(series);
  const fmt = (v: number | null) => formatMetric(metric, v);

  if (series.length === 1) {
    const points = complete(series[0] as Series);
    const first = points[0];
    const last = points.at(-1);
    if (!first || !last || first === last) return `Not enough complete months to compare.${note}`;
    const verb = moved(first.value as number, last.value as number, PAST);
    return `${metricLabel(metric)} ${verb} from ${fmt(first.value)} in ${monthLabel(first.month)} to ${fmt(last.value)} in ${monthLabel(last.month)}.${note}`;
  }

  const latest = series.flatMap(complete).reduce<string | null>((m, p) => (m === null || p.month > m ? p.month : m), null);
  const atLatest = series
    .map((s) => ({ name: s.name, value: complete(s).find((p) => p.month === latest)?.value ?? null }))
    .filter((x): x is { name: string; value: number } => x.value !== null)
    .sort((a, b) => b.value - a.value);
  const high = atLatest[0];
  const low = atLatest.at(-1);
  if (latest === null || !high || !low || high === low) return `Not enough complete months to compare.${note}`;
  return `In ${monthLabel(latest)}, ${titleCase(high.name)} was highest at ${fmt(high.value)} and ${titleCase(low.name)} lowest at ${fmt(low.value)}.${note}`;
}

export function trendTable(series: Series[], metric: Metric): DataTable {
  const { rows, names, partialMonth } = trendToChartData(series);
  return {
    head: ["Month", ...names.map(titleCase)],
    rows: rows.map((r) => [
      r.month === partialMonth ? `${monthLabel(r.month)} (partial)` : monthLabel(r.month),
      ...names.map((n) => formatMetric(metric, r[n] as number | null)),
    ]),
  };
}

// ---- Town ranking -----------------------------------------------------------------------------------------------

export function rankingSummary(r: Ranking, metric: RankMetric): string {
  const towns = [...r.towns].sort((a, b) => a.rank - b.rank);
  const top = towns[0];
  const bottom = towns.at(-1);
  if (!top || !bottom) return "No town has enough sales to rank.";
  const basis = `${monthLabel(r.current.from)} to ${monthLabel(r.current.to)}; towns with at least ${r.minSample} sales`;
  if (top === bottom)
    return `${titleCase(top.town)} is the only town with enough sales, at ${formatMetric(metric, top.value)} (${basis}).`;
  return `${titleCase(top.town)} is highest at ${formatMetric(metric, top.value)} and ${titleCase(bottom.town)} lowest at ${formatMetric(metric, bottom.value)} (${basis}).`;
}

export function rankingTable(r: Ranking, metric: RankMetric): DataTable {
  return {
    head: ["Rank", "Town", metricLabel(metric), "Sales", "Previous rank", "Change"],
    rows: [...r.towns]
      .sort((a, b) => a.rank - b.rank)
      .map((t) => [
        String(t.rank),
        titleCase(t.town),
        formatMetric(metric, t.value),
        count(t.n),
        t.previousRank === null ? "n/a" : String(t.previousRank),
        t.changePct === null ? "n/a" : pct(t.changePct, true),
      ]),
  };
}

// ---- Price distribution -----------------------------------------------------------------------------------------

export function histogramSummary(h: Histogram): string {
  if (h.total === 0 || h.bins.length === 0) return "No sales to chart.";
  const top = h.bins.reduce((a, b) => (b.count > a.count ? b : a));
  const share = Math.round((top.count / h.total) * 100);
  return `${count(h.total)} sales. The most common price band is ${sgd(top.lo)} to ${sgd(top.hi)} (${count(top.count)} sales, ${share}%).`;
}

export const histogramTable = (h: Histogram): DataTable => ({
  head: ["Price band", "Sales"],
  rows: h.bins.map((b) => [`${sgdExact(b.lo)} to ${sgdExact(b.hi)}`, count(b.count)]),
});

// ---- Remaining lease --------------------------------------------------------------------------------------------

/** A lease bin covers [loYears, hiYears), so 50 to 60 is "50–59". */
export const leaseRange = (b: LeaseBin) => `${b.loYears}–${b.hiYears - 1}`;

export function leaseSummary(l: LeaseEffect): string {
  const bins = l.bins.filter((b) => b.medianPsm !== null).sort((a, b) => a.loYears - b.loYears);
  const first = bins[0];
  const last = bins.at(-1);
  if (!first || !last || first === last) return "Not enough sales to compare remaining leases.";
  const from = first.medianPsm as number;
  const to = last.medianPsm as number;
  const direction = to > from ? "rises" : to < from ? "falls" : "stays level";
  const trend = `Median price per sqm ${direction} from ${sgd(from)} with ${leaseRange(first)} years of lease left to ${sgd(to)} with ${leaseRange(last)} years left`;
  return l.correlation === null
    ? `${trend}; there are too few sales to estimate a correlation.`
    : `${trend}, with a correlation of ${l.correlation.toFixed(2)} between remaining lease and price per sqm across the sales.`;
}

export const leaseTable = (l: LeaseEffect): DataTable => ({
  head: ["Remaining lease", "Median price per sqm", "Sales"],
  rows: l.bins.map((b) => [`${leaseRange(b)} years`, sgd(b.medianPsm), count(b.n)]),
});

// ---- Storey -----------------------------------------------------------------------------------------------------

export function storeySummary(storey: StoreyStat[]): string {
  const bands = storey.filter((b) => b.medianPsm !== null).sort((a, b) => a.storeyMid - b.storeyMid);
  const first = bands[0];
  const last = bands.at(-1);
  if (!first || !last || first === last) return "Not enough sales to compare storeys.";
  const verb = moved(first.medianPsm as number, last.medianPsm as number, PRESENT);
  return `Median price per sqm ${verb} from ${sgd(first.medianPsm)} on storeys ${storeyLabel(first.storeyRange)} (${count(first.n)} sales) to ${sgd(last.medianPsm)} on storeys ${storeyLabel(last.storeyRange)} (${count(last.n)} sales).`;
}

export const storeyTable = (storey: StoreyStat[]): DataTable => ({
  head: ["Storeys", "Median price per sqm", "Sales"],
  rows: storey.map((b) => [storeyLabel(b.storeyRange), sgd(b.medianPsm), count(b.n)]),
});
