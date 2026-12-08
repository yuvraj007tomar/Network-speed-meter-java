package com.netspeedmeter.database;

import com.netspeedmeter.model.SpeedHistoryEntry;
import com.netspeedmeter.model.SpeedSample;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Saves, reads, and clears measured network speeds in SQLite. */
public final class SpeedSampleRepository implements AutoCloseable {

    private static final int MAX_HISTORY_RESULTS = 100;

    private final DatabaseManager databaseManager;
    private boolean schemaReady;

    public SpeedSampleRepository(DatabaseManager databaseManager) {
        this.databaseManager = databaseManager;
    }

    public synchronized void save(SpeedSample sample) throws SQLException {
        ensureSchema();
        String sql = "INSERT INTO speed_samples "
                + "(sampled_at_ms, download_mbps, upload_mbps, adapter_name) VALUES (?, ?, ?, ?)";
        try (PreparedStatement statement = databaseManager.getConnection().prepareStatement(sql)) {
            statement.setLong(1, sample.timestamp().toEpochMilli());
            statement.setDouble(2, sample.downloadMbps());
            statement.setDouble(3, sample.uploadMbps());
            statement.setString(4, sample.activeAdapter().name());
            statement.executeUpdate();
        }
    }

    public synchronized List<SpeedHistoryEntry> findRecent(int limit) throws SQLException {
        ensureSchema();
        int safeLimit = Math.max(1, Math.min(limit, MAX_HISTORY_RESULTS));
        List<SpeedHistoryEntry> history = new ArrayList<>();
        String sql = "SELECT sampled_at_ms, download_mbps, upload_mbps, adapter_name "
                + "FROM speed_samples ORDER BY sampled_at_ms DESC, id DESC LIMIT ?";
        try (PreparedStatement statement = databaseManager.getConnection().prepareStatement(sql)) {
            statement.setInt(1, safeLimit);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    history.add(new SpeedHistoryEntry(
                            Instant.ofEpochMilli(rows.getLong("sampled_at_ms")),
                            rows.getDouble("download_mbps"),
                            rows.getDouble("upload_mbps"),
                            rows.getString("adapter_name")
                    ));
                }
            }
        }
        return List.copyOf(history);
    }

    public synchronized void clear() throws SQLException {
        ensureSchema();
        try (Statement statement = databaseManager.getConnection().createStatement()) {
            statement.executeUpdate("DELETE FROM speed_samples");
        }
    }

    private void ensureSchema() throws SQLException {
        if (schemaReady) {
            return;
        }
        try (Statement statement = databaseManager.getConnection().createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS speed_samples ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "sampled_at_ms INTEGER NOT NULL, "
                    + "download_mbps REAL NOT NULL CHECK(download_mbps >= 0), "
                    + "upload_mbps REAL NOT NULL CHECK(upload_mbps >= 0), "
                    + "adapter_name TEXT NOT NULL)");
            statement.executeUpdate("CREATE INDEX IF NOT EXISTS idx_speed_samples_time "
                    + "ON speed_samples(sampled_at_ms)");
        }
        schemaReady = true;
    }

    @Override
    public synchronized void close() throws SQLException {
        databaseManager.close();
        schemaReady = false;
    }
}
