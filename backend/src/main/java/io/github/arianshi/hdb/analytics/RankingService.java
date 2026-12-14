package io.github.arianshi.hdb.analytics;

import io.github.arianshi.hdb.AppProperties;
import io.github.arianshi.hdb.data.DataService;
import io.github.arianshi.hdb.data.DatasetState;
import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.data.GroupStat;
import io.github.arianshi.hdb.data.ResaleRepository;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * Ranks towns by median price or median price per sqm. A town is ranked only in a window where it has at least
 * {@code app.min-sample} sales, so a town with a handful of sales never tops or bottoms the list.
 */
@Service
@Profile("!refresh-snapshot")
public class RankingService {

    private static final int MAX_WINDOW_MONTHS = 60;
    private static final int MAX_COMPARE_YEARS = 20;

    private final ResaleRepository repository;
    private final DataService data;
    private final AppProperties props;

    public RankingService(ResaleRepository repository, DataService data, AppProperties props) {
        this.repository = repository;
        this.data = data;
        this.props = props;
    }

    /**
     * @param metric {@link Metric#MEDIAN_PRICE} or {@link Metric#MEDIAN_PSM}
     * @param windowMonths months in the window ending at the last complete month (or the filter's end, if earlier)
     * @param compareYears how many years earlier the comparison window is
     * @throws IllegalArgumentException for a count, or a window or comparison out of range
     */
    public Ranking ranking(Filters f, Metric metric, int windowMonths, int compareYears) {
        if (metric == Metric.COUNT) {
            throw new IllegalArgumentException("a ranking is by MEDIAN_PRICE or MEDIAN_PSM, not COUNT");
        }
        if (windowMonths < 1 || windowMonths > MAX_WINDOW_MONTHS) {
            throw new IllegalArgumentException("windowMonths must be between 1 and " + MAX_WINDOW_MONTHS);
        }
        if (compareYears < 1 || compareYears > MAX_COMPARE_YEARS) {
            throw new IllegalArgumentException("compareYears must be between 1 and " + MAX_COMPARE_YEARS);
        }
        DatasetState state = data.current();
        YearMonth end = f.to() == null || f.to().isAfter(state.lastCompleteMonth()) ? state.lastCompleteMonth() : f.to();
        Window current = new Window(end.minusMonths(windowMonths - 1L), end);
        Window previous = new Window(current.from().minusYears(compareYears), current.to().minusYears(compareYears));

        int minSample = props.minSample();
        Map<String, GroupStat> before = byTown(f, previous);
        Map<String, Integer> previousRank = new HashMap<>();
        List<GroupStat> earlier = eligible(before.values(), metric, minSample);
        for (int i = 0; i < earlier.size(); i++) {
            previousRank.put(earlier.get(i).group(), i + 1);
        }

        List<TownRank> towns = new ArrayList<>();
        List<GroupStat> now = eligible(byTown(f, current).values(), metric, minSample);
        for (int i = 0; i < now.size(); i++) {
            GroupStat t = now.get(i);
            double value = valueOf(t, metric);
            GroupStat was = before.get(t.group());
            Double changePct =
                    was != null && was.n() >= minSample && valueOf(was, metric) != null
                            ? Stats.pctChange(valueOf(was, metric), value)
                            : null;
            towns.add(new TownRank(t.group(), value, t.n(), i + 1, previousRank.get(t.group()), changePct));
        }
        return new Ranking(metric, current, previous, minSample, towns);
    }

    private Map<String, GroupStat> byTown(Filters f, Window w) {
        return repository.byTown(f.withMonths(w.from(), w.to())).stream()
                .collect(Collectors.toMap(GroupStat::group, Function.identity()));
    }

    /** The towns with enough sales and a measure, highest first; ties by name. */
    private List<GroupStat> eligible(Collection<GroupStat> groups, Metric metric, int minSample) {
        return groups.stream()
                .filter(g -> g.n() >= minSample && valueOf(g, metric) != null)
                .sorted(Comparator.comparing((GroupStat g) -> valueOf(g, metric)).reversed().thenComparing(GroupStat::group))
                .toList();
    }

    private static Double valueOf(GroupStat g, Metric metric) {
        return metric == Metric.MEDIAN_PSM ? g.medianPsm() : g.medianPrice();
    }
}
