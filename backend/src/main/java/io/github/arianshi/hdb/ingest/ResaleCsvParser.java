package io.github.arianshi.hdb.ingest;

import static java.nio.charset.StandardCharsets.UTF_8;

import io.github.arianshi.hdb.ingest.DataSourceException.Code;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

/**
 * Reads the HDB resale CSV into {@link RawRow}s without interpreting any value: nothing is trimmed or converted, so
 * {@link ResaleCleaner} sees exactly what the file holds.
 */
public final class ResaleCsvParser {

    /** The 11 dataset columns, in source order. All must be in the header; their order in the file does not matter. */
    static final List<String> COLUMNS = List.of(
            "month",
            "town",
            "flat_type",
            "block",
            "street_name",
            "storey_range",
            "floor_area_sqm",
            "flat_model",
            "lease_commence_date",
            "remaining_lease",
            "resale_price");

    /**
     * Parses a plain or gzip-compressed CSV (told apart by the gzip magic bytes). Columns are found by name; extra
     * columns are ignored and a row with fewer cells than the header gets blank values for the rest.
     *
     * @throws DataSourceException with code {@link Code#SCHEMA} when the payload is empty, is not readable CSV or
     *     gzip, or lacks one of the dataset columns
     */
    public static List<RawRow> parse(byte[] payload) {
        try (Reader reader = new BufferedReader(new InputStreamReader(open(payload), UTF_8));
                CSVParser csv = CSVFormat.DEFAULT.parse(reader)) {
            Iterator<CSVRecord> records = csv.iterator();
            if (!records.hasNext()) {
                throw new DataSourceException(Code.SCHEMA, "the payload has no header row");
            }
            int[] columnAt = locateColumns(records.next());
            Map<String, String> sharedValues = new HashMap<>();
            List<RawRow> rows = new ArrayList<>();
            while (records.hasNext()) {
                CSVRecord record = records.next();
                rows.add(new RawRow(csv.getCurrentLineNumber(), fieldsOf(record, columnAt, sharedValues)));
            }
            return rows;
        } catch (IOException | UncheckedIOException e) {
            throw new DataSourceException(Code.SCHEMA, "the payload is not readable CSV: " + e.getMessage(), e);
        }
    }

    private static InputStream open(byte[] payload) throws IOException {
        InputStream plain = new ByteArrayInputStream(payload);
        boolean gzip = payload.length >= 2 && payload[0] == (byte) 0x1f && payload[1] == (byte) 0x8b;
        return gzip ? new GZIPInputStream(plain) : plain;
    }

    /** Position in the file of each of {@link #COLUMNS}, in the same order. */
    private static int[] locateColumns(CSVRecord header) {
        Map<String, Integer> positions = new HashMap<>();
        for (int i = 0; i < header.size(); i++) {
            positions.putIfAbsent(header.get(i), i);
        }
        List<String> missing = COLUMNS.stream().filter(c -> !positions.containsKey(c)).toList();
        if (!missing.isEmpty()) {
            throw new DataSourceException(Code.SCHEMA, "the header lacks column(s): " + String.join(", ", missing));
        }
        return COLUMNS.stream().mapToInt(positions::get).toArray();
    }

    /**
     * The row's values by column name, as a compact immutable map whose values come from {@code sharedValues}, so
     * equal values across rows are one string. The real file has 247k rows of 11 cells: as separate strings in a
     * hash map per row they took about 280 MB of heap (an OutOfMemoryError at 256 MB), shared and compact about 60 MB.
     */
    private static Map<String, String> fieldsOf(CSVRecord record, int[] columnAt, Map<String, String> sharedValues) {
        @SuppressWarnings("unchecked")
        Map.Entry<String, String>[] entries = new Map.Entry[COLUMNS.size()];
        for (int i = 0; i < entries.length; i++) {
            String value = columnAt[i] < record.size() ? record.get(columnAt[i]) : "";
            entries[i] = Map.entry(COLUMNS.get(i), sharedValues.computeIfAbsent(value, v -> v));
        }
        return Map.ofEntries(entries);
    }
}
