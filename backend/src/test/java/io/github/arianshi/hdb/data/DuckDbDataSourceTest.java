package io.github.arianshi.hdb.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DuckDbDataSourceTest {

    @TempDir
    Path temp;

    @Test
    void connectionsShareOneDatabase() throws Exception {
        try (DuckDbDataSource source = new DuckDbDataSource(temp.resolve("hdb.duckdb"), temp.resolve("tmp"))) {
            try (Connection a = source.getConnection(); Statement st = a.createStatement()) {
                st.execute("CREATE TABLE probe (x INTEGER)");
                st.execute("INSERT INTO probe VALUES (7)");
            }
            try (Connection b = source.getConnection();
                    Statement st = b.createStatement();
                    ResultSet rs = st.executeQuery("SELECT x FROM probe")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(7);
            }
        }
    }
}
