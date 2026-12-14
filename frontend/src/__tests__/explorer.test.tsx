import { act, render, renderHook, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import Home from "@/app/page";
import { ChartCard } from "@/components/ChartCard";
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
import { useExplorer, type ExplorerOptions } from "@/hooks/useExplorer";
import { EMPTY_FILTERS } from "@/lib/filters";
import {
  HISTOGRAM,
  LEASE,
  META,
  NOTHING,
  RANKING,
  STOREY,
  SUMMARY,
  TRANSACTIONS,
  TREND,
  TREND_BY_TOWN,
  ZERO_SUMMARY,
  deferred,
  filters,
  jsonResponse,
  mockApi,
} from "./fixtures";

const CSV = "http://localhost:8080/api/transactions.csv";

describe("FilterPanel", () => {
  const setup = (over = {}) => {
    const onChange = vi.fn();
    render(<FilterPanel meta={META} filters={filters(over)} onChange={onChange} csvUrl={CSV} />);
    return onChange;
  };

  it("filterPanelEmitsChange", async () => {
    // brief: filterPanelEmitsChange
    const onChange = setup();
    await userEvent.click(screen.getByRole("checkbox", { name: "Bishan" }));
    expect(onChange).toHaveBeenCalledWith({ ...EMPTY_FILTERS, towns: ["BISHAN"] });
  });

  it("shows labels in title case but sends the API's upper-case values", async () => {
    const onChange = setup();
    await userEvent.click(screen.getByRole("checkbox", { name: "Kallang/Whampoa" }));
    expect(onChange).toHaveBeenLastCalledWith(filters({ towns: ["KALLANG/WHAMPOA"] }));
    await userEvent.click(screen.getByRole("checkbox", { name: "4 Room" }));
    expect(onChange).toHaveBeenLastCalledWith(filters({ flatTypes: ["4 ROOM"] }));
    await userEvent.click(screen.getByRole("checkbox", { name: "New Generation" }));
    expect(onChange).toHaveBeenLastCalledWith(filters({ flatModels: ["NEW GENERATION"] }));
    await userEvent.click(screen.getByRole("checkbox", { name: "04 to 06" }));
    expect(onChange).toHaveBeenLastCalledWith(filters({ storeyRanges: ["04 TO 06"] }));
  });

  it("adds to and removes from a selection", async () => {
    const onChange = setup({ towns: ["BISHAN", "ANG MO KIO"] });
    expect(screen.getByRole("checkbox", { name: "Bishan" })).toBeChecked();
    expect(screen.getByRole("checkbox", { name: "Punggol" })).not.toBeChecked();
    await userEvent.click(screen.getByRole("checkbox", { name: "Bishan" }));
    expect(onChange).toHaveBeenLastCalledWith(filters({ towns: ["ANG MO KIO"] }));
    await userEvent.click(screen.getByRole("checkbox", { name: "Punggol" }));
    expect(onChange).toHaveBeenLastCalledWith(filters({ towns: ["BISHAN", "ANG MO KIO", "PUNGGOL"] }));
  });

  it("chooses the sales period from the months the data covers", async () => {
    const onChange = setup();
    const from = screen.getByLabelText("From");
    expect(within(from).getAllByRole("option")).toHaveLength(1 + 120); // "Earliest" and Jan 2017 to Dec 2026
    expect(within(screen.getByLabelText("To")).getByRole("option", { name: "Dec 2026 (partial)" })).toBeInTheDocument();
    await userEvent.selectOptions(from, "2024-01");
    expect(onChange).toHaveBeenLastCalledWith(filters({ from: "2024-01" }));
    await userEvent.selectOptions(screen.getByLabelText("To"), "2024-12");
    expect(onChange).toHaveBeenLastCalledWith(filters({ to: "2024-12" }));
  });

  it("clears a bound by choosing the open option", async () => {
    const onChange = setup({ from: "2024-01", to: "2024-12" });
    await userEvent.selectOptions(screen.getByLabelText("From"), "");
    expect(onChange).toHaveBeenLastCalledWith(filters({ to: "2024-12" }));
  });

  it("never offers a From after the To, or a To before the From", () => {
    setup({ from: "2024-03", to: "2024-06" });
    const from = screen.getByLabelText("From");
    expect(within(from).getByRole("option", { name: "Jun 2024" })).toBeInTheDocument();
    expect(within(from).queryByRole("option", { name: "Jul 2024" })).not.toBeInTheDocument();
    const to = screen.getByLabelText("To");
    expect(within(to).getByRole("option", { name: "Mar 2024" })).toBeInTheDocument();
    expect(within(to).queryByRole("option", { name: "Feb 2024" })).not.toBeInTheDocument();
  });

  it("applies a price bound when the field loses focus, not on every keystroke", async () => {
    const onChange = setup();
    await userEvent.type(screen.getByLabelText("Minimum price"), "400000");
    expect(onChange).not.toHaveBeenCalled();
    await userEvent.tab();
    expect(onChange).toHaveBeenCalledWith(filters({ priceMin: 400000 }));
  });

  it("applies a price bound on Enter and clears it when emptied", async () => {
    const onChange = setup({ priceMax: 900000 });
    await userEvent.type(screen.getByLabelText("Minimum price"), "400000{Enter}");
    expect(onChange).toHaveBeenLastCalledWith(filters({ priceMin: 400000, priceMax: 900000 }));
    await userEvent.clear(screen.getByLabelText("Maximum price"));
    await userEvent.tab();
    expect(onChange).toHaveBeenLastCalledWith(EMPTY_FILTERS);
  });

  it("refuses a minimum above the maximum and says why", async () => {
    const onChange = setup({ priceMax: 300000 });
    await userEvent.type(screen.getByLabelText("Minimum price"), "400000");
    await userEvent.tab();
    expect(onChange).not.toHaveBeenCalled();
    expect(await screen.findByRole("alert")).toHaveTextContent("Minimum price must not be above the maximum");
  });

  it("disables Reset while nothing is selected, and links the CSV export", () => {
    setup();
    expect(screen.getByRole("button", { name: "Reset" })).toBeDisabled();
    expect(screen.getByRole("link", { name: "Export CSV" })).toHaveAttribute("href", CSV);
  });

  it("resets to no filters", async () => {
    const onChange = setup({ towns: ["BISHAN"], from: "2024-01" });
    await userEvent.click(screen.getByRole("button", { name: "Reset" }));
    expect(onChange).toHaveBeenCalledWith(EMPTY_FILTERS);
  });

  it("shows how many options of a group are selected", () => {
    setup({ towns: ["BISHAN", "ANG MO KIO"] });
    expect(screen.getByRole("group", { name: "Town (2 selected)" })).toBeInTheDocument();
    expect(screen.getByRole("group", { name: "Flat type" })).toBeInTheDocument();
  });

  it("can be folded away on a small screen", async () => {
    setup();
    const toggle = screen.getByRole("button", { name: "Show filters" });
    expect(toggle).toHaveAttribute("aria-expanded", "false");
    await userEvent.click(toggle);
    expect(screen.getByRole("button", { name: "Hide filters" })).toHaveAttribute("aria-expanded", "true");
  });
});

describe("KpiRow", () => {
  const meta = META;

  it("partialMonthIsLabelled", () => {
    // brief: partialMonthIsLabelled
    render(<KpiRow summary={SUMMARY} meta={meta} filters={EMPTY_FILTERS} />);
    expect(screen.getByText("Dec 2026 (partial)")).toBeInTheDocument();
    expect(screen.getByText("12 months to Nov 2026")).toBeInTheDocument();
  });

  it("shows the headline numbers in the backend's formats", () => {
    render(<KpiRow summary={SUMMARY} meta={meta} filters={EMPTY_FILTERS} />);
    const kpis = screen.getByRole("region", { name: "Key figures" });
    expect(within(kpis).getByText("246,582")).toBeInTheDocument();
    expect(within(kpis).getByText("S$630,000")).toBeInTheDocument();
    expect(within(kpis).getByText("S$6,121")).toBeInTheDocument();
    expect(within(kpis).getByText("+1.9%")).toBeInTheDocument();
  });

  it("does not call the latest month partial when the selection stops earlier", () => {
    const summary = { ...SUMMARY, latestMonth: "2026-06", latestMonthPartial: false };
    render(<KpiRow summary={summary} meta={meta} filters={filters({ to: "2026-06" })} />);
    expect(screen.getByText("Jun 2026")).toBeInTheDocument();
    expect(screen.queryByText(/partial/)).not.toBeInTheDocument();
    expect(screen.getByText("12 months to Jun 2026")).toBeInTheDocument();
  });

  it("says why the year-on-year change is missing instead of showing a number", () => {
    render(<KpiRow summary={{ ...SUMMARY, yoyPct: null }} meta={meta} filters={EMPTY_FILTERS} />);
    expect(screen.getByText("n/a")).toBeInTheDocument();
    expect(screen.getByText("Too few sales in one of the two years")).toBeInTheDocument();
  });

  it("marks a fall with its sign and an arrow glyph that screen readers skip", () => {
    render(<KpiRow summary={{ ...SUMMARY, yoyPct: -6.8 }} meta={meta} filters={EMPTY_FILTERS} />);
    expect(screen.getByText("-6.8%")).toBeInTheDocument();
    expect(screen.getByText("▼")).toHaveAttribute("aria-hidden", "true");
  });

  it("shows placeholders until the numbers arrive", () => {
    render(<KpiRow summary={null} meta={null} filters={EMPTY_FILTERS} />);
    expect(within(screen.getByRole("region", { name: "Key figures" })).getAllByText("–")).toHaveLength(4);
  });
});

describe("ChartCard", () => {
  const table = {
    head: ["Month", "Median price"],
    rows: [
      ["Jun 2026", "S$610,000"],
      ["Nov 2026", "S$630,000"],
    ],
  };
  const summary = "Median price rose 3.2% from S$610,000 in Jun 2026 to S$630,000 in Nov 2026.";

  it("chartHasTextAlternative", async () => {
    // brief: chartHasTextAlternative
    render(
      <ChartCard title="Median price over time" summary={summary} table={table}>
        <svg data-testid="plot" />
      </ChartCard>,
    );
    expect(screen.getByRole("figure", { name: "Median price over time" })).toBeInTheDocument();
    expect(screen.getByText(summary)).toBeInTheDocument();
    expect(screen.queryByRole("table")).not.toBeInTheDocument();

    const toggle = screen.getByRole("button", { name: "Show table" });
    expect(toggle).toHaveAttribute("aria-expanded", "false");
    await userEvent.click(toggle);

    const shown = screen.getByRole("table", { name: /median price over time/i });
    expect(within(shown).getByRole("columnheader", { name: "Median price" })).toBeInTheDocument();
    expect(within(shown).getByRole("cell", { name: "S$610,000" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Hide table" })).toHaveAttribute("aria-expanded", "true");

    await userEvent.click(screen.getByRole("button", { name: "Hide table" }));
    expect(screen.queryByRole("table")).not.toBeInTheDocument();
  });

  it("hides the picture from assistive technology, since the summary and table say the same", () => {
    render(
      <ChartCard title="T" summary="S" table={table}>
        <svg data-testid="plot" />
      </ChartCard>,
    );
    expect(screen.getByTestId("plot").closest("[aria-hidden='true']")).not.toBeNull();
  });

  it("renders the controls and the note it is given", () => {
    render(
      <ChartCard title="T" summary="S" table={table} actions={<button>Do it</button>} note="A note under the chart">
        <svg />
      </ChartCard>,
    );
    expect(screen.getByRole("button", { name: "Do it" })).toBeInTheDocument();
    expect(screen.getByText("A note under the chart")).toBeInTheDocument();
  });
});

describe("chart cards", () => {
  it("the trend chart summarises itself, flags the partial month and offers its controls", async () => {
    const onMetricChange = vi.fn();
    const onGroupByChange = vi.fn();
    render(
      <TrendChart
        series={TREND}
        metric="MEDIAN_PRICE"
        groupBy="NONE"
        onMetricChange={onMetricChange}
        onGroupByChange={onGroupByChange}
      />,
    );
    expect(screen.getByRole("figure", { name: "Median price over time" })).toBeInTheDocument();
    expect(screen.getByText(/Median price rose 3.2% from S\$610,000 in Jun 2026/)).toBeInTheDocument();
    expect(screen.getByText(/Dec 2026 is partial/)).toBeInTheDocument();
    await userEvent.selectOptions(screen.getByLabelText("Measure"), "MEDIAN_PSM");
    expect(onMetricChange).toHaveBeenCalledWith("MEDIAN_PSM");
    await userEvent.selectOptions(screen.getByLabelText("Group by"), "TOWN");
    expect(onGroupByChange).toHaveBeenCalledWith("TOWN");
    await userEvent.click(screen.getByRole("button", { name: "Show table" }));
    expect(screen.getByRole("cell", { name: "Dec 2026 (partial)" })).toBeInTheDocument();
  });

  it("the trend chart is titled by what it shows and groups by town", () => {
    render(
      <TrendChart series={TREND_BY_TOWN} metric="COUNT" groupBy="TOWN" onMetricChange={vi.fn()} onGroupByChange={vi.fn()} />,
    );
    expect(screen.getByRole("figure", { name: "Number of sales over time, by town" })).toBeInTheDocument();
    expect(screen.getByLabelText("Group by")).toHaveValue("TOWN");
    expect(screen.getByLabelText("Measure")).toHaveValue("COUNT");
  });

  it("the ranking chart lists every ranked town and says which are left out", async () => {
    const onMetricChange = vi.fn();
    render(<RankingChart ranking={RANKING} metric="MEDIAN_PRICE" onMetricChange={onMetricChange} />);
    expect(screen.getByRole("figure", { name: "Median price by town" })).toBeInTheDocument();
    expect(screen.getByText(/Bishan is highest at S\$880,000 and Punggol lowest at S\$600,000/)).toBeInTheDocument();
    expect(screen.getByText(/Towns with fewer than 30 sales are not ranked/)).toBeInTheDocument();
    await userEvent.selectOptions(screen.getByLabelText("Ranking measure"), "MEDIAN_PSM");
    expect(onMetricChange).toHaveBeenCalledWith("MEDIAN_PSM");
    await userEvent.click(screen.getByRole("button", { name: "Show table" }));
    const row = screen.getByRole("row", { name: /Punggol/ });
    expect(
      within(row)
        .getAllByRole("cell")
        .map((c) => c.textContent),
    ).toEqual(["4", "Punggol", "S$600,000", "900", "n/a", "n/a"]);
  });

  it("the histogram, lease and storey charts each carry a summary and a table", async () => {
    render(
      <>
        <HistogramChart histogram={HISTOGRAM} />
        <LeaseChart lease={LEASE} />
        <StoreyChart storey={STOREY} />
      </>,
    );
    expect(screen.getByRole("figure", { name: "Price distribution" })).toBeInTheDocument();
    expect(screen.getByRole("figure", { name: "Price per sqm by remaining lease" })).toBeInTheDocument();
    expect(screen.getByRole("figure", { name: "Price per sqm by storey" })).toBeInTheDocument();
    expect(screen.getByText(/220 sales\. The most common price band is S\$600,000 to S\$700,000/)).toBeInTheDocument();
    expect(screen.getByText(/correlation of 0\.46/i)).toBeInTheDocument();
    expect(screen.getByText(/rises 4\.5% from S\$5,500 on storeys 01 to 03/)).toBeInTheDocument();
    const toggles = screen.getAllByRole("button", { name: "Show table" });
    expect(toggles).toHaveLength(3);
    await userEvent.click(toggles[1]!);
    expect(screen.getByRole("cell", { name: "50–59 years" })).toBeInTheDocument();
  });
});

describe("TransactionsTable", () => {
  const setup = (over: Partial<Parameters<typeof TransactionsTable>[0]> = {}) => {
    const onSort = vi.fn();
    const onPage = vi.fn();
    render(<TransactionsTable page={TRANSACTIONS} sort="month" order="desc" onSort={onSort} onPage={onPage} {...over} />);
    return { onSort, onPage };
  };

  it("tableSortCallsBack", async () => {
    // brief: tableSortCallsBack
    const { onSort } = setup();
    await userEvent.click(screen.getByRole("button", { name: "Price" }));
    expect(onSort).toHaveBeenCalledWith("price", "desc");
  });

  it("starts a text column ascending and flips the column that is already sorted", async () => {
    const { onSort } = setup();
    await userEvent.click(screen.getByRole("button", { name: "Town" }));
    expect(onSort).toHaveBeenLastCalledWith("town", "asc");
    await userEvent.click(screen.getByRole("button", { name: "Month" }));
    expect(onSort).toHaveBeenLastCalledWith("month", "asc");
  });

  it("says which column is sorted, and which way, to assistive technology", () => {
    setup({ sort: "price", order: "asc" });
    expect(screen.getByRole("columnheader", { name: "Price" })).toHaveAttribute("aria-sort", "ascending");
    expect(screen.getByRole("columnheader", { name: "Month" })).toHaveAttribute("aria-sort", "none");
    expect(screen.getByRole("columnheader", { name: "Block" })).not.toHaveAttribute("aria-sort");
  });

  it("formats each sale the way a reader expects", () => {
    setup();
    const [first, second] = screen.getAllByRole("row").slice(1);
    expect(
      within(first!)
        .getAllByRole("cell")
        .map((c) => c.textContent),
    ).toEqual([
      "Nov 2026",
      "Ang Mo Kio",
      "4 Room",
      "406",
      "Ang Mo Kio Ave 10",
      "10 to 12",
      "92",
      "New Generation",
      "1979",
      "52 yrs 9 mths",
      "S$580,000",
      "S$6,304",
    ]);
    expect(within(second!).getByRole("cell", { name: "Kallang/Whampoa" })).toBeInTheDocument();
    expect(within(second!).getByRole("cell", { name: "S$745,000" })).toBeInTheDocument();
    expect(within(second!).getByRole("cell", { name: "n/a" })).toBeInTheDocument();
  });

  it("pages forwards and back, and says where it is", async () => {
    const { onPage } = setup();
    expect(screen.getByText("Showing 1–2 of 2,106")).toBeInTheDocument();
    expect(screen.getByText("Page 1 of 85")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Previous" })).toBeDisabled();
    await userEvent.click(screen.getByRole("button", { name: "Next" }));
    expect(onPage).toHaveBeenCalledWith(2);
  });

  it("cannot go past the last page", async () => {
    const { onPage } = setup({ page: { ...TRANSACTIONS, page: 85, total: 2106 } });
    expect(screen.getByText("Page 85 of 85")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Next" })).toBeDisabled();
    await userEvent.click(screen.getByRole("button", { name: "Previous" }));
    expect(onPage).toHaveBeenCalledWith(84);
  });

  it("scrolls sideways on a narrow screen instead of squeezing the columns", () => {
    setup();
    expect(screen.getByRole("table").closest(".scroll")).not.toBeNull();
  });
});

describe("EmptyState and ErrorBanner", () => {
  it("offers a way out of an empty result", async () => {
    const onReset = vi.fn();
    render(<EmptyState onReset={onReset} />);
    expect(screen.getByRole("status")).toHaveTextContent("No sales match these filters");
    await userEvent.click(screen.getByRole("button", { name: "Reset filters" }));
    expect(onReset).toHaveBeenCalled();
  });

  it("has no reset button when there is nothing to reset", () => {
    render(<EmptyState />);
    expect(screen.getByText("No sales match these filters")).toBeInTheDocument();
    expect(screen.queryByRole("button")).not.toBeInTheDocument();
  });

  it("announces an error and can try again", async () => {
    const onRetry = vi.fn();
    render(<ErrorBanner message="Cannot reach the API" onRetry={onRetry} />);
    const alert = screen.getByRole("alert");
    expect(alert).toHaveTextContent("Cannot reach the API");
    await userEvent.click(within(alert).getByRole("button", { name: "Try again" }));
    expect(onRetry).toHaveBeenCalled();
  });

  it("shows an error with nothing to retry as plain text", () => {
    render(<ErrorBanner message="Nope" />);
    expect(screen.getByRole("alert")).toHaveTextContent("Nope");
    expect(screen.queryByRole("button")).not.toBeInTheDocument();
  });
});

describe("Nav", () => {
  it("links the three pages and marks the current one", () => {
    render(<Nav current="insights" provenance={META.provenance} />);
    const nav = screen.getByRole("navigation", { name: "Main" });
    expect(within(nav).getByRole("link", { name: "Explorer" })).toHaveAttribute("href", "/");
    expect(within(nav).getByRole("link", { name: "Insights" })).toHaveAttribute("href", "/insights");
    expect(within(nav).getByRole("link", { name: "Ask" })).toHaveAttribute("href", "/ask");
    expect(within(nav).getByRole("link", { name: "Insights" })).toHaveAttribute("aria-current", "page");
    expect(within(nav).getByRole("link", { name: "Explorer" })).not.toHaveAttribute("aria-current");
  });

  it("says where the data came from and when, and flags a fallback", () => {
    const { rerender } = render(<Nav current="explorer" provenance={META.provenance} />);
    expect(screen.getByText("Data: Snapshot, 14 Dec 2026")).toBeInTheDocument();
    rerender(<Nav current="explorer" provenance={{ ...META.provenance, mode: "LIVE" }} />);
    expect(screen.getByText("Data: Live, 14 Dec 2026")).toBeInTheDocument();
    rerender(<Nav current="explorer" provenance={{ ...META.provenance, degraded: true }} />);
    expect(screen.getByText("Data: Snapshot, 14 Dec 2026 (fallback)")).toBeInTheDocument();
    rerender(<Nav current="explorer" />);
    expect(screen.queryByText(/^Data:/)).not.toBeInTheDocument();
  });
});

describe("useExplorer", () => {
  type Props = { f: ReturnType<typeof filters>; o: ExplorerOptions };
  const run = (f = filters(), o: ExplorerOptions = {}) =>
    renderHook((p: Props) => useExplorer(p.f, p.o), { initialProps: { f, o } as Props });

  it("fetches every panel in parallel, once, and hands back typed data", async () => {
    const api = mockApi();
    const { result } = run();
    expect(result.current.loading).toBe(true);
    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current).toMatchObject({
      meta: META,
      summary: SUMMARY,
      trend: TREND,
      ranking: RANKING,
      histogram: HISTOGRAM,
      lease: LEASE,
      storey: STOREY,
      page: TRANSACTIONS,
      error: null,
    });
    expect(api.urls().sort()).toEqual(
      [
        "/api/meta",
        "/api/summary",
        "/api/trend?metric=MEDIAN_PRICE&groupBy=NONE&top=5",
        "/api/towns/ranking?metric=MEDIAN_PRICE&windowMonths=12&compareYears=5",
        "/api/distribution?bins=30",
        "/api/lease-effect?binYears=10",
        "/api/storey-premium",
        "/api/transactions?sort=month&order=desc&page=1&size=25",
      ].sort(),
    );
  });

  it("aborts the requests a filter change makes stale, and ignores a late answer", async () => {
    const slow = deferred<unknown>();
    let n = 0;
    const api = mockApi({ "/api/summary": () => (n++ === 0 ? slow.promise : { ...SUMMARY, transactions: 42 }) });
    const { result, rerender } = run();
    await waitFor(() => expect(api.to("/api/summary")).toHaveLength(1));
    rerender({ f: filters({ towns: ["BISHAN"] }), o: {} });
    await waitFor(() => expect(result.current.summary?.transactions).toBe(42));
    expect(api.to("/api/summary")[0]?.init?.signal?.aborted).toBe(true);
    expect(api.to("/api/summary")[1]?.init?.signal?.aborted).toBe(false);

    await act(async () => {
      slow.resolve(SUMMARY);
      await slow.promise;
    });
    expect(result.current.summary?.transactions).toBe(42);
  });

  it("keeps the last answer on screen while the next one loads", async () => {
    const next = deferred<unknown>();
    let n = 0;
    mockApi({ "/api/summary": () => (n++ === 0 ? SUMMARY : next.promise) });
    const { result, rerender } = run();
    await waitFor(() => expect(result.current.summary).toEqual(SUMMARY));
    rerender({ f: filters({ towns: ["BISHAN"] }), o: {} });
    await waitFor(() => expect(result.current.loading).toBe(true));
    expect(result.current.summary).toEqual(SUMMARY);
    await act(async () => {
      next.resolve(ZERO_SUMMARY);
      await next.promise;
    });
    await waitFor(() => expect(result.current.summary).toEqual(ZERO_SUMMARY));
  });

  it("refetches only what a control change touches", async () => {
    const api = mockApi();
    const { result, rerender } = run();
    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(api.calls).toHaveLength(8);

    rerender({ f: filters(), o: { sort: "price", order: "asc", page: 3 } });
    await waitFor(() => expect(api.to("/api/transactions")).toHaveLength(2));
    expect(api.to("/api/transactions")[1]?.url.search).toBe("?sort=price&order=asc&page=3&size=25");
    expect(api.calls).toHaveLength(9);

    rerender({ f: filters(), o: { sort: "price", order: "asc", page: 3, groupBy: "TOWN", metric: "MEDIAN_PSM" } });
    await waitFor(() => expect(api.to("/api/trend")).toHaveLength(2));
    expect(api.to("/api/trend")[1]?.url.search).toBe("?metric=MEDIAN_PSM&groupBy=TOWN&top=5");
    expect(api.calls).toHaveLength(10);

    rerender({
      f: filters(),
      o: { sort: "price", order: "asc", page: 3, groupBy: "TOWN", metric: "MEDIAN_PSM", rankMetric: "MEDIAN_PSM" },
    });
    await waitFor(() => expect(api.to("/api/towns/ranking")).toHaveLength(2));
    expect(api.calls).toHaveLength(11);
  });

  it("does not refetch the filter options when the filters change", async () => {
    const api = mockApi();
    const { result, rerender } = run();
    await waitFor(() => expect(result.current.loading).toBe(false));
    rerender({ f: filters({ towns: ["BISHAN"] }), o: {} });
    await waitFor(() => expect(api.to("/api/summary")).toHaveLength(2));
    expect(api.to("/api/meta")).toHaveLength(1);
  });

  it("reports an error, drops the data it belongs to, and refetches on retry", async () => {
    let fail = true;
    const api = mockApi({
      "/api/summary": () => (fail ? jsonResponse({ title: "Server Error", status: 500, detail: "Boom" }, 500) : SUMMARY),
    });
    const { result } = run();
    await waitFor(() => expect(result.current.error?.message).toBe("Boom"));
    expect(result.current.summary).toBeNull();

    fail = false;
    act(() => result.current.retry());
    await waitFor(() => expect(result.current.error).toBeNull());
    await waitFor(() => expect(result.current.summary).toEqual(SUMMARY));
    expect(api.to("/api/summary")).toHaveLength(2);
  });
});

describe("Explorer page", () => {
  const keyFigures = () => screen.findByRole("region", { name: "Key figures" });

  it("shows the KPIs, five charts and the table once the data arrives", async () => {
    mockApi();
    render(<Home />);
    expect(await within(await keyFigures()).findByText("246,582")).toBeInTheDocument();
    expect(await screen.findByRole("table", { name: "Transactions" })).toBeInTheDocument();
    for (const title of [
      "Median price over time",
      "Median price by town",
      "Price distribution",
      "Price per sqm by remaining lease",
      "Price per sqm by storey",
    ]) {
      expect(await screen.findByRole("figure", { name: title })).toBeInTheDocument();
    }
    expect(screen.getAllByRole("figure")).toHaveLength(5);
    expect(screen.getByRole("heading", { level: 1, name: "Analyse SG HDB" })).toBeInTheDocument();
    expect(screen.getByText("Data: Snapshot, 14 Dec 2026")).toBeInTheDocument();
    expect(screen.getByText(/Singapore Open Data Licence v1\.0/)).toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("showsEmptyStateWhenNothingMatches", async () => {
    // brief: showsEmptyStateWhenNothingMatches
    mockApi({
      "/api/summary": NOTHING.summary,
      "/api/trend": NOTHING.trend,
      "/api/towns/ranking": NOTHING.ranking,
      "/api/distribution": NOTHING.histogram,
      "/api/lease-effect": NOTHING.lease,
      "/api/storey-premium": NOTHING.storey,
      "/api/transactions": NOTHING.transactions,
    });
    render(<Home />);
    expect(await screen.findByText("No sales match these filters")).toBeInTheDocument();
    expect(screen.queryAllByRole("figure")).toHaveLength(0);
    expect(screen.queryByRole("table")).not.toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
    expect(screen.getByRole("checkbox", { name: "Bishan" })).toBeInTheDocument(); // the filters stay, so the user can change them
  });

  it("brings the results back when the empty state's reset is used", async () => {
    const none = (u: URL) => u.searchParams.has("town");
    const api = mockApi({
      "/api/summary": (u: URL) => (none(u) ? ZERO_SUMMARY : SUMMARY),
      "/api/trend": (u: URL) => (none(u) ? [] : TREND),
      "/api/towns/ranking": (u: URL) => (none(u) ? NOTHING.ranking : RANKING),
      "/api/distribution": (u: URL) => (none(u) ? NOTHING.histogram : HISTOGRAM),
      "/api/lease-effect": (u: URL) => (none(u) ? NOTHING.lease : LEASE),
      "/api/storey-premium": (u: URL) => (none(u) ? [] : STOREY),
      "/api/transactions": (u: URL) => (none(u) ? NOTHING.transactions : TRANSACTIONS),
    });
    render(<Home />);
    await within(await keyFigures()).findByText("246,582");
    await userEvent.click(screen.getByRole("checkbox", { name: "Punggol" }));
    expect(await screen.findByText("No sales match these filters")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Reset filters" }));
    expect(await within(await keyFigures()).findByText("246,582")).toBeInTheDocument();
    expect(screen.queryByText("No sales match these filters")).not.toBeInTheDocument();
    expect(api.to("/api/summary").at(-1)?.url.search).toBe("");
  });

  it("showsErrorBanner", async () => {
    // brief: showsErrorBanner
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("Failed to fetch")));
    render(<Home />);
    const alerts = await screen.findAllByRole("alert");
    expect(alerts).toHaveLength(1); // eight panels fail, the user sees one message
    expect(alerts[0]).toHaveTextContent("Cannot reach the API at http://localhost:8080. Is the backend running?");
  });

  it("shows the API's own explanation and recovers when the user retries", async () => {
    let down = true;
    mockApi({
      "/api/meta": () =>
        down
          ? jsonResponse(
              { title: "Service Unavailable", status: 503, detail: "The dataset is still loading" },
              503,
              "application/problem+json",
            )
          : META,
    });
    render(<Home />);
    const alert = await screen.findByRole("alert");
    expect(alert).toHaveTextContent("The dataset is still loading");
    down = false;
    await userEvent.click(within(alert).getByRole("button", { name: "Try again" }));
    await waitFor(() => expect(screen.queryByRole("alert")).not.toBeInTheDocument());
    expect(await screen.findByRole("checkbox", { name: "Bishan" })).toBeInTheDocument();
  });

  it("refetches the data for a filter and goes back to the first page", async () => {
    const api = mockApi();
    render(<Home />);
    await screen.findByRole("table", { name: "Transactions" });
    await userEvent.click(screen.getByRole("button", { name: "Next" }));
    await waitFor(() => expect(api.urls()).toContain("/api/transactions?sort=month&order=desc&page=2&size=25"));

    await userEvent.click(screen.getByRole("checkbox", { name: "Bishan" }));
    await waitFor(() => expect(api.urls()).toContain("/api/summary?town=BISHAN"));
    expect(api.urls()).toContain("/api/transactions?town=BISHAN&sort=month&order=desc&page=1&size=25");
    expect(api.urls()).toContain("/api/trend?town=BISHAN&metric=MEDIAN_PRICE&groupBy=NONE&top=5");
    expect(api.to("/api/meta")).toHaveLength(1);
    expect(screen.getByRole("link", { name: "Export CSV" })).toHaveAttribute("href", `${CSV}?town=BISHAN`);
  });

  it("sorts on the server when a header is clicked, and only the table reloads", async () => {
    const api = mockApi();
    render(<Home />);
    await screen.findByRole("table", { name: "Transactions" });
    const before = api.calls.length;
    await userEvent.click(screen.getByRole("button", { name: "Price" }));
    await waitFor(() => expect(api.urls()).toContain("/api/transactions?sort=price&order=desc&page=1&size=25"));
    expect(api.calls.length).toBe(before + 1);
  });

  it("changes the trend's measure and grouping without touching the other panels", async () => {
    const api = mockApi();
    render(<Home />);
    await screen.findByRole("figure", { name: "Median price over time" });
    const before = api.calls.length;
    await userEvent.selectOptions(screen.getByLabelText("Group by"), "TOWN");
    await waitFor(() => expect(api.urls()).toContain("/api/trend?metric=MEDIAN_PRICE&groupBy=TOWN&top=5"));
    await userEvent.selectOptions(screen.getByLabelText("Measure"), "MEDIAN_PSM");
    await waitFor(() => expect(api.urls()).toContain("/api/trend?metric=MEDIAN_PSM&groupBy=TOWN&top=5"));
    expect(api.calls.length).toBe(before + 2);
    expect(await screen.findByRole("figure", { name: "Median price per sqm over time, by town" })).toBeInTheDocument();
  });

  it("has landmarks for the filters, the results and the navigation", async () => {
    mockApi();
    render(<Home />);
    await screen.findByRole("table", { name: "Transactions" });
    expect(screen.getByRole("navigation", { name: "Main" })).toBeInTheDocument();
    expect(screen.getByRole("complementary", { name: "Filters" })).toBeInTheDocument();
    expect(screen.getByRole("main")).toBeInTheDocument();
  });
});
