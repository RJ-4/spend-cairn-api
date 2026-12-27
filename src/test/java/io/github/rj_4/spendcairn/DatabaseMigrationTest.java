package io.github.rj_4.spendcairn;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Proves that the migrations run on PostgreSQL 19. It needs the test database: without it the
 * application cannot start and every test here fails. The migration history and schemas belong to the
 * owner's account, which Flyway uses, not to the application's.
 */
@SpringBootTest
class DatabaseMigrationTest {

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * Checks that the test database is PostgreSQL 19, the version used on the PC, in the pipeline and
     * on the server.
     *
     * @throws AssertionError if the server has another major version
     */
    @Test
    void testDatabaseIsPostgreSql19() {
        Integer versionNumber = jdbcTemplate.queryForObject("SHOW server_version_num", Integer.class);

        // The number is 190000 for 19.0, 190001 for 19.1 and so on.
        assertThat(versionNumber / 10_000).isEqualTo(19);
    }

    /**
     * Checks that starting the application applied the first migration to the test database.
     *
     * @throws AssertionError if the migration history has no successful version 1
     */
    @Test
    void startupAppliesTheFirstMigration() {
        Boolean success = owner().queryForObject(
                "SELECT success FROM flyway_schema_history WHERE version = '1'", Boolean.class);

        assertThat(success).isTrue();
    }

    /**
     * Runs all migrations from the start, in a new empty schema, with the settings the application
     * uses. The test above alone would not show this, because a database migrated by an earlier run
     * is left as it is. The schema is removed afterwards.
     *
     * @throws AssertionError if a migration does not run or does not succeed
     */
    @Test
    void allMigrationsRunOnAnEmptySchema() {
        String schema = "migration_test_" + UUID.randomUUID().toString().replace("-", "");
        Flyway emptySchemaFlyway = Flyway.configure()
                .configuration(flyway.getConfiguration())
                .schemas(schema)
                .defaultSchema(schema)
                .load();

        try {
            MigrateResult result = emptySchemaFlyway.migrate();

            assertThat(result.success).isTrue();
            assertThat(result.migrationsExecuted)
                    .isPositive()
                    .isEqualTo(flyway.info().applied().length);
            assertThat(emptySchemaFlyway.info().pending()).isEmpty();
        } finally {
            // A schema name cannot be a query parameter. This one is generated above.
            owner().execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }

    /**
     * Gives access to the database with the account that runs the migrations.
     *
     * @return runs statements as the owner of the tables
     *
     * Throws no exceptions.
     */
    private JdbcTemplate owner() {
        return new JdbcTemplate(flyway.getConfiguration().getDataSource());
    }
}
