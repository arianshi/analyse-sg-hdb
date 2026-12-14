package io.github.arianshi.hdb.data;

import io.github.arianshi.hdb.ingest.Sale;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The only place SQL about sales is written. The table is rebuilt beside the live one and swapped in one transaction,
 * so a reload never leaves a half-loaded table behind.
 */
@Repository
public class ResaleRepository {

    private static final int BATCH = 5_000;

    private static final String CREATE = """
            CREATE TABLE %s (
              sale_month VARCHAR NOT NULL,
              sale_year INTEGER NOT NULL,
              town VARCHAR NOT NULL,
              flat_type VARCHAR NOT NULL,
              block VARCHAR NOT NULL,
              street_name VARCHAR NOT NULL,
              storey_range VARCHAR NOT NULL,
              storey_mid DOUBLE NOT NULL,
              floor_area_sqm DOUBLE NOT NULL,
              flat_model VARCHAR NOT NULL,
              lease_commence_year INTEGER NOT NULL,
              remaining_lease_months INTEGER,
              resale_price BIGINT NOT NULL,
              price_per_sqm DOUBLE NOT NULL,
              flat_age INTEGER NOT NULL
            )
            """;

    private static final String INSERT = """
            INSERT INTO %s VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private final DataSource dataSource;
    private final JdbcClient jdbc;

    public ResaleRepository(DataSource dataSource) {
        this.dataSource = dataSource;
        this.jdbc = JdbcClient.create(dataSource);
    }

    /** Replaces every stored sale with {@code sales}, all or nothing. */
    public void replaceAll(List<Sale> sales) {
        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try {
                try (Statement st = c.createStatement()) {
                    st.execute("DROP TABLE IF EXISTS resale_next");
                    st.execute(CREATE.formatted("resale_next"));
                }
                try (PreparedStatement ps = c.prepareStatement(INSERT.formatted("resale_next"))) {
                    int pending = 0;
                    for (Sale s : sales) {
                        bind(ps, s);
                        ps.addBatch();
                        if (++pending == BATCH) {
                            ps.executeBatch();
                            pending = 0;
                        }
                    }
                    ps.executeBatch();
                }
                try (Statement st = c.createStatement()) {
                    st.execute("DROP TABLE IF EXISTS resale");
                    st.execute("ALTER TABLE resale_next RENAME TO resale");
                }
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("cannot store " + sales.size() + " sales", e);
        }
    }

    private static void bind(PreparedStatement ps, Sale s) throws SQLException {
        ps.setString(1, s.month().toString());
        ps.setInt(2, s.month().getYear());
        ps.setString(3, s.town());
        ps.setString(4, s.flatType());
        ps.setString(5, s.block());
        ps.setString(6, s.streetName());
        ps.setString(7, s.storeyRange());
        ps.setDouble(8, s.storeyMid());
        ps.setDouble(9, s.floorAreaSqm());
        ps.setString(10, s.flatModel());
        ps.setInt(11, s.leaseCommenceYear());
        if (s.remainingLeaseMonths() == null) {
            ps.setNull(12, java.sql.Types.INTEGER);
        } else {
            ps.setInt(12, s.remainingLeaseMonths());
        }
        ps.setLong(13, s.resalePrice());
        ps.setDouble(14, s.pricePerSqm());
        ps.setInt(15, s.flatAge());
    }

    /** How many sales match the filters. */
    public long count(Filters f) {
        FilterSql.Clause where = FilterSql.where(f);
        return bindAll(jdbc.sql("SELECT count(*) FROM resale WHERE " + where.sql()), where).query(Long.class).single();
    }

    /** What the stored data holds, for the filter options and the coverage notes. */
    public MetaInfo meta() {
        return new MetaInfo(
                jdbc.sql("SELECT DISTINCT town FROM resale ORDER BY town").query(String.class).list(),
                jdbc.sql("SELECT DISTINCT flat_type FROM resale ORDER BY flat_type").query(String.class).list(),
                jdbc.sql("SELECT DISTINCT flat_model FROM resale ORDER BY flat_model").query(String.class).list(),
                jdbc.sql("SELECT storey_range FROM resale GROUP BY storey_range ORDER BY min(storey_mid)")
                        .query(String.class)
                        .list(),
                YearMonth.parse(jdbc.sql("SELECT min(sale_month) FROM resale").query(String.class).single()),
                YearMonth.parse(jdbc.sql("SELECT max(sale_month) FROM resale").query(String.class).single()),
                jdbc.sql("SELECT min(resale_price) FROM resale").query(Long.class).single(),
                jdbc.sql("SELECT max(resale_price) FROM resale").query(Long.class).single(),
                jdbc.sql("SELECT count(*) FROM resale").query(Long.class).single());
    }

    /** The whole selection as one group. */
    public GroupStat overall(Filters f) {
        return groups(f, null).stream().findFirst().orElse(new GroupStat("ALL", 0, null, null));
    }

    /** The selection split by town, for the town ranking. */
    public List<GroupStat> byTown(Filters f) {
        return groups(f, "town");
    }

    /** The selection split by month, and by town or flat type when {@code groupBy} asks for it. */
    public List<MonthlyStat> monthly(Filters f, GroupBy groupBy) {
        String column = switch (groupBy) {
            case NONE -> null;
            case TOWN -> "town";
            case FLAT_TYPE -> "flat_type";
        };
        String group = column == null ? "'ALL'" : column;
        FilterSql.Clause where = FilterSql.where(f);
        String sql = """
                SELECT %s AS grp, sale_month, count(*) AS n,
                       median(resale_price) AS med_price, median(price_per_sqm) AS med_psm
                FROM resale WHERE %s
                GROUP BY 1, 2 ORDER BY 2, 1
                """.formatted(group, where.sql());
        return bindAll(jdbc.sql(sql), where).query((rs, i) -> new MonthlyStat(
                        rs.getString("grp"),
                        YearMonth.parse(rs.getString("sale_month")),
                        rs.getLong("n"),
                        nullableDouble(rs, "med_price"),
                        nullableDouble(rs, "med_psm")))
                .list();
    }

    /** Groups by {@code column}, or one group ({@code ALL}) when it is null. */
    private List<GroupStat> groups(Filters f, String column) {
        FilterSql.Clause where = FilterSql.where(f);
        String group = column == null ? "'ALL'" : column;
        String sql = """
                SELECT %s AS grp, count(*) AS n,
                       median(resale_price) AS med_price, median(price_per_sqm) AS med_psm
                FROM resale WHERE %s
                GROUP BY 1 ORDER BY 1
                """.formatted(group, where.sql());
        List<GroupStat> out = bindAll(jdbc.sql(sql), where).query((rs, i) -> new GroupStat(
                        rs.getString("grp"),
                        rs.getLong("n"),
                        nullableDouble(rs, "med_price"),
                        nullableDouble(rs, "med_psm")))
                .list();
        if (column == null && out.isEmpty()) {
            return List.of(new GroupStat("ALL", 0, null, null));
        }
        return out;
    }

    private static Double nullableDouble(ResultSet rs, String column) throws SQLException {
        double v = rs.getDouble(column);
        return rs.wasNull() ? null : v;
    }

    private static final String SALE_COLUMNS = """
            sale_month, town, flat_type, block, street_name, storey_range, floor_area_sqm, flat_model,
            lease_commence_year, remaining_lease_months, resale_price, price_per_sqm
            """;

    /**
     * Price bands of equal width from the lowest to the highest price in the selection. The last band is closed at the top.
     * Empty when no sale matches.
     */
    public List<Bin> histogram(Filters f, int bins) {
        FilterSql.Clause where = FilterSql.where(f);
        Long min = bindAll(jdbc.sql("SELECT min(resale_price) FROM resale WHERE " + where.sql()), where)
                .query(Long.class)
                .optional()
                .orElse(null);
        if (min == null) {
            return List.of();
        }
        long max = bindAll(jdbc.sql("SELECT max(resale_price) FROM resale WHERE " + where.sql()), where)
                .query(Long.class)
                .single();
        long span = max - min;
        if (span == 0) {
            return List.of(new Bin(min, max, count(f)));
        }
        String sql = """
                SELECT least(CAST(floor((resale_price - :min) * CAST(:bins AS DOUBLE) / CAST(:span AS DOUBLE)) AS INTEGER),
                             :last) AS band, count(*) AS n
                FROM resale WHERE %s GROUP BY 1
                """.formatted(where.sql());
        Map<Integer, Long> counts = new HashMap<>();
        bindAll(jdbc.sql(sql), where)
                .param("min", min)
                .param("bins", bins)
                .param("span", span)
                .param("last", bins - 1)
                .query((rs, i) -> Map.entry(rs.getInt("band"), rs.getLong("n")))
                .list()
                .forEach(e -> counts.put(e.getKey(), e.getValue()));
        List<Bin> out = new ArrayList<>(bins);
        for (int i = 0; i < bins; i++) {
            long lo = min + Math.round(i * (double) span / bins);
            long hi = min + Math.round((i + 1) * (double) span / bins);
            out.add(new Bin(lo, hi, counts.getOrDefault(i, 0L)));
        }
        return out;
    }

    /** Median price per sqm for each band of years of lease left, for sales that have a remaining lease. */
    public List<LeaseBin> leaseBins(Filters f, int binYears) {
        FilterSql.Clause where = FilterSql.where(f);
        String sql = """
                SELECT CAST(floor(floor(remaining_lease_months / 12.0) / :binYears) * :binYears AS INTEGER) AS lo,
                       median(price_per_sqm) AS med_psm, count(*) AS n
                FROM resale WHERE %s AND remaining_lease_months IS NOT NULL
                GROUP BY 1 ORDER BY 1
                """.formatted(where.sql());
        return bindAll(jdbc.sql(sql), where)
                .param("binYears", binYears)
                .query((rs, i) -> {
                    int lo = rs.getInt("lo");
                    return new LeaseBin(lo, lo + binYears, nullableDouble(rs, "med_psm"), rs.getLong("n"));
                })
                .list();
    }

    /** The correlation of remaining lease (months) with price per sqm; null when it is undefined. */
    public Double leaseCorrelation(Filters f) {
        FilterSql.Clause where = FilterSql.where(f);
        return bindAll(
                        jdbc.sql("SELECT corr(remaining_lease_months, price_per_sqm) AS corr FROM resale WHERE " + where.sql()
                                + " AND remaining_lease_months IS NOT NULL"),
                        where)
                .query((rs, i) -> nullableDouble(rs, "corr"))
                .single();
    }

    /** Median price per sqm for each storey range, from the lowest storey up. */
    public List<StoreyStat> storeyStats(Filters f) {
        FilterSql.Clause where = FilterSql.where(f);
        String sql = """
                SELECT storey_range AS sr, min(storey_mid) AS mid, median(price_per_sqm) AS med_psm, count(*) AS n
                FROM resale WHERE %s
                GROUP BY 1 ORDER BY mid
                """.formatted(where.sql());
        return bindAll(jdbc.sql(sql), where)
                .query((rs, i) -> new StoreyStat(
                        rs.getString("sr"), rs.getDouble("mid"), nullableDouble(rs, "med_psm"), rs.getLong("n")))
                .list();
    }

    /** One page of sales in the given order. Ties keep the order the rows were loaded in, so paging is stable. */
    public List<SaleRow> page(Filters f, SaleSort sort, boolean desc, int offset, int limit) {
        FilterSql.Clause where = FilterSql.where(f);
        String sql = "SELECT " + SALE_COLUMNS + " FROM resale WHERE " + where.sql()
                + " ORDER BY " + column(sort) + (desc ? " DESC" : " ASC") + ", rowid LIMIT :limit OFFSET :offset";
        return bindAll(jdbc.sql(sql), where)
                .param("limit", limit)
                .param("offset", offset)
                .query(ResaleRepository::saleRow)
                .list();
    }

    /** Every matching sale, newest first, handed to {@code consumer} one at a time without holding them all. */
    public void forEachSale(Filters f, Consumer<SaleRow> consumer) {
        FilterSql.Clause where = FilterSql.where(f);
        String sql = "SELECT " + SALE_COLUMNS + " FROM resale WHERE " + where.sql() + " ORDER BY sale_month DESC, rowid";
        try (Stream<SaleRow> rows = bindAll(jdbc.sql(sql), where).query(ResaleRepository::saleRow).stream()) {
            rows.forEach(consumer);
        }
    }

    /** The sale with the highest price in the selection, or empty when nothing matches. */
    public Optional<SaleRow> topSale(Filters f) {
        FilterSql.Clause where = FilterSql.where(f);
        String sql = "SELECT " + SALE_COLUMNS + " FROM resale WHERE " + where.sql()
                + " ORDER BY resale_price DESC, rowid LIMIT 1";
        return bindAll(jdbc.sql(sql), where).query(ResaleRepository::saleRow).optional();
    }

    private static String column(SaleSort sort) {
        return switch (sort) {
            case MONTH -> "sale_month";
            case PRICE -> "resale_price";
            case PSM -> "price_per_sqm";
            case AREA -> "floor_area_sqm";
            case TOWN -> "town";
            case LEASE -> "lease_commence_year";
        };
    }

    private static SaleRow saleRow(ResultSet rs, int rowNum) throws SQLException {
        int remaining = rs.getInt("remaining_lease_months");
        return new SaleRow(
                YearMonth.parse(rs.getString("sale_month")),
                rs.getString("town"),
                rs.getString("flat_type"),
                rs.getString("block"),
                rs.getString("street_name"),
                rs.getString("storey_range"),
                rs.getDouble("floor_area_sqm"),
                rs.getString("flat_model"),
                rs.getInt("lease_commence_year"),
                rs.wasNull() ? null : remaining,
                rs.getLong("resale_price"),
                rs.getDouble("price_per_sqm"));
    }

    private static JdbcClient.StatementSpec bindAll(JdbcClient.StatementSpec spec, FilterSql.Clause where) {
        JdbcClient.StatementSpec bound = spec;
        for (var e : where.params().entrySet()) {
            bound = bound.param(e.getKey(), e.getValue());
        }
        return bound;
    }
}
