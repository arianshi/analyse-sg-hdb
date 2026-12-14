package io.github.arianshi.hdb.data;

import io.github.arianshi.hdb.ingest.Sale;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.YearMonth;
import java.util.List;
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

    private static JdbcClient.StatementSpec bindAll(JdbcClient.StatementSpec spec, FilterSql.Clause where) {
        JdbcClient.StatementSpec bound = spec;
        for (var e : where.params().entrySet()) {
            bound = bound.param(e.getKey(), e.getValue());
        }
        return bound;
    }
}
