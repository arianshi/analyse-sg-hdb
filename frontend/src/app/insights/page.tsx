"use client";

import { useEffect, useState } from "react";
import { ErrorBanner } from "@/components/ErrorBanner";
import { FilterPanel } from "@/components/FilterPanel";
import { InsightCard } from "@/components/InsightCard";
import { Nav } from "@/components/Nav";
import { getInsights, getMeta } from "@/lib/api";
import { EMPTY_FILTERS, type Filters } from "@/lib/filters";
import type { Fact, Meta } from "@/lib/types";

/** Computed, cited statements about the selected sales. Every number on a card is worked out by the server. */
export default function InsightsPage() {
  const [meta, setMeta] = useState<Meta | null>(null);
  const [filters, setFilters] = useState<Filters>(EMPTY_FILTERS);
  const [facts, setFacts] = useState<Fact[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    const ctrl = new AbortController();
    getMeta(ctrl.signal)
      .then(setMeta)
      .catch((e: Error) => !ctrl.signal.aborted && setError(e.message));
    return () => ctrl.abort();
  }, [attempt]);

  useEffect(() => {
    const ctrl = new AbortController();
    getInsights(filters, ctrl.signal)
      .then((f) => {
        setFacts(f);
        setError(null);
      })
      .catch((e: Error) => {
        if (!ctrl.signal.aborted) setError(e.message);
      });
    return () => ctrl.abort();
  }, [filters, attempt]);

  return (
    <>
      <Nav current="insights" provenance={meta?.provenance} />
      <div className="shell">
        {meta && <FilterPanel meta={meta} filters={filters} onChange={setFilters} csvUrl="" />}
        <main className="content">
          {error && <ErrorBanner message={error} onRetry={() => setAttempt((a) => a + 1)} />}
          {facts && facts.length === 0 && <p className="muted">No insight can be stated for this selection.</p>}
          {facts?.map((f) => (
            <InsightCard key={f.id} fact={f} />
          ))}
        </main>
      </div>
    </>
  );
}
