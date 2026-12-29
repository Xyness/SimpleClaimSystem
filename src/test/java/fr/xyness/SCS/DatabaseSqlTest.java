package fr.xyness.SCS;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The plugin's own SQL (index of M14, servers table of M16), run on a temporary SQLite file. */
class DatabaseSqlTest {

    @TempDir
    Path folder;

    private Connection connection;
    private final List<String> warnings = new ArrayList<>();
    private Logger logger;

    @BeforeEach
    void open() throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite:" + folder.resolve("storage.db"));
        logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override public void publish(LogRecord record) { warnings.add(record.getMessage()); }
            @Override public void flush() {}
            @Override public void close() {}
        });
    }

    @AfterEach
    void close() throws SQLException {
        connection.close();
    }

    private int ownerNameIndexes() throws SQLException {
        int count = 0;
        try (ResultSet rs = connection.getMetaData().getIndexInfo(null, null, "scs_claims_1", false, true)) {
            while (rs.next()) {
                if ("idx_scs_claims_owner_name".equalsIgnoreCase(rs.getString("INDEX_NAME"))) count++;
            }
        }
        return count;
    }

    @Test
    void theClaimsIndexIsAddedOnceAndAllowsSameNames() throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            stmt.executeUpdate("CREATE TABLE scs_claims_1 (id INTEGER PRIMARY KEY AUTOINCREMENT, owner_uuid TEXT, claim_name TEXT)");
            // A database that already has two claims of one name for one owner: the index must not refuse it
            stmt.executeUpdate("INSERT INTO scs_claims_1 (owner_uuid, claim_name) VALUES ('u', 'home'), ('u', 'home')");
        }
        SimpleClaimSystem.ensureClaimsIndex(connection, false, logger);
        SimpleClaimSystem.ensureClaimsIndex(connection, false, logger);
        // Each column of the index is one row of getIndexInfo
        assertEquals(2, ownerNameIndexes());
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void anIndexThatCannotBeAddedIsOnlyAWarning() {
        SimpleClaimSystem.ensureClaimsIndex(connection, false, logger);
        assertEquals(1, warnings.size());
    }

    @Test
    void anotherServerSeenInTheLast90Seconds() throws SQLException {
        long now = 10_000_000L;
        assertFalse(SimpleClaimSystem.otherServerSeen(connection, "a", now));
        SimpleClaimSystem.writeLease(connection, "a", now);
        // This server alone: nothing to say
        assertFalse(SimpleClaimSystem.otherServerSeen(connection, "a", now + 1_000));
        // Server b starts 30 seconds later and sees a
        assertTrue(SimpleClaimSystem.otherServerSeen(connection, "b", now + 30_000));
        // a stopped long ago: b starts quietly
        assertFalse(SimpleClaimSystem.otherServerSeen(connection, "b", now + 90_000));
    }

    @Test
    void theLeaseIsOneRowPerServerKeptUpToDate() throws SQLException {
        SimpleClaimSystem.otherServerSeen(connection, "a", 0);
        SimpleClaimSystem.writeLease(connection, "a", 1_000);
        SimpleClaimSystem.writeLease(connection, "a", 31_000);
        try (Statement stmt = connection.createStatement(); ResultSet rs = stmt.executeQuery("SELECT COUNT(*), MAX(last_seen) FROM scs_servers")) {
            assertTrue(rs.next());
            assertEquals(1, rs.getInt(1));
            assertEquals(31_000L, rs.getLong(2));
        }
    }
}
