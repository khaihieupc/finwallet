package com.example.finwalletapplication.integration;

import com.example.finwalletapplication.integration.config.PostgreSQLContainerConfig;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
@Import(PostgreSQLContainerConfig.class)
@AutoConfigureMockMvc
public abstract class AbstractIntegrationTest {
    @Autowired
    protected MockMvc mockMvc;
    @Autowired
    protected JdbcTemplate jdbcTemplate;
    @Autowired
    protected PostgreSQLContainer postgresContainer;

    @Autowired
    protected DataSource dataSource;
    @BeforeEach
    void cleanDatabase() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            assertTrue(connection.getAutoCommit(), "Cleanup connection must use auto-commit");
            assertEquals(postgresContainer.getJdbcUrl(), connection.getMetaData().getURL(),
                    "Expected the PostgreSQL test container JDBC URL");

            JdbcTemplate cleanupJdbcTemplate = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            String databaseName = cleanupJdbcTemplate.queryForObject("SELECT current_database()", String.class);
            assertEquals("finwallet_test", databaseName, "Expected the integration test database");

            cleanupJdbcTemplate.execute("""
                    TRUNCATE TABLE
                                        public.transactions,
                                        public.refresh_tokens,
                                        public.refresh_token_families,
                                        public.wallets,
                                        public.users
                                    RESTART IDENTITY
                    """);
        }
    }
}
