"use client";

import { useState } from "react";
import { EmptyState } from "@/components/EmptyState";
import { ErrorBanner } from "@/components/ErrorBanner";
import { FilterPanel } from "@/components/FilterPanel";
import { HistogramChart } from "@/components/HistogramChart";
import { KpiRow } from "@/components/KpiRow";
import { LeaseChart } from "@/components/LeaseChart";
import { Nav } from "@/components/Nav";
import { RankingChart } from "@/components/RankingChart";
import { StoreyChart } from "@/components/StoreyChart";
import { TransactionsTable } from "@/components/TransactionsTable";
import { TrendChart } from "@/components/TrendChart";
import { useExplorer } from "@/hooks/useExplorer";
import { transactionsCsvUrl } from "@/lib/api";
import { EMPTY_FILTERS, type Filters } from "@/lib/filters";
import type { GroupBy, Metric, RankMetric, SortKey, SortOrder } from "@/lib/types";

/** The explorer: filters on the left, the headline numbers, five charts and the sales table. */
export default function Home() {
  const [filters, setFilters] = useState<Filters>(EMPTY_FILTERS);
  const [metric, setMetric] = useState<Metric>("MEDIAN_PRICE");
  const [groupBy, setGroupBy] = useState<GroupBy>("NONE");
  const [rankMetric, setRankMetric] = useState<RankMetric>("MEDIAN_PRICE");
  const [sort, setSort] = useState<SortKey>("month");
  const [order, setOrder] = useState<SortOrder>("desc");
  const [pageNo, setPageNo] = useState(1);

  const explorer = useExplorer(filters, { metric, groupBy, rankMetric, sort, order, page: pageNo });
  const { meta, summary, trend, ranking, histogram, lease, storey, page, loading, error, retry } = explorer;

  // A new selection starts again from the first page of results.
  const changeFilters = (next: Filters) => {
    setFilters(next);
    setPageNo(1);
  };
  const sortBy = (key: SortKey, next: SortOrder) => {
    setSort(key);
    setOrder(next);
    setPageNo(1);
  };

  const none = summary !== null && summary.transactions === 0;

  return (
    <>
      <Nav current="explorer" provenance={meta?.provenance} />
      <div className="shell">
        {meta && <FilterPanel meta={meta} filters={filters} onChange={changeFilters} csvUrl={transactionsCsvUrl(filters)} />}
        <main className="content" aria-busy={loading}>
          {error && <ErrorBanner message={error.message} onRetry={retry} />}
          <KpiRow summary={summary} meta={meta} filters={filters} />
          {none ? (
            <EmptyState onReset={() => changeFilters(EMPTY_FILTERS)} />
          ) : (
            <>
              <div className="charts">
                {trend && (
                  <TrendChart
                    series={trend}
                    metric={metric}
                    groupBy={groupBy}
                    onMetricChange={setMetric}
                    onGroupByChange={setGroupBy}
                  />
                )}
                {ranking && <RankingChart ranking={ranking} metric={rankMetric} onMetricChange={setRankMetric} />}
                {histogram && <HistogramChart histogram={histogram} />}
                {lease && <LeaseChart lease={lease} />}
                {storey && <StoreyChart storey={storey} />}
              </div>
              {page && <TransactionsTable page={page} sort={sort} order={order} onSort={sortBy} onPage={setPageNo} />}
            </>
          )}
        </main>
      </div>
      <footer className="foot muted small">
        Source: HDB resale flat prices from data.gov.sg. Licence: Singapore Open Data Licence v1.0.
      </footer>
    </>
  );
}
