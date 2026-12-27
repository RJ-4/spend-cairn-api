package io.github.rj_4.spendcairn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zaxxer.hikari.HikariDataSource;
import io.github.rj_4.spendcairn.common.UserTransaction;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Proves that the database keeps users' expenses apart, even for SQL that has no user filter. The
 * pool has one connection, so every statement of the application reuses the same one.
 */
@SpringBootTest(properties = "spring.datasource.hikari.maximum-pool-size=1")
class RowSecurityTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private Flyway flyway;

    private TestData testData;
    private UUID firstUser;
    private UUID secondUser;
    private UUID firstExpense;
    private UUID secondExpense;

    /**
     * Creates two users with one expense each.
     *
     * @throws DataAccessException if the rows cannot be added
     */
    @BeforeEach
    void createTwoUsers() {
        testData = new TestData(jdbcTemplate, userTransaction);
        firstUser = testData.createUser();
        secondUser = testData.createUser();
        firstExpense = testData.createExpense(firstUser);
        secondExpense = testData.createExpense(secondUser);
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
     * Checks that a query without a user filter returns only the current user's rows.
     *
     * @throws AssertionError if a user sees other rows, or does not see their own
     */
    @Test
    void sec1QueryWithoutAUserFilterReturnsOnlyTheCurrentUsersRows() {
        assertThat(visibleExpenses(firstUser)).containsExactly(firstExpense);
        assertThat(visibleExpenses(secondUser)).containsExactly(secondExpense);
    }

    /**
     * Checks that no rows are returned when no user is set, both on a new connection and on one that
     * had a user before.
     *
     * @throws SQLException   if the pool cannot be reached
     * @throws AssertionError if a row is returned
     */
    @Test
    void sec1NoRowsAreReturnedWhenNoUserIsSet() throws SQLException {
        assertThat(countAsOwner()).isEqualTo(2);
        assertThat(countWithoutUser()).isZero();

        // A new connection, on which the setting never existed.
        dataSource.unwrap(HikariDataSource.class).getHikariPoolMXBean().softEvictConnections();

        assertThat(currentUserSetting()).isNull();
        assertThat(countWithoutUser()).isZero();
    }

    /**
     * Checks that the next statements on the same connection do not see the previous user, after a
     * transaction that was committed.
     *
     * @throws AssertionError if the connection differs, or it still has the previous user
     */
    @Test
    void sec1ReusedConnectionDoesNotKeepThePreviousUser() {
        Integer firstConnection = userTransaction.execute(firstUser, this::connectionId);

        assertThat(connectionId()).isEqualTo(firstConnection);
        assertThat(currentUserSetting()).isNullOrEmpty();
        assertThat(countWithoutUser()).isZero();

        Integer secondConnection = userTransaction.execute(secondUser, this::connectionId);

        assertThat(secondConnection).isEqualTo(firstConnection);
        assertThat(visibleExpenses(secondUser)).containsExactly(secondExpense);
    }

    /**
     * Checks that a transaction that was rolled back leaves no user on the connection either.
     *
     * @throws AssertionError if the connection differs, or it still has the previous user
     */
    @Test
    void sec1ReusedConnectionDoesNotKeepTheUserAfterARollback() {
        Integer connection = connectionId();

        assertThatThrownBy(() -> userTransaction.execute(firstUser, () -> {
            throw new IllegalStateException("made-up failure");
        })).hasMessage("made-up failure");

        assertThat(connectionId()).isEqualTo(connection);
        assertThat(currentUserSetting()).isNullOrEmpty();
        assertThat(countWithoutUser()).isZero();
    }

    /**
     * Checks that a user cannot add a row for another user.
     *
     * @throws AssertionError if the row is accepted
     */
    @Test
    void sec1UserCannotAddARowForAnotherUser() {
        assertRefusedByRowSecurity(() -> userTransaction.execute(firstUser, () ->
                testData.insertExpense(UUID.randomUUID(), secondUser, "100", "100", "0", null)));

        assertThat(countAsOwner()).isEqualTo(2);
    }

    /**
     * Checks that a row cannot be added when no user is set.
     *
     * @throws AssertionError if the row is accepted
     */
    @Test
    void sec1RowCannotBeAddedWhenNoUserIsSet() {
        assertRefusedByRowSecurity(() ->
                testData.insertExpense(UUID.randomUUID(), firstUser, "100", "100", "0", null));

        assertThat(countAsOwner()).isEqualTo(2);
    }

    /**
     * Checks that a user cannot hand one of their rows to another user.
     *
     * @throws AssertionError if the row changes its user
     */
    @Test
    void sec1UserCannotMoveARowToAnotherUser() {
        assertRefusedByRowSecurity(() -> userTransaction.execute(firstUser, () ->
                jdbcTemplate.update("UPDATE expense SET user_id = ? WHERE id = ?", secondUser, firstExpense)));

        assertThat(visibleExpenses(firstUser)).containsExactly(firstExpense);
        assertThat(visibleExpenses(secondUser)).containsExactly(secondExpense);
    }

    /**
     * Checks that an update or delete of another user's row changes nothing.
     *
     * @throws AssertionError if a row is changed or removed
     */
    @Test
    void sec1UserCannotChangeOrDeleteAnotherUsersRow() {
        int updated = userTransaction.execute(firstUser, () ->
                jdbcTemplate.update("UPDATE expense SET description = 'Changed' WHERE id = ?", secondExpense));
        int deleted = userTransaction.execute(firstUser, () ->
                jdbcTemplate.update("DELETE FROM expense WHERE id = ?", secondExpense));

        assertThat(updated).isZero();
        assertThat(deleted).isZero();
        String description = owner().queryForObject(
                "SELECT description FROM expense WHERE id = ?", String.class, secondExpense);
        assertThat(description).isEqualTo("Test expense");
    }

    /**
     * Reads every expense the given user can see, with no filter in the SQL.
     *
     * @param userId the user set for the transaction
     * @return the IDs of the visible expenses
     * @throws DataAccessException if the query fails
     */
    private List<UUID> visibleExpenses(UUID userId) {
        return userTransaction.execute(userId, () -> jdbcTemplate.queryForList("SELECT id FROM expense", UUID.class));
    }

    /**
     * Counts the expenses the application sees without setting a user.
     *
     * @return the number of visible rows
     * @throws DataAccessException if the query fails
     */
    private Integer countWithoutUser() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM expense", Integer.class);
    }

    /**
     * Counts the expenses of this test's two users as the owner of the table, who sees all rows.
     *
     * @return the number of rows
     * @throws DataAccessException if the query fails
     */
    private Integer countAsOwner() {
        return owner().queryForObject(
                "SELECT count(*) FROM expense WHERE user_id IN (?, ?)", Integer.class, firstUser, secondUser);
    }

    /**
     * Gives access to the database as the owner of the tables, with a connection of its own.
     *
     * @return runs statements as the owner
     *
     * Throws no exceptions.
     */
    private JdbcTemplate owner() {
        return new JdbcTemplate(flyway.getConfiguration().getDataSource());
    }

    /**
     * Reads which database process serves the current connection.
     *
     * @return the process ID, which is different for every connection
     * @throws DataAccessException if the query fails
     */
    private Integer connectionId() {
        return jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class);
    }

    /**
     * Reads the user that is set on the current connection.
     *
     * @return the value of {@code app.user_id}, or null or empty when no user is set
     * @throws DataAccessException if the query fails
     */
    private String currentUserSetting() {
        return jdbcTemplate.queryForObject("SELECT current_setting('app.user_id', true)", String.class);
    }

    /**
     * Checks that a statement is refused by the row security policy.
     *
     * @param statement runs the statement
     * @throws AssertionError if the statement succeeds, or fails for another reason
     */
    private static void assertRefusedByRowSecurity(ThrowingCallable statement) {
        assertThatThrownBy(statement)
                .isInstanceOf(DataAccessException.class)
                .rootCause()
                .hasMessageContaining("row-level security policy");
    }
}
