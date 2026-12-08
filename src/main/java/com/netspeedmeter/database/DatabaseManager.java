package com.netspeedmeter.database;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Objects;

/** Opens and manages the application's local SQLite database using JDBC. */
public final class DatabaseManager implements AutoCloseable {

    private final Path databaseFile;
    private Connection connection;

    public DatabaseManager() {
        this(defaultDatabaseFile());
    }

    public DatabaseManager(Path databaseFile) {
        this.databaseFile = Objects.requireNonNull(databaseFile, "databaseFile").toAbsolutePath();
    }

    public synchronized Connection getConnection() throws SQLException {
        if (connection == null || connection.isClosed()) {
            try {
                Files.createDirectories(databaseFile.getParent());
            } catch (IOException | SecurityException ex) {
                throw new SQLException("Could not create the network history folder", ex);
            }
            connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile);
        }
        return connection;
    }

    @Override
    public synchronized void close() throws SQLException {
        if (connection != null && !connection.isClosed()) {
            connection.close();
        }
        connection = null;
    }

    private static Path defaultDatabaseFile() {
        String localAppData = System.getenv("LOCALAPPDATA");
        Path appData = localAppData == null || localAppData.isBlank()
                ? Path.of(System.getProperty("user.home"), ".netspeedmeter")
                : Path.of(localAppData, "NetSpeedMeter");
        return appData.resolve("network-history.db");
    }
}
