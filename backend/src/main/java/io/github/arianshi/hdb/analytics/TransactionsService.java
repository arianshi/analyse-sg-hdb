package io.github.arianshi.hdb.analytics;

import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.data.ResaleRepository;
import io.github.arianshi.hdb.data.SaleRow;
import io.github.arianshi.hdb.data.SaleSort;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.springframework.stereotype.Service;

/** The sales as a sorted, paged table, and as a CSV file. */
@Service
public class TransactionsService {

    private static final int MIN_SIZE = 1;
    private static final int MAX_SIZE = 200;
    private static final Map<String, SaleSort> SORTS = Map.of(
            "month", SaleSort.MONTH,
            "price", SaleSort.PRICE,
            "psm", SaleSort.PSM,
            "area", SaleSort.AREA,
            "town", SaleSort.TOWN,
            "lease", SaleSort.LEASE);
    private static final String[] CSV_HEADER = {
        "month",
        "town",
        "flat_type",
        "block",
        "street_name",
        "storey_range",
        "floor_area_sqm",
        "flat_model",
        "lease_commence_year",
        "remaining_lease_months",
        "resale_price",
        "price_per_sqm"
    };

    private final ResaleRepository repository;

    public TransactionsService(ResaleRepository repository) {
        this.repository = repository;
    }

    /**
     * One page of sales.
     *
     * @param sort one of month, price, psm, area, town, lease; null means month
     * @param order asc or desc; null means desc
     * @throws IllegalArgumentException for an unknown sort or order, a page below 1, or a size outside 1 to 200
     */
    public PageResult page(Filters f, String sort, String order, int page, int size) {
        SaleSort column = SORTS.get(sort == null ? "month" : sort);
        if (column == null) {
            throw new IllegalArgumentException("sort must be one of " + SORTS.keySet() + ", not " + sort);
        }
        boolean desc = parseDesc(order);
        if (page < 1) {
            throw new IllegalArgumentException("page must be 1 or more, not " + page);
        }
        if (size < MIN_SIZE || size > MAX_SIZE) {
            throw new IllegalArgumentException("size must be between " + MIN_SIZE + " and " + MAX_SIZE + ", not " + size);
        }
        long offset = (long) (page - 1) * size;
        if (offset > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("page " + page + " is too far on");
        }
        return new PageResult(
                repository.page(f, column, desc, (int) offset, size), repository.count(f), page, size);
    }

    /** Writes every matching sale as CSV, one row at a time, newest first. The stream is left open for the caller. */
    public void writeCsv(Filters f, OutputStream out) {
        try {
            BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
            CSVPrinter printer = new CSVPrinter(writer, CSVFormat.RFC4180.builder().setHeader(CSV_HEADER).get());
            repository.forEachSale(f, sale -> print(printer, sale));
            printer.flush();
        } catch (IOException e) {
            throw new UncheckedIOException("cannot write the CSV", e);
        }
    }

    private static void print(CSVPrinter printer, SaleRow s) {
        try {
            printer.printRecord(
                    s.month().toString(),
                    s.town(),
                    s.flatType(),
                    s.block(),
                    s.streetName(),
                    s.storeyRange(),
                    s.floorAreaSqm(),
                    s.flatModel(),
                    s.leaseCommenceYear(),
                    s.remainingLeaseMonths(),
                    s.resalePrice(),
                    String.format(Locale.ROOT, "%.2f", s.pricePerSqm()));
        } catch (IOException e) {
            throw new UncheckedIOException("cannot write the CSV", e);
        }
    }

    private static boolean parseDesc(String order) {
        if (order == null || order.equals("desc")) {
            return true;
        }
        if (order.equals("asc")) {
            return false;
        }
        throw new IllegalArgumentException("order must be asc or desc, not " + order);
    }
}
