import type { ReactNode } from "react";
import type { Filters } from "@/lib/filters";
import { count, monthLabel, pct, sgd } from "@/lib/format";
import type { Meta, Summary } from "@/lib/types";

const WAITING = "–"; // an en dash: nothing to show yet

type CardProps = { label: string; value: ReactNode; sub?: string; children?: ReactNode };

function Card({ label, value, sub, children }: CardProps) {
  return (
    <div className="kpi card">
      <p className="kpi-label">{label}</p>
      {value}
      {sub && <p className="kpi-sub muted small">{sub}</p>}
      {children}
    </div>
  );
}

/**
 * The headline numbers for the current selection. The latest month is labelled when it is still in progress, and the
 * year-on-year change says which twelve months it covers.
 */
export function KpiRow({ summary, meta, filters }: { summary: Summary | null; meta: Meta | null; filters: Filters }) {
  const latest = summary?.latestMonth ? monthLabel(summary.latestMonth) : null;
  const latestLabel = latest && summary?.latestMonthPartial ? `${latest} (partial)` : latest;
  const basis = filters.to ?? meta?.lastCompleteMonth ?? null;
  const yoy = summary?.yoyPct ?? null;
  const arrow = yoy === null || yoy === 0 ? "" : yoy > 0 ? "▲" : "▼";

  return (
    <section className="kpis" aria-label="Key figures">
      <Card
        label="Transactions"
        value={summary ? <p className="kpi-value">{count(summary.transactions)}</p> : <p className="kpi-value">{WAITING}</p>}
        sub={latestLabel ?? undefined}
      />
      <Card label="Median price" value={<p className="kpi-value">{summary ? sgd(summary.medianPrice) : WAITING}</p>} />
      <Card label="Median price per sqm" value={<p className="kpi-value">{summary ? sgd(summary.medianPsm) : WAITING}</p>} />
      <Card
        label="Year on year"
        value={
          !summary ? (
            <p className="kpi-value">{WAITING}</p>
          ) : yoy === null ? (
            <p className="kpi-value">n/a</p>
          ) : (
            <p className="kpi-value">
              <span>{pct(yoy, true)}</span>
              {arrow && (
                <span className="arrow" aria-hidden="true">
                  {arrow}
                </span>
              )}
            </p>
          )
        }
        sub={basis ? `12 months to ${monthLabel(basis)}` : undefined}
      >
        {summary && yoy === null && <p className="kpi-note muted small">Too few sales in one of the two years</p>}
      </Card>
    </section>
  );
}
