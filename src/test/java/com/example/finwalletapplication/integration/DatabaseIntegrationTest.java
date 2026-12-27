package com.example.finwalletapplication.integration;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DatabaseIntegrationTest extends AbstractIntegrationTest {

    @Test
    void contextLoads() {
        assertNotNull(mockMvc);
        assertNotNull(jdbcTemplate);
    }

    @Test
    void shouldConnectToTestDatabase() {
        assertEquals("finwallet_test", jdbcTemplate.queryForObject("SELECT current_database()", String.class));
    }

    @Test
    void shouldUsePostgreSQL19() {
        Integer version = jdbcTemplate.queryForObject("SHOW server_version_num", Integer.class);

        assertNotNull(version);
        assertEquals(19, version / 10000);
    }

    @Test
    void shouldApplyFlywayMigrations() {
        List<String> appliedVersions = jdbcTemplate.query("""
                SELECT version, success
                FROM flyway_schema_history
                WHERE version IS NOT NULL
                ORDER BY installed_rank
                """, (row, rowNum) -> {
            String version = row.getString("version");
            assertTrue(row.getBoolean("success"), () -> "Migration V" + version + " failed");
            return version;
        });

        List<String> requiredVersions = List.of("1", "2", "3", "4", "5", "6", "7");
        assertTrue(appliedVersions.containsAll(requiredVersions),
                () -> "Expected migrations " + requiredVersions + ", applied " + appliedVersions);
    }

    @Test
    void shouldContainRequiredTables() {
        List<String> tables = jdbcTemplate.queryForList("""
                SELECT table_name
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_type = 'BASE TABLE'
                """, String.class);

        List<String> requiredTables = List.of(
                "users",
                "wallets",
                "refresh_tokens",
                "refresh_token_families",
                "flyway_schema_history"
        );
        assertTrue(tables.containsAll(requiredTables),
                () -> "Expected tables " + requiredTables + ", found " + tables);
    }

    @Test
    void shouldCleanCommittedDataWithoutRemovingMigrationHistory() throws SQLException {
        String historyQuery = "SELECT * FROM public.flyway_schema_history ORDER BY installed_rank";
        List<Map<String, Object>> migrationHistory = jdbcTemplate.queryForList(historyQuery);
        assertTrue(!migrationHistory.isEmpty(), "Expected Flyway migration history");

        UUID userId = UUID.randomUUID();
        UUID familyId = UUID.randomUUID();
        TransactionTemplate transaction = new TransactionTemplate(new JdbcTransactionManager(dataSource));
        transaction.executeWithoutResult(status -> {
            jdbcTemplate.update("INSERT INTO public.users (id, email, phone_number) VALUES (?, ?, ?)",
                    userId, "isolation@example.com", "0912345678");
            jdbcTemplate.update("INSERT INTO public.wallets (user_id) VALUES (?)", userId);
            jdbcTemplate.update("INSERT INTO public.refresh_token_families (id, user_id) VALUES (?, ?)",
                    familyId, userId);
            jdbcTemplate.update("""
                    INSERT INTO public.refresh_tokens (user_id, family_id, token_hash, expires_at)
                    VALUES (?, ?, ?, CURRENT_TIMESTAMP + INTERVAL '1 day')
                    """, userId, familyId, "a".repeat(64));
        });

        assertBusinessTableCounts(1);

        cleanDatabase();

        assertBusinessTableCounts(0);
        assertEquals(migrationHistory, jdbcTemplate.queryForList(historyQuery));
    }

    private void assertBusinessTableCounts(long expectedCount) {
        for (String table : List.of("users", "wallets", "refresh_tokens", "refresh_token_families")) {
            Long count = jdbcTemplate.queryForObject("SELECT count(*) FROM public." + table, Long.class);
            assertEquals(expectedCount, count, () -> "Unexpected row count in " + table);
        }
    }
}
