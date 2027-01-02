package io.github.rj_4.spendcairn;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rj_4.spendcairn.common.UserTransaction;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Creates made-up users and expenses in the test database, and removes them again. Each test calls
 * {@link #deleteUsers()} when it ends, so that no rows stay behind.
 */
public final class TestData {

    private final JdbcTemplate jdbcTemplate;
    private final UserTransaction userTransaction;
    private final List<UUID> users = new ArrayList<>();

    /**
     * Prepares a helper that works with the application's own database account.
     *
     * @param jdbcTemplate    runs the statements as that account
     * @param userTransaction sets the user for the statements that row security protects
     *
     * Throws no exceptions.
     */
    public TestData(JdbcTemplate jdbcTemplate, UserTransaction userTransaction) {
        this.jdbcTemplate = jdbcTemplate;
        this.userTransaction = userTransaction;
    }

    /**
     * Adds a user with a random ID.
     *
     * @return the ID of the new user
     * @throws org.springframework.dao.DataAccessException if the row cannot be added
     */
    public UUID createUser() {
        UUID userId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO app_user (id, display_name) VALUES (?, ?)", userId, "Test user");
        users.add(userId);
        return userId;
    }

    /**
     * Starts a session of a user that was used just now, as a login does.
     *
     * @param userId the user
     * @return the token of the session
     * @throws org.springframework.dao.DataAccessException if the row cannot be added
     * @throws IllegalStateException                       if Java has no SHA-256
     */
    public String createSession(UUID userId) {
        String token = "test-token-" + UUID.randomUUID();
        try {
            jdbcTemplate.update("INSERT INTO login_session (token_hash, user_id) VALUES (?, ?)",
                    MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)), userId);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        return token;
    }

    /**
     * Adds an ordinary expense of 500 rupees, paid in full, for a user.
     *
     * @param userId             the user who owns the expense
     * @return the ID of the new expense
     * @throws org.springframework.dao.DataAccessException if the row cannot be added
     */
    public UUID createExpense(UUID userId) {
        return createExpense(userId, "500", "500", "0", null);
    }

    /**
     * Adds an expense with the given amounts for a user, in a transaction of that user.
     *
     * @param userId             the user who owns the expense
     * @param billAmount         the bill amount, as a decimal such as "500.50"
     * @param paidAmount         the amount paid
     * @param expectedBackAmount the amount expected back
     * @param repaymentStatus    the repayment status code, or null for none
     * @return the ID of the new expense
     * @throws org.springframework.dao.DataAccessException if the database refuses the row
     */
    public UUID createExpense(
            UUID userId, String billAmount, String paidAmount, String expectedBackAmount, String repaymentStatus) {
        UUID expenseId = UUID.randomUUID();
        userTransaction.execute(userId, () ->
                insertExpense(expenseId, userId, billAmount, paidAmount, expectedBackAmount, repaymentStatus));
        return expenseId;
    }

    /**
     * Inserts an expense in whatever transaction is running, without setting a user. The category is
     * left out, so that the database gives its default.
     *
     * @param expenseId          the ID of the expense
     * @param userId             the user written into the row
     * @param billAmount         the bill amount, as a decimal such as "500.50"
     * @param paidAmount         the amount paid
     * @param expectedBackAmount the amount expected back
     * @param repaymentStatus    the repayment status code, or null for none
     * @return the number of rows added
     * @throws org.springframework.dao.DataAccessException if the database refuses the row
     */
    public int insertExpense(UUID expenseId, UUID userId, String billAmount, String paidAmount,
            String expectedBackAmount, String repaymentStatus) {
        return jdbcTemplate.update("""
                INSERT INTO expense (id, user_id, expense_date, description, payment_mode, bill_amount,
                                     paid_amount, expected_back_amount, repayment_status, category_source)
                VALUES (?, ?, ?, 'Test expense', 'UPI', ?, ?, ?, ?, 'DEFAULT')
                """,
                expenseId, userId, LocalDate.of(2026, 1, 15), new BigDecimal(billAmount), new BigDecimal(paidAmount),
                new BigDecimal(expectedBackAmount), repaymentStatus);
    }

    /**
     * Adds a collection of a user.
     *
     * @param userId the user who owns it
     * @param name   its name
     * @return its ID
     * @throws org.springframework.dao.DataAccessException if the database refuses the row
     */
    public UUID createCollection(UUID userId, String name) {
        UUID collectionId = UUID.randomUUID();
        userTransaction.execute(userId, () -> jdbcTemplate.update(
                "INSERT INTO collection (id, user_id, name) VALUES (?, ?, ?)", collectionId, userId, name));
        return collectionId;
    }

    /**
     * Puts an expense of a user into one of their collections.
     *
     * @param userId       the user who owns both
     * @param collectionId the collection
     * @param expenseId    the expense
     * @throws org.springframework.dao.DataAccessException if the database refuses the row
     */
    public void putInCollection(UUID userId, UUID collectionId, UUID expenseId) {
        userTransaction.execute(userId, () -> jdbcTemplate.update(
                "INSERT INTO collection_expense (collection_id, expense_id, user_id) VALUES (?, ?, ?)",
                collectionId, expenseId, userId));
    }

    /**
     * Removes the users this helper created. Their logins, sessions and expenses go with them.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    public void deleteUsers() {
        users.forEach(userId -> jdbcTemplate.update("DELETE FROM app_user WHERE id = ?", userId));
        users.clear();
    }

    /**
     * Checks that a statement is refused by the constraint with the given name.
     *
     * @param constraint the name of the constraint
     * @param statement  runs the statement
     * @throws AssertionError if the statement succeeds, or fails for another reason
     */
    public static void assertRejectedBy(String constraint, ThrowingCallable statement) {
        assertThatThrownBy(statement)
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause()
                .hasMessageContaining(constraint);
    }
}
