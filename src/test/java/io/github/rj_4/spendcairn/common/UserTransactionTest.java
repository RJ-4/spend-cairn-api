package io.github.rj_4.spendcairn.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rj_4.spendcairn.TestData;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The transaction that works for one user. */
@SpringBootTest
class UserTransactionTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @PersistenceContext
    private EntityManager entityManager;

    private TestData testData;
    private UUID user;

    /**
     * Creates the user the transactions work for.
     *
     * @throws DataAccessException if the row cannot be added
     */
    @BeforeEach
    void createUser() {
        testData = new TestData(jdbcTemplate, userTransaction);
        user = testData.createUser();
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
     * Checks that the work runs with the user set, and that its result is returned.
     *
     * @throws AssertionError if the result is another value
     */
    @Test
    void returnsTheResultOfTheWork() {
        String result = userTransaction.execute(user, this::currentUserSetting);

        assertThat(result).isEqualTo(user.toString());
    }

    /**
     * Checks that what the work changes is kept.
     *
     * @throws AssertionError if the expense is not there afterwards
     */
    @Test
    void commitsTheWork() {
        testData.createExpense(user);

        assertThat(expenseCount()).isOne();
    }

    /**
     * Checks that an exception undoes the work and reaches the caller unchanged.
     *
     * @throws AssertionError if the expense stays, or another exception arrives
     */
    @Test
    void rollsBackAndPassesOnAnException() {
        IllegalArgumentException failure = new IllegalArgumentException("made-up failure");

        assertThatThrownBy(() -> userTransaction.execute(user, () -> {
            testData.insertExpense(UUID.randomUUID(), user, "100", "100", "0", null);
            throw failure;
        })).isSameAs(failure);

        assertThat(expenseCount()).isZero();
    }

    /**
     * Checks that a missing user is refused before the work runs.
     *
     * @throws AssertionError if no exception is thrown, or the work runs
     */
    @Test
    void refusesAMissingUser() {
        AtomicBoolean ran = new AtomicBoolean();

        assertThatNullPointerException()
                .isThrownBy(() -> userTransaction.execute(null, () -> ran.getAndSet(true)));

        assertThat(ran).isFalse();
    }

    /**
     * Checks that a second call inside the first is refused, and that the first keeps its user.
     *
     * @throws AssertionError if the inner call runs, or the user changes
     */
    @Test
    void refusesACallInsideAnotherCall() {
        AtomicBoolean ran = new AtomicBoolean();

        String userAfterwards = userTransaction.execute(user, () -> {
            assertThatThrownBy(() -> userTransaction.execute(UUID.randomUUID(), () -> ran.getAndSet(true)))
                    .isInstanceOf(IllegalStateException.class);
            return currentUserSetting();
        });

        assertThat(ran).isFalse();
        assertThat(userAfterwards).isEqualTo(user.toString());
    }

    /**
     * Checks that a call inside a transaction that was started elsewhere is refused too.
     *
     * @throws AssertionError if the call runs
     */
    @Test
    void refusesACallInsideAnotherTransaction() {
        AtomicBoolean ran = new AtomicBoolean();

        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                assertThatThrownBy(() -> userTransaction.execute(user, () -> ran.getAndSet(true)))
                        .isInstanceOf(IllegalStateException.class));

        assertThat(ran).isFalse();
    }

    /**
     * Checks that a query through JPA sees the expenses of the transaction's user only, and none
     * outside such a transaction.
     *
     * @throws AssertionError if it sees another user's expense, or one without a user
     */
    @Test
    void sec1AQueryThroughJpaSeesOnlyTheUsersExpenses() {
        UUID other = testData.createUser();
        testData.createExpense(user);
        testData.createExpense(other);

        List<?> ownRows = userTransaction.execute(user, this::expenseOwnersThroughJpa);
        List<?> rowsWithoutUser = new TransactionTemplate(transactionManager)
                .execute(status -> expenseOwnersThroughJpa());

        assertThat(ownRows).isEqualTo(List.of(user));
        assertThat(rowsWithoutUser).isEmpty();
        assertThat(expenseOwnersThroughJpa()).isEmpty();
    }

    /**
     * Checks that {@code JdbcTemplate} and JPA work in the same database transaction, on which the user
     * is set.
     *
     * @throws AssertionError if their transactions or their users differ
     */
    @Test
    void sec1JdbcAndJpaShareTheTransaction() {
        String query = "SELECT pg_current_xact_id()::text || ' ' || current_setting('app.user_id')";

        userTransaction.execute(user, () -> {
            String throughJdbc = jdbcTemplate.queryForObject(query, String.class);

            assertThat(entityManager.createNativeQuery(query, String.class).getSingleResult()).isEqualTo(throughJdbc);
            assertThat(throughJdbc).endsWith(user.toString());
            return null;
        });
    }

    /**
     * Reads through JPA whose the visible expenses are.
     *
     * @return the user ID of each visible expense
     * @throws jakarta.persistence.PersistenceException if the query fails
     */
    private List<?> expenseOwnersThroughJpa() {
        return entityManager.createNativeQuery("SELECT user_id FROM expense", UUID.class).getResultList();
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
     * Counts the expenses of the user of this test.
     *
     * @return the number of expenses
     * @throws DataAccessException if the query fails
     */
    private int expenseCount() {
        return userTransaction.execute(user, () ->
                jdbcTemplate.queryForObject("SELECT count(*) FROM expense", Integer.class));
    }
}
