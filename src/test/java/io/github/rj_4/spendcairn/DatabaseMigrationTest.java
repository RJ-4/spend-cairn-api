package io.github.rj_4.spendcairn;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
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
        String schema = newSchemaName();
        Flyway emptySchemaFlyway = flywayFor(schema).load();

        try {
            MigrateResult result = emptySchemaFlyway.migrate();

            assertThat(result.success).isTrue();
            assertThat(result.migrationsExecuted)
                    .isPositive()
                    .isEqualTo(flyway.info().applied().length);
            assertThat(emptySchemaFlyway.info().pending()).isEmpty();
        } finally {
            drop(schema);
        }
    }

    /**
     * Checks that the migration to the category Other household moves the expenses that have the old code,
     * as the category and as the category the AI chose, and leaves the others (CAT-1). The rows are added
     * in a new schema that is migrated only as far as the version before. The schema is removed afterwards.
     *
     * @throws AssertionError if a row does not have the expected codes
     */
    @Test
    void cat1V4MovesRentHomeExpensesToOtherHousehold() {
        String schema = newSchemaName();
        try {
            flywayFor(schema).target("3").load().migrate();
            UUID user = UUID.randomUUID();
            owner().update("INSERT INTO " + schema + ".app_user (id, display_name) VALUES (?, 'Test user')", user);
            String add = "INSERT INTO " + schema + ".expense (id, user_id, expense_date, description, payment_mode,"
                    + " bill_amount, paid_amount, category, ai_category, category_source)"
                    + " VALUES (?, ?, DATE '2026-01-15', ?, 'UPI', 500, 500, ?, ?, 'USER')";
            owner().update(add, UUID.randomUUID(), user, "first", "RENT_HOME", null);
            owner().update(add, UUID.randomUUID(), user, "second", "DINING", "RENT_HOME");
            owner().update(add, UUID.randomUUID(), user, "third", "TRAVEL", "TRAVEL");

            flywayFor(schema).load().migrate();

            assertThat(owner().queryForList("SELECT description || ' ' || category || ' '"
                    + " || coalesce(ai_category, 'none') FROM " + schema + ".expense ORDER BY description",
                    String.class))
                    .containsExactly("first OTHER_HOUSEHOLD none", "second DINING OTHER_HOUSEHOLD",
                            "third TRAVEL TRAVEL");
        } finally {
            drop(schema);
        }
    }

    /**
     * Checks that the migration to collections keeps the expenses of the version before, that an expense of
     * that time can join a collection of its user, and that a user cannot have two names that differ only in
     * capitals, also in letters outside English (COL-1). The rows are added in a new schema that is migrated
     * only as far as the version before. The schema is removed afterwards.
     *
     * @throws AssertionError if a row is lost or a rule does not hold
     */
    @Test
    void col1V6KeepsExpensesAndAddsCollections() {
        String schema = newSchemaName();
        try {
            flywayFor(schema).target("5").load().migrate();
            UUID user = UUID.randomUUID();
            UUID expense = UUID.randomUUID();
            UUID collection = UUID.randomUUID();
            owner().update("INSERT INTO " + schema + ".app_user (id, display_name) VALUES (?, 'Test user')", user);
            owner().update("INSERT INTO " + schema + ".expense (id, user_id, expense_date, description,"
                    + " payment_mode, bill_amount, paid_amount, category_source)"
                    + " VALUES (?, ?, DATE '2026-01-15', 'Test expense', 'UPI', 500, 500, 'USER')", expense, user);

            flywayFor(schema).load().migrate();

            String add = "INSERT INTO " + schema + ".collection (id, user_id, name) VALUES (?, ?, ?)";
            owner().update(add, collection, user, "\u00c9t\u00e9 \u0394\u0395\u039b");
            owner().update("INSERT INTO " + schema + ".collection_expense (collection_id, expense_id, user_id)"
                    + " VALUES (?, ?, ?)", collection, expense, user);
            TestData.assertRejectedBy("collection_user_name",
                    () -> owner().update(add, UUID.randomUUID(), user, "\u00e9T\u00c9 \u03b4\u03b5\u03bb"));
            assertThat(owner().queryForObject("SELECT count(*) FROM " + schema + ".collection_expense",
                    Integer.class)).isEqualTo(1);
        } finally {
            drop(schema);
        }
    }

    /**
     * Makes a name for a schema that does not exist yet.
     *
     * @return the name, of letters, digits and underscores only
     *
     * Throws no exceptions.
     */
    private static String newSchemaName() {
        return "migration_test_" + UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * Prepares Flyway for a schema of its own, with the settings the application uses.
     *
     * @param schema the schema
     * @return the settings, which a test may change before it loads them
     *
     * Throws no exceptions.
     */
    private FluentConfiguration flywayFor(String schema) {
        return Flyway.configure()
                .configuration(flyway.getConfiguration())
                .schemas(schema)
                .defaultSchema(schema);
    }

    /**
     * Removes a schema that a test made, with all in it.
     *
     * @param schema a name from {@link #newSchemaName()}
     * @throws org.springframework.dao.DataAccessException if it cannot be removed
     */
    private void drop(String schema) {
        // A schema name cannot be a query parameter. This one is generated by the test.
        owner().execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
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
