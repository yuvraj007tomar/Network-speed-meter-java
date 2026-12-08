package com.netspeedmeter.database;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseManagerTest {

    @TempDir
    Path tempDir;

    @Test
    void createsParentFolderAndReopensJdbcConnectionAfterClose() throws Exception {
        Path databaseFile = tempDir.resolve("nested/folder/network-history.db");
        try (DatabaseManager manager = new DatabaseManager(databaseFile)) {
            Connection first = manager.getConnection();
            assertTrue(java.nio.file.Files.isDirectory(databaseFile.getParent()));
            assertFalse(first.isClosed());

            manager.close();
            assertTrue(first.isClosed());
            Connection second = manager.getConnection();
            assertNotSame(first, second);
            assertFalse(second.isClosed());
        }
    }
}
