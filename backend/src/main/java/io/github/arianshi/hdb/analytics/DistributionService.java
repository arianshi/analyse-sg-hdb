package io.github.arianshi.hdb.analytics;

import io.github.arianshi.hdb.data.Bin;
import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.data.ResaleRepository;
import java.util.List;
import org.springframework.stereotype.Service;

/** How the sales spread over price. */
@Service
public class DistributionService {

    private static final int MAX_BINS = 100;

    private final ResaleRepository repository;

    public DistributionService(ResaleRepository repository) {
        this.repository = repository;
    }

    /**
     * @throws IllegalArgumentException when {@code bins} is not between 1 and 100
     */
    public Histogram histogram(Filters f, int bins) {
        if (bins < 1 || bins > MAX_BINS) {
            throw new IllegalArgumentException("bins must be between 1 and " + MAX_BINS + ", not " + bins);
        }
        List<Bin> counted = repository.histogram(f, bins);
        long total = counted.stream().mapToLong(Bin::count).sum();
        return new Histogram(counted, total);
    }
}
