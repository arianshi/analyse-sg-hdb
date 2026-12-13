package io.github.arianshi.hdb.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ResaleCleanerTest {

    /** Latest month the cleaner accepts in these tests. */
    private static final YearMonth MAX = YearMonth.of(2026, 12);

    /**
     * The real first row of the dataset (2017-01, ANG MO KIO), with the given {@code column, value} pairs replaced.
     */
    private static RawRow row(long line, String... overrides) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("month", "2017-01");
        fields.put("town", "ANG MO KIO");
        fields.put("flat_type", "2 ROOM");
        fields.put("block", "406");
        fields.put("street_name", "ANG MO KIO AVE 10");
        fields.put("storey_range", "10 TO 12");
        fields.put("floor_area_sqm", "44");
        fields.put("flat_model", "Improved");
        fields.put("lease_commence_date", "1979");
        fields.put("remaining_lease", "61 years 04 months");
        fields.put("resale_price", "232000");
        for (int i = 0; i < overrides.length; i += 2) {
            if (!fields.containsKey(overrides[i])) {
                throw new IllegalArgumentException("unknown column " + overrides[i]);
            }
            fields.put(overrides[i], overrides[i + 1]);
        }
        return new RawRow(line, fields);
    }

    private static CleanResult clean(RawRow... rows) {
        return ResaleCleaner.clean(List.of(rows), MAX);
    }

    @Test
    void derivesFieldsFromRealSampleRow() {
        CleanResult result = clean(row(2));

        assertThat(result.sales()).hasSize(1);
        Sale sale = result.sales().get(0);
        assertThat(sale.month()).isEqualTo(YearMonth.of(2017, 1));
        assertThat(sale.town()).isEqualTo("ANG MO KIO");
        assertThat(sale.flatType()).isEqualTo("2 ROOM");
        assertThat(sale.block()).isEqualTo("406");
        assertThat(sale.streetName()).isEqualTo("ANG MO KIO AVE 10");
        assertThat(sale.storeyRange()).isEqualTo("10 TO 12");
        assertThat(sale.storeyMid()).isEqualTo(11.0);
        assertThat(sale.floorAreaSqm()).isEqualTo(44.0);
        assertThat(sale.flatModel()).isEqualTo("IMPROVED");
        assertThat(sale.leaseCommenceYear()).isEqualTo(1979);
        assertThat(sale.remainingLeaseMonths()).isEqualTo(736);
        assertThat(sale.resalePrice()).isEqualTo(232_000L);
        assertThat(sale.pricePerSqm()).isCloseTo(5272.73, within(0.01));
        assertThat(sale.flatAge()).isEqualTo(38);
        // upper-casing "Improved" is a case change, not a whitespace variant
        assertThat(result.report().count(DqCode.LABEL_VARIANT)).isZero();
    }

    @Test
    void parsesYearsOnlyLease() {
        Sale sale = clean(row(2, "remaining_lease", "61 years")).sales().get(0);

        assertThat(sale.remainingLeaseMonths()).isEqualTo(732);
    }

    @ParameterizedTest(name = "remaining lease \"{0}\" is {1} months")
    @CsvSource({
        "'62 years 01 month', 745",
        "'1 year 5 months', 17",
        "'0 years 11 months', 11",
        "'99 years', 1188",
        "'61  YEARS  04  MONTHS', 736",
    })
    void parsesOtherRemainingLeaseSpellings(String raw, int months) {
        Sale sale = clean(row(2, "remaining_lease", raw)).sales().get(0);

        assertThat(sale.remainingLeaseMonths()).isEqualTo(months);
    }

    @Test
    void keepsBlankRemainingLease() {
        CleanResult result = clean(row(2, "remaining_lease", ""));

        assertThat(result.sales()).hasSize(1);
        assertThat(result.sales().get(0).remainingLeaseMonths()).isNull();
        assertThat(result.report().rowsOut()).isEqualTo(1);
        assertThat(result.report().count(DqCode.MISSING_REMAINING_LEASE)).isEqualTo(1);
        // a kept-row note, not a drop
        assertThat(result.report().dropped()).isZero();
    }

    @ParameterizedTest(name = "unreadable remaining lease \"{0}\" is kept as missing")
    @CsvSource({"abc", "'61 years 12 months'", "'sixty one years'"})
    void treatsUnparseableRemainingLeaseAsMissing(String raw) {
        CleanResult result = clean(row(2, "remaining_lease", raw));

        assertThat(result.sales()).hasSize(1);
        assertThat(result.sales().get(0).remainingLeaseMonths()).isNull();
        assertThat(result.report().count(DqCode.MISSING_REMAINING_LEASE)).isEqualTo(1);
        assertThat(result.report().dropped()).isZero();
    }

    @Test
    void dropsInvalidValues() {
        CleanResult result = clean(
                row(2, "resale_price", "0"),
                row(3, "floor_area_sqm", "abc"),
                row(4, "month", "2O22-01"),
                row(5, "storey_range", "HIGH"),
                row(6, "lease_commence_date", "19xx"));

        DqReport report = result.report();
        assertThat(result.sales()).isEmpty();
        assertThat(report.rowsOut()).isZero();
        assertThat(report.count(DqCode.INVALID_PRICE)).isEqualTo(1);
        assertThat(report.count(DqCode.INVALID_AREA)).isEqualTo(1);
        assertThat(report.count(DqCode.INVALID_MONTH)).isEqualTo(1);
        assertThat(report.count(DqCode.INVALID_STOREY)).isEqualTo(1);
        assertThat(report.count(DqCode.INVALID_LEASE)).isEqualTo(1);
        assertThat(report.dropped()).isEqualTo(5);
    }

    @ParameterizedTest(name = "{0} = \"{1}\" kept: {2}")
    @CsvSource({
        "resale_price, 5000000, true",
        "resale_price, 5000001, false",
        "resale_price, 1, true",
        "resale_price, 0, false",
        "resale_price, -5, false",
        "resale_price, 232000.5, true",
        "resale_price, 400000.0, true",
        "resale_price, 0.4, false",
        "resale_price, 5000000.5, false",
        "resale_price, 12e4, false",
        "resale_price, '', false",
        "floor_area_sqm, 20, true",
        "floor_area_sqm, 19.99, false",
        "floor_area_sqm, 400, true",
        "floor_area_sqm, 400.01, false",
        "floor_area_sqm, 67.5, true",
        "floor_area_sqm, 44d, false",
        "floor_area_sqm, NaN, false",
        "floor_area_sqm, '', false",
        "month, 2016-12, false",
        "month, 2017-01, true",
        "month, 2026-12, true",
        "month, 2027-01, false",
        "month, 2017-13, false",
        "month, 2017-1, false",
        "month, '', false",
        "lease_commence_date, 1959, false",
        "lease_commence_date, 1960, true",
        "lease_commence_date, 2026, true",
        "lease_commence_date, 2027, false",
        "lease_commence_date, '', false",
        "storey_range, 10 TO 10, true",
        "storey_range, 12 TO 10, false",
        "storey_range, 10 TO, false",
        "storey_range, '', false",
    })
    void validationBoundaries(String column, String value, boolean kept) {
        CleanResult result = clean(row(2, column, value));

        assertThat(result.sales()).hasSize(kept ? 1 : 0);
        assertThat(result.report().dropped()).isEqualTo(kept ? 0 : 1);
    }

    @Test
    void keepsTheDecimalPartOfTheArea() {
        Sale sale = clean(row(2, "floor_area_sqm", "67.5")).sales().get(0);

        assertThat(sale.floorAreaSqm()).isEqualTo(67.5);
    }

    // the real dataset has 70 prices with cents, such as 888888.88
    @ParameterizedTest(name = "price {0} is {1} dollars")
    @CsvSource({
        "888888.88, 888889",
        "615779.75, 615780",
        "1010000.88, 1010001",
        "400000.0, 400000",
        "232000.49, 232000",
        "232000.5, 232001",
    })
    void roundsThePriceToTheNearestDollar(String raw, long dollars) {
        CleanResult result = clean(row(2, "resale_price", raw));

        assertThat(result.sales()).hasSize(1);
        assertThat(result.sales().get(0).resalePrice()).isEqualTo(dollars);
        assertThat(result.report().dropped()).isZero();
    }

    @Test
    void countsADroppedRowUnderTheFirstFailingCheckOnly() {
        // every row is broken in all the fields from some point on; the check order is
        // month, storey, area, lease, price
        CleanResult result = clean(
                row(2, "month", "x", "storey_range", "x", "floor_area_sqm", "x", "lease_commence_date", "x", "resale_price", "x"),
                row(3, "storey_range", "x", "floor_area_sqm", "x", "lease_commence_date", "x", "resale_price", "x"),
                row(4, "floor_area_sqm", "x", "lease_commence_date", "x", "resale_price", "x"),
                row(5, "lease_commence_date", "x", "resale_price", "x"));

        DqReport report = result.report();
        assertThat(report.count(DqCode.INVALID_MONTH)).isEqualTo(1);
        assertThat(report.count(DqCode.INVALID_STOREY)).isEqualTo(1);
        assertThat(report.count(DqCode.INVALID_AREA)).isEqualTo(1);
        assertThat(report.count(DqCode.INVALID_LEASE)).isEqualTo(1);
        assertThat(report.count(DqCode.INVALID_PRICE)).isZero();
        assertThat(report.dropped()).isEqualTo(4);
    }

    @Test
    void ignoresSpacesAroundNumbersAndDates() {
        CleanResult result = clean(row(
                2, "month", " 2017-01 ", "floor_area_sqm", " 44 ", "lease_commence_date", " 1979 ", "resale_price", " 232000 "));

        assertThat(result.sales()).hasSize(1);
        assertThat(result.sales().get(0).resalePrice()).isEqualTo(232_000L);
        assertThat(result.report().dropped()).isZero();
        assertThat(result.report().count(DqCode.LABEL_VARIANT)).isZero();
    }

    @Test
    void rowMissingARequiredFieldIsInvalidNotACrash() {
        Map<String, String> fields = new LinkedHashMap<>(row(2).fields());
        fields.remove("resale_price");

        CleanResult result = clean(new RawRow(2, fields));

        assertThat(result.sales()).isEmpty();
        assertThat(result.report().count(DqCode.INVALID_PRICE)).isEqualTo(1);
    }

    @Test
    void dropsExactDuplicates() {
        CleanResult result = clean(row(2), row(3));

        assertThat(result.sales()).hasSize(1);
        assertThat(result.report().rowsOut()).isEqualTo(1);
        assertThat(result.report().count(DqCode.DUPLICATE_ROW)).isEqualTo(1);
        assertThat(result.report().dropped()).isEqualTo(1);
    }

    @Test
    void duplicatesAreDetectedOnNormalisedValues() {
        // same sale once clean and once with sloppy labels and a decimal area/price
        CleanResult result = clean(
                row(2),
                row(3, "town", " ang  mo kio ", "flat_model", "improved", "floor_area_sqm", "44.0", "resale_price", "232000.0"));

        assertThat(result.sales()).hasSize(1);
        assertThat(result.report().count(DqCode.DUPLICATE_ROW)).isEqualTo(1);
        // the sloppy row was dropped, so it is not counted as a kept row with a label variant
        assertThat(result.report().count(DqCode.LABEL_VARIANT)).isZero();
    }

    @ParameterizedTest(name = "rows differing only in {0} are both kept")
    @CsvSource({
        "month, 2017-02",
        "town, BISHAN",
        "flat_type, 3 ROOM",
        "block, 407",
        "street_name, BISHAN ST 11",
        "storey_range, 04 TO 06",
        "floor_area_sqm, 45",
        "flat_model, NEW GENERATION",
        "lease_commence_date, 1980",
        "remaining_lease, 61 years 03 months",
        "resale_price, 232001",
    })
    void rowsDifferingInOneFieldAreNotDuplicates(String column, String otherValue) {
        CleanResult result = clean(row(2), row(3, column, otherValue));

        assertThat(result.sales()).hasSize(2);
        assertThat(result.report().count(DqCode.DUPLICATE_ROW)).isZero();
    }

    @Test
    void keepsSalesInInputOrder() {
        CleanResult result = clean(
                row(2, "block", "3"), row(3, "block", "1"), row(4, "block", "2"), row(5, "block", "3"));

        assertThat(result.sales()).extracting(Sale::block).containsExactly("3", "1", "2");
    }

    @Test
    void equalLabelsShareOneInstance() {
        // upper-casing "Improved" creates a new string each time; 247k sales must not each keep their own copy
        CleanResult result = clean(row(2), row(3, "block", "407"));

        assertThat(result.sales()).hasSize(2);
        assertThat(result.sales().get(1).flatModel()).isSameAs(result.sales().get(0).flatModel());
    }

    @Test
    void normalisesWhitespaceLabels() {
        CleanResult result = clean(row(2, "town", " ang  mo kio "));

        assertThat(result.sales()).hasSize(1);
        assertThat(result.sales().get(0).town()).isEqualTo("ANG MO KIO");
        assertThat(result.report().count(DqCode.LABEL_VARIANT)).isEqualTo(1);
        assertThat(result.report().dropped()).isZero();
    }

    @Test
    void normalisesEveryLabelColumnAndCountsTheRowOnce() {
        CleanResult result = clean(row(
                2,
                "town", " ang  mo kio ",
                "flat_type", "3  room",
                "block", " 406a",
                "street_name", "ang mo kio\tave 10",
                "storey_range", " 04  to 06 ",
                "flat_model", "new   generation "));

        Sale sale = result.sales().get(0);
        assertThat(sale.town()).isEqualTo("ANG MO KIO");
        assertThat(sale.flatType()).isEqualTo("3 ROOM");
        assertThat(sale.block()).isEqualTo("406A");
        assertThat(sale.streetName()).isEqualTo("ANG MO KIO AVE 10");
        assertThat(sale.storeyRange()).isEqualTo("04 TO 06");
        assertThat(sale.storeyMid()).isEqualTo(5.0);
        assertThat(sale.flatModel()).isEqualTo("NEW GENERATION");
        // six labels changed in one row: still one variant
        assertThat(result.report().count(DqCode.LABEL_VARIANT)).isEqualTo(1);
    }

    @Test
    void accountsForEveryRow() {
        CleanResult result = clean(
                row(2),
                row(3, "block", "407", "remaining_lease", ""),
                row(4, "block", "408", "town", " ang  mo kio "),
                row(5, "resale_price", "0"),
                row(6, "month", "2O22-01"),
                row(7, "storey_range", "HIGH"),
                row(8));

        DqReport report = result.report();
        assertThat(result.sales()).hasSize(3);
        assertThat(report.rowsIn()).isEqualTo(7);
        assertThat(report.rowsOut()).isEqualTo(3);
        assertThat(report.dropped()).isEqualTo(4);
        assertThat(report.rowsIn()).isEqualTo(report.rowsOut() + report.dropped());
        assertThat(report.count(DqCode.MISSING_REMAINING_LEASE)).isEqualTo(1);
        assertThat(report.count(DqCode.LABEL_VARIANT)).isEqualTo(1);
    }

    @Test
    void emptyInputGivesAnEmptyReport() {
        CleanResult result = ResaleCleaner.clean(List.of(), MAX);

        assertThat(result.sales()).isEmpty();
        assertThat(result.report().rowsIn()).isZero();
        assertThat(result.report().rowsOut()).isZero();
        assertThat(result.report().dropped()).isZero();
        assertThat(result.report().examples()).isEmpty();
    }

    @Test
    void examplesNameTheLineTheCodeAndTheRawValue() {
        CleanResult result = clean(row(7, "resale_price", "0"));

        assertThat(result.report().examples()).containsExactly("line 7: INVALID_PRICE '0'");
    }

    @Test
    void examplesCoverKeptRowNotesAndDuplicatesToo() {
        CleanResult result = clean(
                row(2),
                row(3),
                row(4, "block", "407", "town", " ang  mo kio "),
                row(5, "block", "408", "remaining_lease", ""));

        assertThat(result.report().examples()).satisfiesExactly(
                duplicate -> assertThat(duplicate).startsWith("line 3: DUPLICATE_ROW"),
                variant -> assertThat(variant).startsWith("line 4: LABEL_VARIANT"),
                missing -> assertThat(missing).startsWith("line 5: MISSING_REMAINING_LEASE"));
    }

    @Test
    void keepsAtMostTwentyExamplesButCountsEveryRow() {
        List<RawRow> rows = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            rows.add(row(2 + i, "resale_price", "0"));
        }

        DqReport report = ResaleCleaner.clean(rows, MAX).report();

        assertThat(report.count(DqCode.INVALID_PRICE)).isEqualTo(25);
        assertThat(report.examples()).hasSize(20);
        assertThat(report.examples().get(0)).isEqualTo("line 2: INVALID_PRICE '0'");
        assertThat(report.examples().get(19)).isEqualTo("line 21: INVALID_PRICE '0'");
    }
}
