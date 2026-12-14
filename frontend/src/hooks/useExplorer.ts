import { useCallback, useEffect, useRef, useState } from "react";
import {
  PAGE_SIZE,
  getDistribution,
  getLeaseEffect,
  getMeta,
  getRanking,
  getStoreyPremium,
  getSummary,
  getTransactions,
  getTrend,
} from "@/lib/api";
import { toQuery, type Filters } from "@/lib/filters";
import type {
  GroupBy,
  Histogram,
  LeaseEffect,
  Meta,
  Metric,
  RankMetric,
  Ranking,
  Series,
  SortKey,
  SortOrder,
  StoreyStat,
  Summary,
  TransactionsPage,
} from "@/lib/types";

/** The controls on the page that are not filters. Each has a default, so `useExplorer(filters)` alone works. */
export type ExplorerOptions = {
  /** What the trend chart plots (default MEDIAN_PRICE). */
  metric?: Metric;
  groupBy?: GroupBy;
  /** What the town ranking ranks by (default MEDIAN_PRICE). */
  rankMetric?: RankMetric;
  sort?: SortKey;
  order?: SortOrder;
  /** 1-based page of the transactions table. */
  page?: number;
  size?: number;
};

export type ExplorerData = {
  meta: Meta | null;
  summary: Summary | null;
  trend: Series[] | null;
  ranking: Ranking | null;
  histogram: Histogram | null;
  lease: LeaseEffect | null;
  storey: StoreyStat[] | null;
  page: TransactionsPage | null;
  /** True while any panel is waiting for an answer. The previous answers stay in place meanwhile. */
  loading: boolean;
  /** The first failure of any panel, or null. */
  error: Error | null;
  /** Asks for everything again, after a failure. */
  retry: () => void;
};

type Settled<T> = { key: string; data: T | null; error: Error | null };

/**
 * One request that runs again only when `key` changes. The request in flight is aborted when the key changes or the
 * component unmounts, and an answer that arrives late is dropped. While the next answer loads the previous one stays;
 * a failure clears the data, since it no longer matches what was asked.
 */
function useResource<T>(key: string, load: (signal: AbortSignal) => Promise<T>) {
  const loadRef = useRef(load);
  useEffect(() => {
    loadRef.current = load;
  });
  const [settled, setSettled] = useState<Settled<T> | null>(null);

  useEffect(() => {
    const ctrl = new AbortController();
    loadRef.current(ctrl.signal).then(
      (data) => {
        if (!ctrl.signal.aborted) setSettled({ key, data, error: null });
      },
      (e: unknown) => {
        if (!ctrl.signal.aborted) setSettled({ key, data: null, error: e instanceof Error ? e : new Error(String(e)) });
      },
    );
    return () => ctrl.abort();
  }, [key]);

  const answered = settled !== null && settled.key === key;
  return { data: settled?.data ?? null, error: answered ? settled.error : null, loading: !answered };
}

/**
 * Everything the explorer page shows, fetched in parallel. The filter options (`meta`) are fetched once; a filter
 * change refetches the other panels; a sort, page, measure or grouping change refetches only the panel it belongs to.
 */
export function useExplorer(f: Filters, o: ExplorerOptions = {}): ExplorerData {
  const [attempt, setAttempt] = useState(0);
  const retry = useCallback(() => setAttempt((a) => a + 1), []);

  const query = toQuery(f);
  const metric = o.metric ?? "MEDIAN_PRICE";
  const groupBy = o.groupBy ?? "NONE";
  const rankMetric = o.rankMetric ?? "MEDIAN_PRICE";
  const sort = o.sort ?? "month";
  const order = o.order ?? "desc";
  const pageNo = o.page ?? 1;
  const size = o.size ?? PAGE_SIZE;

  const meta = useResource(`meta|${attempt}`, (signal) => getMeta(signal));
  const summary = useResource(`summary|${query}|${attempt}`, (signal) => getSummary(f, signal));
  const trend = useResource(`trend|${query}|${metric}|${groupBy}|${attempt}`, (signal) =>
    getTrend(f, { metric, groupBy }, signal),
  );
  const ranking = useResource(`ranking|${query}|${rankMetric}|${attempt}`, (signal) =>
    getRanking(f, { metric: rankMetric }, signal),
  );
  const histogram = useResource(`histogram|${query}|${attempt}`, (signal) => getDistribution(f, undefined, signal));
  const lease = useResource(`lease|${query}|${attempt}`, (signal) => getLeaseEffect(f, undefined, signal));
  const storey = useResource(`storey|${query}|${attempt}`, (signal) => getStoreyPremium(f, signal));
  const page = useResource(`page|${query}|${sort}|${order}|${pageNo}|${size}|${attempt}`, (signal) =>
    getTransactions(f, { sort, order, page: pageNo, size }, signal),
  );

  const all = [meta, summary, trend, ranking, histogram, lease, storey, page];
  return {
    meta: meta.data,
    summary: summary.data,
    trend: trend.data,
    ranking: ranking.data,
    histogram: histogram.data,
    lease: lease.data,
    storey: storey.data,
    page: page.data,
    loading: all.some((r) => r.loading),
    error: all.find((r) => r.error !== null)?.error ?? null,
    retry,
  };
}
