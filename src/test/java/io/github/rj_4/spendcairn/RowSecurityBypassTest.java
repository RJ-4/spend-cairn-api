package io.github.rj_4.spendcairn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rj_4.spendcairn.common.UserTransaction;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Proves that the account the application connects with cannot get around row security. */
@SpringBootTest
class RowSecurityBypassTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TestData testData;
    private UUID user;

    /**
     * Creates a user with one expense, so that there is a row to protect.
     *
     * @throws DataAccessException if the rows cannot be added
     */
    @BeforeEach
    void createUser() {
        testData = new TestData(jdbcTemplate, userTransaction);
        user = testData.createUser();
        testData.createExpense(user);
    }

    /**
     * Removes the rows of this test.
     *
     * @throws DataAccessException if a row cannot be removed
     */
    @AfterEach
    void deleteUsers() {
        testData.deleteUsers();
    }

    /**
     * Checks that the application's account is an ordinary one: not a superuser, without the right to
     * bypass row security, and neither the owner of the expense table nor a member of the owner.
     *
     * @throws AssertionError if the account has one of these
     */
    @Test
    void sec1ApplicationAccountCannotBypassRowSecurity() {
        String account = jdbcTemplate.queryForObject("SELECT current_user", String.class);
        Boolean superuser = jdbcTemplate.queryForObject(
                "SELECT rolsuper FROM pg_roles WHERE rolname = current_user", Boolean.class);
        Boolean bypassesRowSecurity = jdbcTemplate.queryForObject(
                "SELECT rolbypassrls FROM pg_roles WHERE rolname = current_user", Boolean.class);
        Boolean memberOfTheOwner = jdbcTemplate.queryForObject(
                "SELECT pg_has_role(current_user, relowner, 'MEMBER') FROM pg_class "
                        + "WHERE oid = 'expense'::regclass",
                Boolean.class);

        assertThat(account).isEqualTo("sc_app");
        assertThat(superuser).isFalse();
        assertThat(bypassesRowSecurity).isFalse();
        assertThat(tableOwner()).isNotEqualTo(account);
        assertThat(memberOfTheOwner).isFalse();
    }

    /**
     * Checks that the application's account cannot switch row security off or change its policy. The
     * transaction is rolled back, so that a statement that is wrongly accepted changes nothing.
     *
     * @param statement a statement that only the owner of the table may run
     * @throws AssertionError if the statement is accepted
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "ALTER TABLE expense DISABLE ROW LEVEL SECURITY",
            "ALTER POLICY own_rows ON expense USING (true)",
            "DROP POLICY own_rows ON expense",
            "CREATE POLICY all_rows ON expense USING (true)"})
    void sec1ApplicationAccountCannotChangeRowSecurity(String statement) {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            status.setRollbackOnly();
            jdbcTemplate.execute(statement);
        })).isInstanceOf(DataAccessException.class)
                .rootCause()
                .hasMessageContaining("must be owner");
    }

    /**
     * Checks that the application's account cannot become the owner of the expense table.
     *
     * @throws AssertionError if the change of role is accepted
     */
    @Test
    void sec1ApplicationAccountCannotBecomeTheOwner() {
        String owner = tableOwner();

        assertThatThrownBy(() -> userTransaction.execute(user, () ->
                jdbcTemplate.queryForObject("SELECT set_config('role', ?, true)", String.class, owner)))
                .isInstanceOf(DataAccessException.class)
                .rootCause()
                .hasMessageContaining("permission denied");
    }

    /**
     * Checks that asking PostgreSQL to skip row security makes a query fail, instead of showing all
     * rows. The setting lasts only for the transaction.
     *
     * @throws AssertionError if the query returns rows
     */
    @Test
    void sec1TurningRowSecurityOffMakesAQueryFail() {
        assertThatThrownBy(() -> userTransaction.execute(user, () -> {
            jdbcTemplate.execute("SET LOCAL row_security = off");
            return jdbcTemplate.queryForObject("SELECT count(*) FROM expense", Integer.class);
        })).isInstanceOf(DataAccessException.class)
                .rootCause()
                .hasMessageContaining("row-level security policy");
    }

    /**
     * Checks that the application's account can read and change the data of the tables, but not change a
     * membership of a collection, which is only added or removed, and has no other right. TRUNCATE, for example, would ignore row security. The rights counted are all
     * that the account can use, also those given to PUBLIC or through a role. The migration history is
     * not among the tables.
     *
     * @throws AssertionError if a right is missing, or there is one too many
     */
    @Test
    void sec1ApplicationAccountHasOnlyDataRights() {
        List<String> expected = new ArrayList<>();
        for (String table : List.of("app_user", "user_identity", "login_session", "expense", "collection")) {
            for (String right : List.of("SELECT", "INSERT", "UPDATE", "DELETE")) {
                expected.add(table + " " + right);
            }
        }
        for (String right : List.of("SELECT", "INSERT", "DELETE")) {
            expected.add("collection_expense " + right);
        }

        // information_schema.role_table_grants would leave out grants to PUBLIC.
        List<String> granted = jdbcTemplate.queryForList("""
                SELECT c.relname || ' ' || p
                FROM pg_class c
                CROSS JOIN unnest(array['SELECT', 'INSERT', 'UPDATE', 'DELETE', 'TRUNCATE', 'REFERENCES',
                                        'TRIGGER', 'MAINTAIN']) p
                WHERE c.relnamespace = 'public'::regnamespace AND c.relkind IN ('r', 'p', 'v', 'm')
                  AND has_table_privilege(c.oid, p)
                """, String.class);

        assertThat(granted).containsExactlyInAnyOrderElementsOf(expected);
    }

    /**
     * Reads which account owns the expense table.
     *
     * @return the name of the account
     * @throws DataAccessException if the query fails
     */
    private String tableOwner() {
        return jdbcTemplate.queryForObject(
                "SELECT pg_get_userbyid(relowner) FROM pg_class WHERE oid = 'expense'::regclass",
                String.class);
    }
}
