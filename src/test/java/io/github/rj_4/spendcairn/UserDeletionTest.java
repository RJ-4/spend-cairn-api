package io.github.rj_4.spendcairn;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.common.UserTransaction;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

/** What the database removes together with a user. */
@SpringBootTest
class UserDeletionTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    @Autowired
    private Flyway flyway;

    private TestData testData;

    /**
     * Prepares the helper that creates the rows.
     *
     * Throws no exceptions.
     */
    @BeforeEach
    void prepareData() {
        testData = new TestData(jdbcTemplate, userTransaction);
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
     * Checks that deleting a user removes their logins, sessions and expenses, and nothing of another
     * user. The rows are counted as the owner of the tables, who also sees what row security hides.
     *
     * @throws AssertionError if a row of the deleted user stays, or one of the other user is gone
     */
    @Test
    void deletingAUserRemovesOnlyTheirRows() {
        UUID deleted = createUserWithRows();
        UUID kept = createUserWithRows();

        jdbcTemplate.update("DELETE FROM app_user WHERE id = ?", deleted);

        assertRowsPerTable(deleted, 0);
        assertRowsPerTable(kept, 1);
    }

    /**
     * Creates a user with one login, one session and one expense.
     *
     * @return the ID of the user
     * @throws DataAccessException if a row cannot be added
     */
    private UUID createUserWithRows() {
        UUID user = testData.createUser();
        jdbcTemplate.update("INSERT INTO user_identity (provider, subject, user_id, email) VALUES ('GOOGLE', ?, ?, ?)",
                UUID.randomUUID().toString(), user, "test@example.com");
        // A made-up hash: any bytes that no other session has.
        jdbcTemplate.update("INSERT INTO login_session (token_hash, user_id) VALUES (sha256(convert_to(?, 'UTF8')), ?)",
                UUID.randomUUID().toString(), user);
        testData.createExpense(user);
        return user;
    }

    /**
     * Checks how many logins, sessions and expenses a user has.
     *
     * @param user  the user whose rows are counted
     * @param count the number expected in each of the three tables
     * @throws AssertionError      if a table has another number of rows
     * @throws DataAccessException if a query fails
     */
    private void assertRowsPerTable(UUID user, int count) {
        JdbcTemplate ownerJdbcTemplate = new JdbcTemplate(flyway.getConfiguration().getDataSource());

        assertThat(ownerJdbcTemplate.queryForObject(
                "SELECT count(*) FROM user_identity WHERE user_id = ?", Integer.class, user))
                .isEqualTo(count);
        assertThat(ownerJdbcTemplate.queryForObject(
                "SELECT count(*) FROM login_session WHERE user_id = ?", Integer.class, user))
                .isEqualTo(count);
        assertThat(ownerJdbcTemplate.queryForObject(
                "SELECT count(*) FROM expense WHERE user_id = ?", Integer.class, user))
                .isEqualTo(count);
    }
}
