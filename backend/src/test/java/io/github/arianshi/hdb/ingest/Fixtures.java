package io.github.arianshi.hdb.ingest;

import static java.nio.charset.StandardCharsets.UTF_8;

import io.github.arianshi.hdb.AppProperties;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Shared test data and helpers for the ingest tests. */
final class Fixtures {

    static final String DATASET_ID = "d_8b84c4ee58e3cfc0ece0d773c8ca6abc";
    static final String BASE_URL = "https://api-open.data.gov.sg/v1/public/api";
    static final String POLL_URL = BASE_URL + "/datasets/" + DATASET_ID + "/poll-download";

    /** The real header, then rows shaped like the real file (the first is the real first row). */
    static final String HEADER = "month,town,flat_type,block,street_name,storey_range,floor_area_sqm,flat_model,"
            + "lease_commence_date,remaining_lease,resale_price";

    static final String ANG_MO_KIO_2017 =
            "2017-01,ANG MO KIO,2 ROOM,406,ANG MO KIO AVE 10,10 TO 12,44,Improved,1979,61 years 04 months,232000";
    static final String BISHAN_2024_11 =
            "2024-11,BISHAN,4 ROOM,123,BISHAN ST 12,07 TO 09,92,Model A,1986,60 years 02 months,650000";
    static final String BEDOK_2024_12 =
            "2024-12,BEDOK,3 ROOM,45,BEDOK NTH RD,01 TO 03,67,New Generation,1980,55 years 09 months,420000";
    static final String BEDOK_2025_01 =
            "2025-01,BEDOK,3 ROOM,46,BEDOK NTH RD,04 TO 06,67,New Generation,1980,55 years 08 months,430000";
    static final String BEDOK_2025_02 =
            "2025-02,BEDOK,3 ROOM,47,BEDOK NTH RD,04 TO 06,67,New Generation,1980,55 years 07 months,440000";

    private Fixtures() {}

    /** A CSV with the real header and the given rows. */
    static byte[] csv(String... rows) {
        StringBuilder text = new StringBuilder(HEADER).append('\n');
        for (String row : rows) {
            text.append(row).append('\n');
        }
        return text.toString().getBytes(UTF_8);
    }

    static byte[] gzip(byte[] bytes) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
            gz.write(bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    static byte[] gunzip(byte[] bytes) {
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Independent of the production code on purpose: the tests must not trust what they check. */
    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static Manifest manifest(byte[] gz, int rows, Instant retrievedAt) {
        return new Manifest(
                DATASET_ID,
                "Resale flat prices based on registration date from Jan-2017 onwards",
                POLL_URL,
                retrievedAt,
                sha256(gz),
                gz.length,
                rows,
                "Singapore Open Data Licence v1.0");
    }

    /** The defaults of {@code application.yml}, with live data on or off. */
    static AppProperties props(boolean liveData) {
        return props(liveData, Path.of("unused-snapshot-out"));
    }

    static AppProperties props(boolean liveData, Path snapshotOutDir) {
        return props(
                liveData,
                snapshotOutDir,
                "classpath:snapshots/hdb_resale_2017-onwards.csv.gz",
                "classpath:snapshots/manifest.json",
                URI.create(BASE_URL),
                Duration.ofSeconds(20));
    }

    /** Live data on, with the snapshot files read from and written under the given names. */
    static AppProperties props(Path snapshotOutDir, String snapshotLocation, String manifestLocation) {
        return props(
                true,
                snapshotOutDir,
                snapshotLocation,
                manifestLocation,
                URI.create(BASE_URL),
                Duration.ofSeconds(20));
    }

    static AppProperties props(String snapshotLocation, String manifestLocation) {
        return props(
                false,
                Path.of("unused-snapshot-out"),
                snapshotLocation,
                manifestLocation,
                URI.create(BASE_URL),
                Duration.ofSeconds(20));
    }

    static AppProperties props(URI baseUrl, Duration httpTimeout) {
        return props(
                true,
                Path.of("unused-snapshot-out"),
                "classpath:snapshots/hdb_resale_2017-onwards.csv.gz",
                "classpath:snapshots/manifest.json",
                baseUrl,
                httpTimeout);
    }

    private static AppProperties props(
            boolean liveData,
            Path snapshotOutDir,
            String snapshotLocation,
            String manifestLocation,
            URI baseUrl,
            Duration httpTimeout) {
        return new AppProperties(
                liveData,
                Path.of("unused-runtime-dir"),
                snapshotLocation,
                manifestLocation,
                snapshotOutDir,
                Duration.ofHours(24),
                baseUrl,
                DATASET_ID,
                "analyse-sg-hdb/1.0",
                httpTimeout,
                3,
                Duration.ofSeconds(1),
                3,
                "",
                List.of("http://localhost:3000"),
                new AppProperties.Ask(100, Duration.ofSeconds(15), "", ""));
    }

    /** A clock the test can move. */
    static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        void set(Instant instant) {
            now = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
