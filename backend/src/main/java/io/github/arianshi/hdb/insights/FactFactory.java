package io.github.arianshi.hdb.insights;

import static io.github.arianshi.hdb.insights.Format.change;
import static io.github.arianshi.hdb.insights.Format.month;
import static io.github.arianshi.hdb.insights.Format.sgd;
import static io.github.arianshi.hdb.insights.Format.town;

import io.github.arianshi.hdb.AppProperties;
import io.github.arianshi.hdb.analytics.LeaseEffect;
import io.github.arianshi.hdb.analytics.LeaseService;
import io.github.arianshi.hdb.analytics.Metric;
import io.github.arianshi.hdb.analytics.Stats;
import io.github.arianshi.hdb.analytics.Window;
import io.github.arianshi.hdb.data.DataService;
import io.github.arianshi.hdb.data.DatasetState;
import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.data.GroupStat;
import io.github.arianshi.hdb.data.LeaseBin;
import io.github.arianshi.hdb.data.MonthlyStat;
import io.github.arianshi.hdb.data.ResaleRepository;
import io.github.arianshi.hdb.data.GroupBy;
import io.github.arianshi.hdb.data.SaleRow;
import io.github.arianshi.hdb.data.StoreyStat;
import io.github.arianshi.hdb.ingest.Provenance;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Builds each fact from the analytics. Every method returns empty when the data is too thin to say something true, so a
 * fact is either sound or absent. Only complete months are used: the month still in progress is excluded everywhere.
 */
@Component
@Profile("!refresh-snapshot")
public class FactFactory {

    private static final double ANOMALY_Z = 3.5;
    private static final int MIN_MONTHS_FOR_ANOMALIES = 6;
    private static final int ANOMALIES_SHOWN = 3;
    private static final int LEASE_BIN_YEARS = 10;

    private final ResaleRepository repository;
    private final DataService data;
    private final AppProperties props;
    private final LeaseService lease;

    public FactFactory(ResaleRepository repository, DataService data, AppProperties props, LeaseService lease) {
        this.repository = repository;
        this.data = data;
        this.props = props;
        this.lease = lease;
    }

    /** Year-on-year (or longer) growth of the median for the selection, over a window of {@code windowMonths}. */
    public Optional<Fact> growth(String id, Filters f, Metric metric, int windowMonths, int yearsBack) {
        DatasetState state = data.current();
        Window cur = windowEnding(state, f, windowMonths);
        Window prev = shift(cur, yearsBack);
        GroupStat now = repository.overall(f.withMonths(cur.from(), cur.to()));
        GroupStat before = repository.overall(f.withMonths(prev.from(), prev.to()));
        Double cv = valueOf(now, metric);
        Double pv = valueOf(before, metric);
        if (!enough(now) || !enough(before) || cv == null || pv == null) {
            return Optional.empty();
        }
        Double changePct = Stats.pctChange(pv, cv);
        if (changePct == null) {
            return Optional.empty();
        }
        Map<String, FactValue> values = new LinkedHashMap<>();
        values.put("current", money(cv, metric));
        values.put("previous", money(pv, metric));
        values.put("change", new FactValue(changePct, Unit.PCT, Format.pct(changePct, true)));
        String cagrText = "";
        if (yearsBack >= 2) {
            Double cagr = Stats.cagr(pv, cv, yearsBack);
            if (cagr != null) {
                values.put("cagr", new FactValue(cagr, Unit.PCT, Format.pct(cagr, true)));
                cagrText = " (" + Format.pct(cagr, true) + " a year)";
            }
        }
        String statement = label(metric) + " " + change(changePct) + " from " + sgd(pv) + " (" + periodText(prev)
                + ") to " + sgd(cv) + " (" + periodText(cur) + ")." + cagrText;
        return Optional.of(fact(id, FactKind.GROWTH, statement, values, scope(f), new Window(prev.from(), cur.to()), 0.9, state));
    }

    /** The towns with the highest (or lowest) median over a window, among towns with enough sales. */
    public Optional<Fact> topTowns(String id, Filters f, Metric metric, int windowMonths, int n, boolean highest) {
        DatasetState state = data.current();
        Window cur = windowEnding(state, f, windowMonths);
        List<GroupStat> ranked = rankedTowns(f, cur, metric, highest);
        List<GroupStat> top = ranked.subList(0, Math.min(n, ranked.size()));
        if (top.isEmpty()) {
            return Optional.empty();
        }
        Map<String, FactValue> values = new LinkedHashMap<>();
        List<String> items = new ArrayList<>();
        for (GroupStat t : top) {
            double v = valueOf(t, metric);
            values.put(Fact.TOWN_KEY + t.group(), money(v, metric));
            items.add(town(t.group()) + " at " + sgd(v));
        }
        String statement = (highest ? "Highest" : "Lowest") + " " + label(metric).toLowerCase() + " in " + periodText(cur)
                + ": " + Format.list(items) + ".";
        return Optional.of(fact(
                id,
                highest ? FactKind.TOP_TOWNS : FactKind.CHEAPEST_TOWNS,
                statement,
                values,
                scope(f),
                cur,
                highest ? 0.8 : 0.7,
                state));
    }

    /** The towns whose median changed most between two windows, most risen first. */
    public Optional<Fact> risers(String id, Filters f, Metric metric, int windowMonths, int yearsBack, int n) {
        DatasetState state = data.current();
        Window cur = windowEnding(state, f, windowMonths);
        Window prev = shift(cur, yearsBack);
        Map<String, GroupStat> before = byTown(f, prev);
        List<String[]> changes = new ArrayList<>();
        Map<String, Double> pctByTown = new LinkedHashMap<>();
        for (GroupStat now : byTown(f, cur).values()) {
            GroupStat was = before.get(now.group());
            if (!enough(now) || was == null || !enough(was)) {
                continue;
            }
            Double cv = valueOf(now, metric);
            Double pv = valueOf(was, metric);
            Double changePct = cv == null || pv == null ? null : Stats.pctChange(pv, cv);
            if (changePct != null) {
                pctByTown.put(now.group(), changePct);
            }
        }
        List<Map.Entry<String, Double>> sorted = new ArrayList<>(pctByTown.entrySet());
        sorted.sort(Map.Entry.<String, Double>comparingByValue().reversed().thenComparing(Map.Entry::getKey));
        List<Map.Entry<String, Double>> top = sorted.subList(0, Math.min(n, sorted.size()));
        if (top.isEmpty()) {
            return Optional.empty();
        }
        Map<String, FactValue> values = new LinkedHashMap<>();
        List<String> items = new ArrayList<>();
        for (Map.Entry<String, Double> e : top) {
            values.put(Fact.TOWN_KEY + e.getKey(), new FactValue(e.getValue(), Unit.PCT, Format.pct(e.getValue(), true)));
            items.add(town(e.getKey()) + " " + change(e.getValue()));
        }
        String statement = "Biggest changes in " + label(metric).toLowerCase() + " (" + periodText(prev) + " against "
                + periodText(cur) + "): " + Format.list(items) + ".";
        return Optional.of(fact(id, FactKind.RISERS, statement, values, scope(f), new Window(prev.from(), cur.to()), 0.6, state));
    }

    /**
     * How a monthly median moved across a window: the first year against the last year when the window is two years or
     * more, otherwise the first month against the last. Used for the trend lines in an answer.
     */
    public Optional<Fact> trendChange(String id, Filters f, Metric metric, Window w) {
        DatasetState state = data.current();
        YearMonth to = endOf(state, f.withMonths(w.from(), w.to()));
        YearMonth from = w.from();
        if (to.isBefore(from)) {
            return Optional.empty();
        }
        long months = java.time.temporal.ChronoUnit.MONTHS.between(from, to) + 1;
        int span = months >= 24 ? 12 : 1;
        Window start = new Window(from, from.plusMonths(span - 1L));
        Window end = new Window(to.minusMonths(span - 1L), to);
        GroupStat first = repository.overall(f.withMonths(start.from(), start.to()));
        GroupStat last = repository.overall(f.withMonths(end.from(), end.to()));
        Double sv = valueOf(first, metric);
        Double ev = valueOf(last, metric);
        if (!enough(first) || !enough(last) || sv == null || ev == null) {
            return Optional.empty();
        }
        Double changePct = Stats.pctChange(sv, ev);
        if (changePct == null) {
            return Optional.empty();
        }
        Map<String, FactValue> values = new LinkedHashMap<>();
        values.put("start", money(sv, metric));
        values.put("end", money(ev, metric));
        values.put("change", new FactValue(changePct, Unit.PCT, Format.pct(changePct, true)));
        String statement = label(metric) + " " + change(changePct) + " from " + sgd(sv) + " in " + periodText(start)
                + " to " + sgd(ev) + " in " + periodText(end) + ".";
        return Optional.of(fact(id, FactKind.GROWTH, statement, values, scope(f), new Window(from, to), 0.6, state));
    }

    /** Two named towns side by side over a window, with the difference between the first and the second. */
    public Optional<Fact> compare(String id, Filters f, Metric metric, Window w, List<String> towns) {
        DatasetState state = data.current();
        if (towns.size() < 2) {
            return Optional.empty();
        }
        Map<String, GroupStat> byTown = byTown(f.withMonths(w.from(), w.to()), w);
        GroupStat a = byTown.get(towns.get(0));
        GroupStat b = byTown.get(towns.get(1));
        if (a == null || b == null || !enough(a) || !enough(b)) {
            return Optional.empty();
        }
        Double av = valueOf(a, metric);
        Double bv = valueOf(b, metric);
        Double diff = av == null || bv == null ? null : Stats.pctChange(bv, av);
        if (diff == null) {
            return Optional.empty();
        }
        Map<String, FactValue> values = new LinkedHashMap<>();
        values.put(Fact.TOWN_KEY + a.group(), money(av, metric));
        values.put(Fact.TOWN_KEY + b.group(), money(bv, metric));
        values.put("difference", new FactValue(diff, Unit.PCT, Format.pct(diff, true)));
        String statement = town(a.group()) + " was " + sgd(av) + " against " + sgd(bv) + " for " + town(b.group())
                + " in " + periodText(w) + ", a difference of " + Format.pct(diff, false) + ".";
        return Optional.of(fact(id, FactKind.COMPARE, statement, values, Scope.ALL, w, 0.5, state));
    }

    /** How price per sqm moves between the shortest and the longest remaining leases. */
    public Optional<Fact> lease(String id, Filters f) {
        DatasetState state = data.current();
        Filters done = complete(state, f);
        LeaseEffect effect = lease.leaseEffect(done, LEASE_BIN_YEARS);
        List<LeaseBin> bins = effect.bins().stream().filter(b -> b.medianPsm() != null).toList();
        if (bins.size() < 2) {
            return Optional.empty();
        }
        LeaseBin first = bins.get(0);
        LeaseBin last = bins.get(bins.size() - 1);
        Map<String, FactValue> values = new LinkedHashMap<>();
        values.put("first.psm", new FactValue(first.medianPsm(), Unit.SGD_PER_SQM, sgd(first.medianPsm())));
        values.put("last.psm", new FactValue(last.medianPsm(), Unit.SGD_PER_SQM, sgd(last.medianPsm())));
        values.put("first.lo", years(first.loYears()));
        values.put("first.top", years(first.hiYears() - 1));
        values.put("last.lo", years(last.loYears()));
        values.put("last.top", years(last.hiYears() - 1));
        String direction = last.medianPsm() > first.medianPsm() ? "rises" : last.medianPsm() < first.medianPsm() ? "falls" : "stays level";
        StringBuilder statement = new StringBuilder()
                .append("Price per sqm ").append(direction).append(" from ").append(sgd(first.medianPsm()))
                .append(" with ").append(first.loYears()).append(" to ").append(first.hiYears() - 1)
                .append(" years of lease left to ").append(sgd(last.medianPsm()))
                .append(" with ").append(last.loYears()).append(" to ").append(last.hiYears() - 1).append(" years left");
        if (effect.correlation() != null) {
            double r = Math.round(effect.correlation() * 100) / 100.0;
            values.put("correlation", new FactValue(r, Unit.RATIO, String.format(java.util.Locale.ROOT, "%.2f", r)));
            long sales = effect.bins().stream().mapToLong(LeaseBin::n).sum();
            values.put("sales", new FactValue(sales, Unit.COUNT, Format.count(sales)));
            statement.append(" (correlation ").append(String.format(java.util.Locale.ROOT, "%.2f", r))
                    .append(" across ").append(Format.count(sales)).append(" sales)");
        }
        statement.append('.');
        return Optional.of(fact(id, FactKind.LEASE, statement.toString(), values, Scope.ALL, span(state, done), 0.5, state));
    }

    /** How price per sqm moves from the lowest storeys to the highest. */
    public Optional<Fact> storey(String id, Filters f) {
        DatasetState state = data.current();
        Filters done = complete(state, f);
        List<StoreyStat> bands = lease.storeyPremium(done).stream()
                .filter(b -> b.medianPsm() != null && b.n() >= props.minSample())
                .sorted(Comparator.comparingDouble(StoreyStat::storeyMid))
                .toList();
        if (bands.size() < 2) {
            return Optional.empty();
        }
        StoreyStat low = bands.get(0);
        StoreyStat high = bands.get(bands.size() - 1);
        Double change = Stats.pctChange(low.medianPsm(), high.medianPsm());
        if (change == null) {
            return Optional.empty();
        }
        int[] lowRange = storeys(low.storeyRange());
        int[] highRange = storeys(high.storeyRange());
        Map<String, FactValue> values = new LinkedHashMap<>();
        values.put("low.psm", new FactValue(low.medianPsm(), Unit.SGD_PER_SQM, sgd(low.medianPsm())));
        values.put("high.psm", new FactValue(high.medianPsm(), Unit.SGD_PER_SQM, sgd(high.medianPsm())));
        values.put("change", new FactValue(change, Unit.PCT, Format.pct(change, true)));
        values.put("low.from", storey(lowRange[0]));
        values.put("low.to", storey(lowRange[1]));
        values.put("high.from", storey(highRange[0]));
        values.put("high.to", storey(highRange[1]));
        String statement = "Median price per sqm " + change(change) + " from " + sgd(low.medianPsm()) + " on storeys "
                + storeyText(lowRange) + " to " + sgd(high.medianPsm()) + " on storeys " + storeyText(highRange) + ".";
        return Optional.of(fact(id, FactKind.STOREY, statement, values, Scope.ALL, span(state, done), 0.5, state));
    }

    /** The months whose median price per sqm moved far more than usual on the month before. */
    public Optional<Fact> anomalies(String id, Filters f) {
        DatasetState state = data.current();
        Filters done = complete(state, f);
        List<MonthlyStat> months = repository.monthly(done, GroupBy.NONE).stream()
                .filter(m -> m.medianPsm() != null && m.n() >= props.minSample())
                .sorted(Comparator.comparing(MonthlyStat::month))
                .toList();
        List<MonthlyStat> moves = new ArrayList<>();
        List<Double> changes = new ArrayList<>();
        for (int i = 1; i < months.size(); i++) {
            Double c = Stats.pctChange(months.get(i - 1).medianPsm(), months.get(i).medianPsm());
            if (c != null) {
                moves.add(months.get(i));
                changes.add(c);
            }
        }
        if (changes.size() < MIN_MONTHS_FOR_ANOMALIES) {
            return Optional.empty();
        }
        double[] z = Stats.robustZ(changes.stream().mapToDouble(Double::doubleValue).toArray());
        List<Integer> flagged = new ArrayList<>();
        for (int i = 0; i < z.length; i++) {
            if (Math.abs(z[i]) > ANOMALY_Z) {
                flagged.add(i);
            }
        }
        flagged.sort(Comparator.comparingDouble((Integer i) -> -Math.abs(z[i])).thenComparing(i -> moves.get(i).month()));
        List<Integer> shown = flagged.subList(0, Math.min(ANOMALIES_SHOWN, flagged.size()));
        if (shown.isEmpty()) {
            return Optional.empty();
        }
        Map<String, FactValue> values = new LinkedHashMap<>();
        List<String> items = new ArrayList<>();
        for (int i : shown) {
            YearMonth m = moves.get(i).month();
            double c = changes.get(i);
            values.put(m.toString(), new FactValue(c, Unit.PCT, Format.pct(c, true)));
            items.add(month(m) + " " + change(c) + " on the month before");
        }
        String statement = "Unusual monthly moves in median price per sqm: " + Format.list(items) + ".";
        return Optional.of(fact(id, FactKind.ANOMALIES, statement, values, scope(f), span(state, done), 0.4, state));
    }

    /** The single highest-priced sale in the selection. */
    public Optional<Fact> record(String id, Filters f) {
        DatasetState state = data.current();
        Filters done = complete(state, f);
        Optional<SaleRow> top = repository.topSale(done);
        if (top.isEmpty()) {
            return Optional.empty();
        }
        SaleRow s = top.get();
        Map<String, FactValue> values = new LinkedHashMap<>();
        values.put("price", new FactValue(s.resalePrice(), Unit.SGD, sgd(s.resalePrice())));
        values.put(Fact.TOWN_KEY + s.town(), new FactValue(s.resalePrice(), Unit.SGD, sgd(s.resalePrice())));
        String statement = "The highest sale in this selection was " + sgd(s.resalePrice()) + " for a "
                + Format.town(s.flatType()) + " flat in " + town(s.town()) + " in " + month(s.month()) + ".";
        return Optional.of(fact(id, FactKind.RECORD, statement, values, scope(f), new Window(s.month(), s.month()), 0.3, state));
    }

    // ---- helpers -----------------------------------------------------------------------------------------------

    private Fact fact(
            String id,
            FactKind kind,
            String statement,
            Map<String, FactValue> values,
            Scope scope,
            Window period,
            double importance,
            DatasetState state) {
        List<String> caveats = state.latestMonthPartial()
                ? List.of("Latest month (" + state.meta().latestMonth() + ") is partial and excluded")
                : List.of();
        return new Fact(
                id,
                kind,
                statement,
                values,
                scope,
                period,
                List.of("data.gov.sg:" + props.datasetId()),
                caveats,
                importance);
    }

    /** The last complete month the selection can reach: its own end, or the data's, whichever is earlier. */
    private static YearMonth endOf(DatasetState state, Filters f) {
        YearMonth last = state.lastCompleteMonth();
        return f.to() == null || f.to().isAfter(last) ? last : f.to();
    }

    private static Window windowEnding(DatasetState state, Filters f, int months) {
        YearMonth end = endOf(state, f);
        return new Window(end.minusMonths(months - 1L), end);
    }

    private static Window shift(Window w, int years) {
        return new Window(w.from().minusYears(years), w.to().minusYears(years));
    }

    /** The selection limited to complete months. */
    private static Filters complete(DatasetState state, Filters f) {
        return f.withMonths(f.from(), endOf(state, f));
    }

    /** The months the data covers, as far as the selection reaches them. */
    private static Window span(DatasetState state, Filters f) {
        YearMonth first = f.from() == null || f.from().isBefore(state.meta().firstMonth()) ? state.meta().firstMonth() : f.from();
        return new Window(first, endOf(state, f));
    }

    private boolean enough(GroupStat g) {
        return g.n() >= props.minSample();
    }

    private Map<String, GroupStat> byTown(Filters f, Window w) {
        Map<String, GroupStat> out = new LinkedHashMap<>();
        for (GroupStat g : repository.byTown(f.withMonths(w.from(), w.to()))) {
            out.put(g.group(), g);
        }
        return out;
    }

    private List<GroupStat> rankedTowns(Filters f, Window w, Metric metric, boolean highest) {
        Comparator<GroupStat> byValue = Comparator.comparing(g -> valueOf(g, metric));
        return byTown(f, w).values().stream()
                .filter(g -> enough(g) && valueOf(g, metric) != null)
                .sorted((highest ? byValue.reversed() : byValue).thenComparing(GroupStat::group))
                .toList();
    }

    private static Double valueOf(GroupStat g, Metric metric) {
        return switch (metric) {
            case MEDIAN_PRICE -> g.medianPrice();
            case MEDIAN_PSM -> g.medianPsm();
            case COUNT -> (double) g.n();
        };
    }

    private static FactValue money(double v, Metric metric) {
        return metric == Metric.MEDIAN_PSM
                ? new FactValue(v, Unit.SGD_PER_SQM, sgd(v))
                : new FactValue(v, Unit.SGD, sgd(v));
    }

    private static FactValue years(int y) {
        return new FactValue(y, Unit.YEARS, Integer.toString(y));
    }

    private static FactValue storey(int n) {
        return new FactValue(n, Unit.COUNT, String.format(java.util.Locale.ROOT, "%02d", n));
    }

    /** "01 TO 03" becomes {1, 3}. */
    private static int[] storeys(String range) {
        String[] parts = range.split(" TO ");
        return new int[] {Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim())};
    }

    private static String storeyText(int[] range) {
        return String.format(java.util.Locale.ROOT, "%02d to %02d", range[0], range[1]);
    }

    private static String label(Metric metric) {
        return switch (metric) {
            case MEDIAN_PRICE -> "Median resale price";
            case MEDIAN_PSM -> "Median price per sqm";
            case COUNT -> "Number of sales";
        };
    }

    /** "2024" for a calendar year, otherwise "Dec 2023 to Nov 2024". */
    static String periodText(Window w) {
        if (w.from().equals(w.to())) {
            return month(w.from());
        }
        if (w.from().getMonthValue() == 1 && w.to().getMonthValue() == 12 && w.from().getYear() == w.to().getYear()) {
            return Integer.toString(w.from().getYear());
        }
        return month(w.from()) + " to " + month(w.to());
    }

    private static Scope scope(Filters f) {
        String town = f.towns().size() == 1 ? f.towns().get(0) : null;
        String flatType = f.flatTypes().size() == 1 ? f.flatTypes().get(0) : null;
        return new Scope(town, flatType);
    }
}
