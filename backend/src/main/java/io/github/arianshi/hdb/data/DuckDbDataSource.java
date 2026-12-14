package io.github.arianshi.hdb.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import org.duckdb.DuckDBConnection;
import org.springframework.jdbc.datasource.AbstractDataSource;

/**
 * The embedded DuckDB database that holds the sales. One root connection owns the database file; every connection
 * handed out is a {@code duplicate()} of it, so they all see the same data. Closing the source closes the root.
 */
public final class DuckDbDataSource extends AbstractDataSource implements AutoCloseable {

    private final DuckDBConnection root;

    /**
     * @param dbFile the database file, created when missing
     * @param tempDir where DuckDB spills large intermediate results
     */
    public DuckDbDataSource(Path dbFile, Path tempDir) {
        try {
            Path file = dbFile.toAbsolutePath();
            Files.createDirectories(file.getParent());
            Files.createDirectories(tempDir);
            this.root = (DuckDBConnection) DriverManager.getConnection("jdbc:duckdb:" + file);
            try (Statement st = root.createStatement()) {
                st.execute("SET temp_directory = '" + tempDir.toAbsolutePath() + "'");
            }
        } catch (IOException | SQLException e) {
            throw new IllegalStateException("cannot open the database at " + dbFile, e);
        }
    }

    @Override
    public Connection getConnection() throws SQLException {
        return root.duplicate();
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return getConnection();
    }

    @Override
    public void close() throws SQLException {
        root.close();
    }
}
