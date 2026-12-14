import type { YearMonth } from "./types";

/** What the explorer (and Insights) narrow the sales down by. Empty lists and missing bounds mean "no restriction". */
export type Filters = {
  towns: string[];
  flatTypes: string[];
  flatModels: string[];
  storeyRanges: string[];
  /** First month, inclusive (yyyy-MM). */
  from?: string;
  /** Last month, inclusive (yyyy-MM). */
  to?: string;
  priceMin?: number;
  priceMax?: number;
};

export const EMPTY_FILTERS: Filters = { towns: [], flatTypes: [], flatModels: [], storeyRanges: [] };

const isNumber = (v: number | undefined): v is number => typeof v === "number" && Number.isFinite(v);

/**
 * The query string (without the "?") for a filter set, in the backend's parameter names. A list becomes a repeated key,
 * anything empty is left out. `extra` (metric, paging, ...) goes after the filters.
 */
export function toQuery(f: Filters, extra: Record<string, string | number> = {}): string {
  const q = new URLSearchParams();
  for (const v of f.towns) q.append("town", v);
  for (const v of f.flatTypes) q.append("flatType", v);
  for (const v of f.flatModels) q.append("flatModel", v);
  for (const v of f.storeyRanges) q.append("storeyRange", v);
  if (f.from) q.append("from", f.from);
  if (f.to) q.append("to", f.to);
  if (isNumber(f.priceMin)) q.append("priceMin", String(f.priceMin));
  if (isNumber(f.priceMax)) q.append("priceMax", String(f.priceMax));
  for (const [k, v] of Object.entries(extra)) q.append(k, String(v));
  return q.toString();
}

/** How many filter groups (towns, flat types, models, storeys, period, price) restrict the sales. */
export function activeFilterCount(f: Filters): number {
  const groups = [
    f.towns.length > 0,
    f.flatTypes.length > 0,
    f.flatModels.length > 0,
    f.storeyRanges.length > 0,
    Boolean(f.from || f.to),
    isNumber(f.priceMin) || isNumber(f.priceMax),
  ];
  return groups.filter(Boolean).length;
}

/** Every month from `first` to `last`, inclusive, as yyyy-MM; empty when `last` is before `first`. */
export function monthRange(first: YearMonth, last: YearMonth): YearMonth[] {
  const months: YearMonth[] = [];
  let [y, m] = [Number(first.slice(0, 4)), Number(first.slice(5, 7))];
  const end = Number(last.slice(0, 4)) * 12 + Number(last.slice(5, 7));
  while (y * 12 + m <= end) {
    months.push(`${y}-${String(m).padStart(2, "0")}`);
    [y, m] = m === 12 ? [y + 1, 1] : [y, m + 1];
  }
  return months;
}
