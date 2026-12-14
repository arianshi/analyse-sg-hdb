package io.github.arianshi.hdb.support;

import static java.nio.charset.StandardCharsets.UTF_8;

import io.github.arianshi.hdb.ingest.Manifest;
import io.github.arianshi.hdb.ingest.Sale;
import io.github.arianshi.hdb.ingest.Snapshot;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPOutputStream;

/**
 * Small, hand-checkable datasets for the tests. Every number a test expects is computed by hand from the definitions
 * here, not by the production code.
 */
public final class TestData {

    public static final String DATASET_ID = "d_8b84c4ee58e3cfc0ece0d773c8ca6abc";
    public static final String POLL_URL = "https://api-open.data.gov.sg/v1/public/api/datasets/" + DATASET_ID + "/poll-download";

    private static final YearMonth START = YearMonth.of(2022, 1);
    private static final String HEADER = "month,town,flat_type,block,street_name,storey_range,floor_area_sqm,"
            + "flat_model,lease_commence_date,remaining_lease,resale_price";

    private record Town(String name, String flatType, double area, int lease, long base, String block, String street) {}

    private record Storey(String range, double mid, long delta) {}

    private static final List<Town> TOWNS = List.of(
            new Town("ANG MO KIO", "4 ROOM", 100, 1990, 500_000, "406", "ANG MO KIO AVE 10"),
            new Town("BISHAN", "5 ROOM", 120, 2000, 700_000, "123", "BISHAN ST 12"));

    private static final List<Storey> STOREYS = List.of(
            new Storey("01 TO 03", 2, -10_000), new Storey("04 TO 06", 5, 0), new Storey("07 TO 09", 8, 10_000));

    private TestData() {}

    /**
     * Two towns, 36 months from January 2022 to December 2024, three sales per town and month: 216 sales. In month m
     * (0 to 35) a town's sales are priced at {@code base + 1,000 m + d}, with d of -10,000, 0 and +10,000 on the three
     * storey ranges.
     */
    public static List<Sale> grid() {
        List<Sale> sales = new ArrayList<>();
        for (Town town : TOWNS) {
            for (int m = 0; m < 36; m++) {
                YearMonth month = START.plusMonths(m);
                for (Storey storey : STOREYS) {
                    sales.add(sale(town, month, storey, town.base() + 1_000L * m + storey.delta()));
                }
            }
        }
        return sales;
    }

    /** Two Sembawang sales in December 2024, both at S$400,000 for 70 sqm. */
    public static List<Sale> tiny() {
        YearMonth dec2024 = YearMonth.of(2024, 12);
        return List.of(tinySale(dec2024, "101"), tinySale(dec2024, "102"));
    }

    /** The grid, with {@code extra} added to every price sold in {@code month}. */
    public static List<Sale> withSpike(YearMonth month, long extra) {
        return grid().stream()
                .map(s -> s.month().equals(month) ? reprice(s, s.resalePrice() + extra) : s)
                .toList();
    }

    /** The snapshot the tests load in place of the real one: {@code grid}, {@code grid+tiny} or {@code spike}. */
    public static Snapshot snapshot(String which, Instant retrievedAt) {
        List<Sale> sales =
                switch (which) {
                    case "grid" -> grid();
                    case "grid+tiny" -> concat(grid(), tiny());
                    case "spike" -> withSpike(YearMonth.of(2024, 6), 200_000);
                    default -> throw new IllegalArgumentException("unknown test dataset: " + which);
                };
        byte[] gz = csvGz(sales);
        Manifest manifest = new Manifest(
                DATASET_ID,
                "Resale flat prices based on registration date from Jan-2017 onwards",
                POLL_URL,
                retrievedAt,
                Manifest.sha256Hex(gz),
                gz.length,
                sales.size(),
                "Singapore Open Data Licence v1.0");
        return new Snapshot(gz, manifest);
    }

    /** The sales as a gzip-compressed CSV, in the layout the real download uses. */
    public static byte[] csvGz(List<Sale> sales) {
        StringBuilder text = new StringBuilder(HEADER).append('\n');
        for (Sale s : sales) {
            text.append(String.join(
                            ",",
                            s.month().toString(),
                            s.town(),
                            s.flatType(),
                            s.block(),
                            s.streetName(),
                            s.storeyRange(),
                            String.valueOf(s.floorAreaSqm()),
                            s.flatModel(),
                            String.valueOf(s.leaseCommenceYear()),
                            leaseText(s.remainingLeaseMonths()),
                            String.valueOf(s.resalePrice())))
                    .append('\n');
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
            gz.write(text.toString().getBytes(UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    private static String leaseText(Integer months) {
        return "%d years %02d months".formatted(months / 12, months % 12);
    }

    private static Sale sale(Town town, YearMonth month, Storey storey, long price) {
        int remaining = (town.lease() + 99) * 12 - (month.getYear() * 12 + month.getMonthValue() - 1);
        return new Sale(
                month,
                town.name(),
                town.flatType(),
                town.block(),
                town.street(),
                storey.range(),
                storey.mid(),
                town.area(),
                "MODEL A",
                town.lease(),
                remaining,
                price,
                price / town.area(),
                month.getYear() - town.lease());
    }

    private static Sale tinySale(YearMonth month, String block) {
        int lease = 1995;
        int remaining = (lease + 99) * 12 - (month.getYear() * 12 + month.getMonthValue() - 1);
        return new Sale(
                month,
                "SEMBAWANG",
                "3 ROOM",
                block,
                "SEMBAWANG DR",
                "01 TO 03",
                2,
                70,
                "IMPROVED",
                lease,
                remaining,
                400_000,
                400_000.0 / 70,
                month.getYear() - lease);
    }

    private static Sale reprice(Sale s, long price) {
        return new Sale(
                s.month(),
                s.town(),
                s.flatType(),
                s.block(),
                s.streetName(),
                s.storeyRange(),
                s.storeyMid(),
                s.floorAreaSqm(),
                s.flatModel(),
                s.leaseCommenceYear(),
                s.remainingLeaseMonths(),
                price,
                price / s.floorAreaSqm(),
                s.flatAge());
    }

    private static List<Sale> concat(List<Sale> a, List<Sale> b) {
        List<Sale> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }
}
