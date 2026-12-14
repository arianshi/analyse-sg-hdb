package io.github.arianshi.hdb.data;

import io.github.arianshi.hdb.ingest.DatasetLoader;
import io.github.arianshi.hdb.ingest.LoadedDataset;
import java.time.Clock;
import org.springframework.context.annotation.Profile;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Service;

/**
 * Loads the dataset into the database when the application starts, and again when it is asked to refresh. Readers see
 * the state of the last completed load.
 */
@Service
@Profile("!refresh-snapshot")
public class DataService implements SmartInitializingSingleton {

    private final DatasetLoader loader;
    private final ResaleRepository repository;
    private final Clock clock;
    private volatile DatasetState state;

    public DataService(DatasetLoader loader, ResaleRepository repository, Clock clock) {
        this.loader = loader;
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    public void afterSingletonsInstantiated() {
        apply(loader.load());
    }

    /** The dataset being served. */
    public DatasetState current() {
        return state;
    }

    /** Fetches the dataset again, ignoring any cache entry, and serves it from now on. */
    public synchronized DatasetState reload() {
        return apply(loader.loadFresh());
    }

    private synchronized DatasetState apply(LoadedDataset data) {
        repository.replaceAll(data.sales());
        DatasetState next = DatasetState.of(data.prov(), data.dq(), repository.meta(), clock.instant());
        state = next;
        return next;
    }
}
