package io.github.arianshi.hdb.analytics;

import io.github.arianshi.hdb.data.DataService;
import io.github.arianshi.hdb.data.DatasetState;
import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.data.GroupBy;
import io.github.arianshi.hdb.data.MonthlyStat;
import io.github.arianshi.hdb.data.ResaleRepository;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/** Monthly values over time, optionally one line per town or flat type. */
@Service
@Profile("!refresh-snapshot")
public class TrendService {

    private static final int MIN_TOP = 1;
    private static final int MAX_TOP = 30;

    private final ResaleRepository repository;
    private final DataService data;

    public TrendService(ResaleRepository repository, DataService data) {
        this.repository = repository;
        this.data = data;
    }

    /**
     * The trend of one measure. Grouped trends keep the {@code top} groups with the most sales, over the whole selection;
     * the rest are left out.
     *
     * @throws IllegalArgumentException when {@code top} is not between 1 and 30
     */
    public List<Series> trend(Filters f, Metric metric, GroupBy groupBy, int top) {
        if (top < MIN_TOP || top > MAX_TOP) {
            throw new IllegalArgumentException("top must be between " + MIN_TOP + " and " + MAX_TOP + ", not " + top);
        }
        DatasetState state = data.current();
        Map<String, List<MonthlyStat>> byGroup = new LinkedHashMap<>();
        for (MonthlyStat row : repository.monthly(f, groupBy)) {
            byGroup.computeIfAbsent(row.group(), g -> new ArrayList<>()).add(row);
        }
        return byGroup.entrySet().stream()
                .sorted(Comparator.comparingLong((Map.Entry<String, List<MonthlyStat>> e) -> -sales(e.getValue()))
                        .thenComparing(Map.Entry::getKey))
                .limit(top)
                .map(e -> new Series(
                        groupBy == GroupBy.NONE ? "All" : e.getKey(),
                        e.getValue().stream().map(row -> point(row, metric, state)).toList()))
                .toList();
    }

    private static long sales(List<MonthlyStat> rows) {
        return rows.stream().mapToLong(MonthlyStat::n).sum();
    }

    private static Point point(MonthlyStat row, Metric metric, DatasetState state) {
        Double value =
                switch (metric) {
                    case MEDIAN_PRICE -> row.medianPrice();
                    case MEDIAN_PSM -> row.medianPsm();
                    case COUNT -> (double) row.n();
                };
        boolean partial = state.latestMonthPartial() && row.month().equals(state.meta().latestMonth());
        return new Point(row.month(), value, row.n(), partial);
    }
}
