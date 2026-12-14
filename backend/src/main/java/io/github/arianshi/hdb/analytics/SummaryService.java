package io.github.arianshi.hdb.analytics;

import io.github.arianshi.hdb.AppProperties;
import io.github.arianshi.hdb.data.DataService;
import io.github.arianshi.hdb.data.DatasetState;
import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.data.GroupStat;
import io.github.arianshi.hdb.data.ResaleRepository;
import java.time.YearMonth;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/** The headline numbers for a selection, with the year-on-year change. */
@Service
@Profile("!refresh-snapshot")
public class SummaryService {

    private final ResaleRepository repository;
    private final DataService data;
    private final AppProperties props;

    public SummaryService(ResaleRepository repository, DataService data, AppProperties props) {
        this.repository = repository;
        this.data = data;
        this.props = props;
    }

    public Summary summary(Filters f) {
        DatasetState state = data.current();
        GroupStat all = repository.overall(f);
        if (all.n() == 0) {
            return new Summary(0, null, null, null, null, false);
        }
        YearMonth dataLatest = state.meta().latestMonth();
        YearMonth latest = latestMonthOf(f, dataLatest);
        boolean partial = state.latestMonthPartial() && latest.equals(dataLatest);
        return new Summary(all.n(), all.medianPrice(), all.medianPsm(), yoy(f, state), latest, partial);
    }

    /** The last month the selection covers: the filter's end, or the latest month of the data if it has none. */
    static YearMonth latestMonthOf(Filters f, YearMonth dataLatest) {
        return f.to() == null || f.to().isAfter(dataLatest) ? dataLatest : f.to();
    }

    /**
     * The median price of the twelve months ending at the selection's end (or the last complete month) against the
     * twelve before. Null when either window has fewer sales than {@code app.min-sample}.
     */
    private Double yoy(Filters f, DatasetState state) {
        YearMonth end = f.to() == null || f.to().isAfter(state.lastCompleteMonth()) ? state.lastCompleteMonth() : f.to();
        GroupStat now = repository.overall(f.withMonths(end.minusMonths(11), end));
        GroupStat before = repository.overall(f.withMonths(end.minusMonths(23), end.minusMonths(12)));
        int minSample = props.minSample();
        if (now.n() < minSample || before.n() < minSample || now.medianPrice() == null || before.medianPrice() == null) {
            return null;
        }
        return Stats.pctChange(before.medianPrice(), now.medianPrice());
    }
}
