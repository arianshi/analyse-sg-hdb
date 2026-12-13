package io.github.arianshi.hdb.ingest;

import java.util.List;

/**
 * The outcome of {@link ResaleCleaner#clean}.
 *
 * @param sales the valid, de-duplicated sales in the order of the input rows
 * @param report what the cleaning dropped and noted
 */
public record CleanResult(List<Sale> sales, DqReport report) {}
