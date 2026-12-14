package io.github.arianshi.hdb.ingest;

import io.github.arianshi.hdb.AppProperties;
import java.io.IOException;
import java.io.InputStream;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;

/**
 * Reads the snapshot and its manifest from {@code app.snapshot-location} and {@code app.manifest-location}. These
 * default to the files packaged on the classpath, and any location Spring can resolve ({@code file:...}) works too.
 */
@Component
public class ClasspathSnapshotSource implements SnapshotSource {

    private final ResourceLoader resources;
    private final AppProperties props;

    public ClasspathSnapshotSource(ResourceLoader resources, AppProperties props) {
        this.resources = resources;
        this.props = props;
    }

    /**
     * Read on every call, so a replaced file is seen on the next load.
     *
     * @throws IllegalStateException when either file is missing or unreadable: there is nothing to fall back to
     */
    @Override
    public Snapshot load() {
        byte[] bytes = read(props.snapshotLocation());
        String manifestLocation = props.manifestLocation();
        try {
            return new Snapshot(bytes, Manifest.fromJson(read(manifestLocation)));
        } catch (JacksonException e) {
            throw new IllegalStateException(
                    "the snapshot manifest " + manifestLocation + " is not readable: " + e.getOriginalMessage(), e);
        }
    }

    private byte[] read(String location) {
        try (InputStream in = resources.getResource(location).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException("cannot read the snapshot file " + location, e);
        }
    }
}
