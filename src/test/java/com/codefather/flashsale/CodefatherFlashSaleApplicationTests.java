package com.codefather.flashsale;

import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@SpringBootTest
class CodefatherFlashSaleApplicationTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRESQL =
            new PostgreSQLContainer("postgres:18.7");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void applicationStartsAndFlywayInitializesPostgreSQL() {
        Integer migratedRows = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM app_metadata
                WHERE metadata_key = 'schema_version'
                  AND metadata_value = 'v1'
                """,
                Integer.class
        );

        assertThat(migratedRows).isEqualTo(1);
    }

    @Test
    void flywayCreatesCatalogInventoryAndFlashSaleTables() {
        assertThat(tableExists("products")).isTrue();
        assertThat(tableExists("inventory")).isTrue();
        assertThat(tableExists("flash_sales")).isTrue();
    }

    private boolean tableExists(String tableName) {
        Integer matchingTables = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name = ?
                """,
                Integer.class,
                tableName
        );

        return matchingTables != null && matchingTables == 1;
    }
}