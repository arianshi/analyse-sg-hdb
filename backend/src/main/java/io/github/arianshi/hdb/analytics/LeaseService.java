package io.github.arianshi.hdb.analytics;

import io.github.arianshi.hdb.AppProperties;
import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.data.LeaseBin;
import io.github.arianshi.hdb.data.ResaleRepository;
import io.github.arianshi.hdb.data.StoreyStat;
import java.util.List;
import org.springframework.stereotype.Service;

/** How price per sqm depends on the remaining lease and on the storey. */
@Service
public class LeaseService {

    private static final int MIN_BIN_YEARS = 1;
    private static final int MAX_BIN_YEARS = 50;

    private final ResaleRepository repository;
    private final AppProperties props;

    public LeaseService(ResaleRepository repository, AppProperties props) {
        this.repository = repository;
        this.props = props;
    }

    /**
     * @param binYears the width of each band of remaining lease, in years
     * @throws IllegalArgumentException when {@code binYears} is not between 1 and 50
     */
    public LeaseEffect leaseEffect(Filters f, int binYears) {
        if (binYears < MIN_BIN_YEARS || binYears > MAX_BIN_YEARS) {
            throw new IllegalArgumentException("binYears must be between 1 and 50, not " + binYears);
        }
        List<LeaseBin> bins = repository.leaseBins(f, binYears);
        long n = bins.stream().mapToLong(LeaseBin::n).sum();
        Double correlation = n < props.minSample() ? null : repository.leaseCorrelation(f);
        return new LeaseEffect(bins, correlation);
    }

    /** Median price per sqm for each storey range, from the lowest storey up. */
    public List<StoreyStat> storeyPremium(Filters f) {
        return repository.storeyStats(f);
    }
}
