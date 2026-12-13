package io.github.arianshi.hdb.ingest;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns raw CSV rows into valid, de-duplicated {@link Sale}s and a {@link DqReport} saying what was dropped or noted.
 *
 * <p>Labels (town, flat type, block, street name, storey range, flat model) are trimmed, have inner whitespace
 * collapsed and are upper-cased. A row is dropped when one of these checks fails, and is counted under the first
 * that fails, in this order:
 *
 * <ol>
 *   <li>month: {@code yyyy-MM}, from 2017-01 up to the given latest month ({@link DqCode#INVALID_MONTH});
 *   <li>storey range: {@code NN TO NN}, first number not above the second ({@link DqCode#INVALID_STOREY});
 *   <li>floor area: a plain number from 20 to 400 sqm ({@link DqCode#INVALID_AREA});
 *   <li>lease commence date: a year from 1960 up to the year of the latest month ({@link DqCode#INVALID_LEASE});
 *   <li>resale price: a number above 0 and up to 5,000,000 dollars, with any cents rounded to the nearest dollar
 *       ({@link DqCode#INVALID_PRICE}).
 * </ol>
 *
 * <p>Rows that pass are then compared on their normalised values, and every repeat of an earlier row is dropped
 * ({@link DqCode#DUPLICATE_ROW}). Two things are only noted, on rows that are kept: a label that needed whitespace
 * tidying ({@link DqCode#LABEL_VARIANT}, once per row, a pure case change does not count) and a remaining lease that
 * is blank or not {@code N years M months} / {@code N years} ({@link DqCode#MISSING_REMAINING_LEASE}, kept as
 * {@code null}). The singular {@code year} / {@code month} is accepted too: the real data has {@code 62 years 01
 * month}. Dropping a sale over a derived column would lose data whenever the source changes how it writes it.
 */
public final class ResaleCleaner {

    private static final YearMonth FIRST_MONTH = YearMonth.of(2017, 1);
    private static final int FIRST_LEASE_YEAR = 1960;
    private static final double MIN_AREA_SQM = 20;
    private static final double MAX_AREA_SQM = 400;
    private static final long MAX_PRICE = 5_000_000;
    private static final int MAX_EXAMPLES = 20;

    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern MONTH = Pattern.compile("(\\d{4})-(\\d{2})");
    private static final Pattern STOREY_RANGE = Pattern.compile("(\\d{2}) TO (\\d{2})");
    private static final Pattern AREA = Pattern.compile("\\d+(?:\\.\\d+)?");
    private static final Pattern YEAR = Pattern.compile("\\d{4}");
    private static final Pattern PRICE = Pattern.compile("\\d{1,9}(?:\\.\\d+)?");
    private static final Pattern REMAINING_LEASE =
            Pattern.compile("(\\d{1,3})\\s+years?(?:\\s+(\\d{1,2})\\s+months?)?", Pattern.CASE_INSENSITIVE);

    /**
     * @param rows the parsed rows, in file order
     * @param maxMonth the latest month a sale may have; its year is also the latest lease commence year
     */
    public static CleanResult clean(List<RawRow> rows, YearMonth maxMonth) {
        Run run = new Run(maxMonth);
        for (RawRow row : rows) {
            run.accept(row);
        }
        return run.result(rows.size());
    }

    /** The state of one {@link #clean} call. */
    private static final class Run {

        private final YearMonth maxMonth;
        private final List<Sale> sales = new ArrayList<>();
        /** Each kept sale and the line it came from, to spot repeats. */
        private final Map<Sale, Long> lineOfSale = new HashMap<>();
        /** One shared instance per distinct label: upper-casing makes a new string per row (flat_model is mixed-case). */
        private final Map<String, String> labels = new HashMap<>();
        private final Map<DqCode, Integer> counts = new EnumMap<>(DqCode.class);
        private final List<String> examples = new ArrayList<>();
        /** The raw text of the first label of the current row that needed tidying, else {@code null}. */
        private String firstVariant;

        Run(YearMonth maxMonth) {
            this.maxMonth = maxMonth;
        }

        void accept(RawRow row) {
            Map<String, String> fields = row.fields();
            firstVariant = null;
            String town = label(fields, "town");
            String flatType = label(fields, "flat_type");
            String block = label(fields, "block");
            String streetName = label(fields, "street_name");
            String storeyRange = label(fields, "storey_range");
            String flatModel = label(fields, "flat_model");

            YearMonth month = month(raw(fields, "month"));
            if (month == null) {
                note(row, DqCode.INVALID_MONTH, raw(fields, "month"));
                return;
            }
            Double storeyMid = storeyMid(storeyRange);
            if (storeyMid == null) {
                note(row, DqCode.INVALID_STOREY, raw(fields, "storey_range"));
                return;
            }
            Double area = area(raw(fields, "floor_area_sqm"));
            if (area == null) {
                note(row, DqCode.INVALID_AREA, raw(fields, "floor_area_sqm"));
                return;
            }
            Integer leaseYear = leaseYear(raw(fields, "lease_commence_date"));
            if (leaseYear == null) {
                note(row, DqCode.INVALID_LEASE, raw(fields, "lease_commence_date"));
                return;
            }
            Long price = price(raw(fields, "resale_price"));
            if (price == null) {
                note(row, DqCode.INVALID_PRICE, raw(fields, "resale_price"));
                return;
            }

            Integer remainingLease = remainingLeaseMonths(raw(fields, "remaining_lease"));
            Sale sale = new Sale(
                    month,
                    town,
                    flatType,
                    block,
                    streetName,
                    storeyRange,
                    storeyMid,
                    area,
                    flatModel,
                    leaseYear,
                    remainingLease,
                    price,
                    price / area,
                    month.getYear() - leaseYear);
            Long firstLine = lineOfSale.putIfAbsent(sale, row.line());
            if (firstLine != null) {
                note(row, DqCode.DUPLICATE_ROW, "same as line " + firstLine);
                return;
            }
            sales.add(sale);
            if (firstVariant != null) {
                note(row, DqCode.LABEL_VARIANT, firstVariant);
            }
            if (remainingLease == null) {
                note(row, DqCode.MISSING_REMAINING_LEASE, raw(fields, "remaining_lease"));
            }
        }

        CleanResult result(int rowsIn) {
            DqReport report = new DqReport(rowsIn, sales.size(), counts, examples);
            return new CleanResult(Collections.unmodifiableList(sales), report);
        }

        private void note(RawRow row, DqCode code, String value) {
            counts.merge(code, 1, Integer::sum);
            if (examples.size() < MAX_EXAMPLES) {
                examples.add("line " + row.line() + ": " + code + " '" + value + "'");
            }
        }

        private static String raw(Map<String, String> fields, String column) {
            String value = fields.get(column);
            return value == null ? "" : value;
        }

        /** Trims, collapses whitespace and upper-cases; remembers the raw text if whitespace had to change. */
        private String label(Map<String, String> fields, String column) {
            String raw = raw(fields, column);
            String tidy = WHITESPACE.matcher(raw).replaceAll(" ").strip();
            if (firstVariant == null && !tidy.equals(raw)) {
                firstVariant = raw;
            }
            String label = tidy.toUpperCase(Locale.ROOT);
            String shared = labels.putIfAbsent(label, label);
            return shared != null ? shared : label;
        }

        private YearMonth month(String raw) {
            Matcher matcher = MONTH.matcher(raw.strip());
            if (!matcher.matches()) {
                return null;
            }
            int monthOfYear = Integer.parseInt(matcher.group(2));
            if (monthOfYear < 1 || monthOfYear > 12) {
                return null;
            }
            YearMonth month = YearMonth.of(Integer.parseInt(matcher.group(1)), monthOfYear);
            return month.isBefore(FIRST_MONTH) || month.isAfter(maxMonth) ? null : month;
        }

        /** Midpoint of a normalised {@code NN TO NN} range, or {@code null} when it is not one. */
        private static Double storeyMid(String storeyRange) {
            Matcher matcher = STOREY_RANGE.matcher(storeyRange);
            if (!matcher.matches()) {
                return null;
            }
            int low = Integer.parseInt(matcher.group(1));
            int high = Integer.parseInt(matcher.group(2));
            return low <= high ? (low + high) / 2.0 : null;
        }

        private static Double area(String raw) {
            String text = raw.strip();
            if (!AREA.matcher(text).matches()) {
                return null;
            }
            double area = Double.parseDouble(text);
            return area >= MIN_AREA_SQM && area <= MAX_AREA_SQM ? area : null;
        }

        private Integer leaseYear(String raw) {
            String text = raw.strip();
            if (!YEAR.matcher(text).matches()) {
                return null;
            }
            int year = Integer.parseInt(text);
            return year >= FIRST_LEASE_YEAR && year <= maxMonth.getYear() ? year : null;
        }

        /** Whole dollars: a price with cents (the data has a few like 888888.88) is rounded to the nearest dollar. */
        private static Long price(String raw) {
            String text = raw.strip();
            if (!PRICE.matcher(text).matches()) {
                return null;
            }
            long price = Math.round(Double.parseDouble(text));
            return price > 0 && price <= MAX_PRICE ? price : null;
        }

        /** Months left, or {@code null} when the text is blank or not one of the two accepted spellings. */
        private static Integer remainingLeaseMonths(String raw) {
            Matcher matcher = REMAINING_LEASE.matcher(raw.strip());
            if (!matcher.matches()) {
                return null;
            }
            int years = Integer.parseInt(matcher.group(1));
            int months = matcher.group(2) == null ? 0 : Integer.parseInt(matcher.group(2));
            return months <= 11 ? years * 12 + months : null;
        }
    }
}
