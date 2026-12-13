package io.github.arianshi.hdb.ingest;

import java.util.Map;

/**
 * One data row of the CSV exactly as written: every value is the raw text, never trimmed or converted.
 *
 * @param line physical line number in the file, where the header is line 1
 * @param fields the raw value of each dataset column, keyed by column name
 */
public record RawRow(long line, Map<String, String> fields) {}
