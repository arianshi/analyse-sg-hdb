package io.github.arianshi.hdb.ingest;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * What cleaning did to a dataset. Always {@code rowsIn == rowsOut + dropped()}.
 *
 * @param rowsIn rows given to the cleaner
 * @param rowsOut rows kept
 * @param counts rows per code; codes that never occurred are absent (use {@link #count})
 * @param examples the first few findings, each like {@code line 7: INVALID_PRICE '0'}
 */
public record DqReport(int rowsIn, int rowsOut, Map<DqCode, Integer> counts, List<String> examples) {

    public DqReport {
        EnumMap<DqCode, Integer> copy = new EnumMap<>(DqCode.class);
        copy.putAll(counts);
        counts = Collections.unmodifiableMap(copy);
        examples = List.copyOf(examples);
    }

    /** How many rows were counted under {@code code}; 0 when none. */
    public int count(DqCode code) {
        return counts.getOrDefault(code, 0);
    }

    /** Rows removed from the data: invalid rows and duplicates. Notes about kept rows are not included. */
    public int dropped() {
        int total = 0;
        for (DqCode code : DqCode.values()) {
            if (code.dropsRow()) {
                total += count(code);
            }
        }
        return total;
    }
}
