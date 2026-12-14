import type { Provenance } from "./types";

// The same rules as the backend's Format class, so a number on a chart reads the same as one in an insight: S$ amounts
// to the nearest thousand from S$10,000 (S$1.25M from a million), percentages to one decimal, halves rounded up.

const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
const NA = "n/a";

const present = (v: number | null | undefined): v is number => typeof v === "number" && Number.isFinite(v);
/** 246582 -> "246,582". The locale is fixed so the output does not depend on the reader's machine. */
const group = (n: number) => n.toLocaleString("en-US");
/** Rounds to `d` decimals and drops trailing zeros: (1.2, 2) -> "1.2". */
const trim = (n: number, d: number) => String(Number(n.toFixed(d)));

/** 529500 -> "S$530,000"; 5295 -> "S$5,295"; 1254000 -> "S$1.25M". */
export function sgd(v: number | null | undefined): string {
  if (!present(v)) return NA;
  const sign = v < 0 ? "-" : "";
  const a = Math.abs(v);
  if (a >= 1_000_000) return `${sign}S$${(Math.round(a / 10_000) / 100).toFixed(2)}M`;
  if (a >= 10_000) return `${sign}S$${group(Math.round(a / 1000) * 1000)}`;
  return `${sign}S$${group(Math.round(a))}`;
}

/** A price to the dollar, for a single sale: 745000 -> "S$745,000". */
export function sgdExact(v: number | null | undefined): string {
  return present(v) ? `S$${group(Math.round(v))}` : NA;
}

/** A short S$ amount for an axis tick: 600000 -> "S$600k", 1200000 -> "S$1.2M", 4500 -> "S$4.5k". */
export function compactSgd(v: number): string {
  const a = Math.abs(v);
  if (a >= 1_000_000) return `S$${trim(v / 1_000_000, 2)}M`;
  if (a >= 1000) return `S$${trim(v / 1000, a < 10_000 ? 1 : 0)}k`;
  return `S$${Math.round(v)}`;
}

/** One decimal: pct(2.3188, true) -> "+2.3%", pct(-6.8) -> "-6.8%". A rounded zero has no sign. */
export function pct(v: number | null | undefined, signed = false): string {
  if (!present(v)) return NA;
  const r = Math.round(Math.abs(v) * 10) / 10;
  if (r === 0) return "0.0%";
  return `${v < 0 ? "-" : signed ? "+" : ""}${r.toFixed(1)}%`;
}

/** A whole number with thousands separators. */
export function count(n: number | null | undefined): string {
  return present(n) ? group(n) : NA;
}

/** "2024-12" -> "Dec 2024". Anything that is not a yyyy-MM month is returned as it came. */
export function monthLabel(m: string | null | undefined): string {
  const match = /^(\d{4})-(\d{2})$/.exec(m ?? "");
  const index = match ? Number(match[2]) - 1 : -1;
  return match && index >= 0 && index < 12 ? `${MONTHS[index]} ${match[1]}` : (m ?? "");
}

/** The calendar date of an instant in Singapore (UTC+8, no daylight saving): "14 Dec 2026". */
export function dateLabel(iso: string): string {
  const t = Date.parse(iso);
  if (Number.isNaN(t)) return iso;
  const d = new Date(t + 8 * 3_600_000);
  return `${d.getUTCDate()} ${MONTHS[d.getUTCMonth()]} ${d.getUTCFullYear()}`;
}

// The data's labels are upper case ("ANG MO KIO"). Capital after a space, slash, hyphen or digit; other letters lower.
const ACRONYM = /\bDbss\b/g;

/** "KALLANG/WHAMPOA" -> "Kallang/Whampoa", "3GEN" -> "3Gen", "ST. GEORGE'S RD" -> "St. George's Rd". */
export function titleCase(s: string): string {
  return s
    .toLowerCase()
    .replace(/(^|[\s/\-\d])([a-z])/g, (_, edge: string, c: string) => edge + c.toUpperCase())
    .replace(ACRONYM, "DBSS");
}

/** "01 TO 03" -> "01 to 03". */
export const storeyLabel = (range: string) => range.toLowerCase();

/** 633 -> "52 yrs 9 mths". */
export function remainingLease(months: number | null | undefined): string {
  if (!present(months)) return NA;
  const y = Math.floor(months / 12);
  const m = months % 12;
  const parts: string[] = [];
  if (y > 0) parts.push(`${y} ${y === 1 ? "yr" : "yrs"}`);
  if (m > 0 || y === 0) parts.push(`${m} ${m === 1 ? "mth" : "mths"}`);
  return parts.join(" ");
}

const MODE_LABEL = { LIVE: "Live", CACHE: "Cached", SNAPSHOT: "Snapshot" } as const;

/** Where the data came from and when: "Data: Snapshot, 14 Dec 2026", plus "(fallback)" when a live fetch failed. */
export function dataLabel(p: Provenance): string {
  return `Data: ${MODE_LABEL[p.mode]}, ${dateLabel(p.retrievedAt)}${p.degraded ? " (fallback)" : ""}`;
}
