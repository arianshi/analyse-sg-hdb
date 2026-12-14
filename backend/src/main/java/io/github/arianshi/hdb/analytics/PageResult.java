package io.github.arianshi.hdb.analytics;

import io.github.arianshi.hdb.data.SaleRow;
import java.util.List;

/**
 * One page of the transactions table.
 *
 * @param rows the sales on this page
 * @param total number of sales across all pages
 * @param page the page number, from 1
 * @param size the number of rows a page holds
 */
public record PageResult(List<SaleRow> rows, long total, int page, int size) {

    public PageResult {
        rows = List.copyOf(rows);
    }
}
