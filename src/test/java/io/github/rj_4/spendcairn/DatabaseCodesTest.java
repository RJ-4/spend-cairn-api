package io.github.rj_4.spendcairn;

import static io.github.rj_4.spendcairn.TestData.assertRejectedBy;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.common.UserTransaction;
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

/** The text codes that the database accepts, and the values it refuses. */
@SpringBootTest
class DatabaseCodesTest {

    private static final String SET_PAYMENT_MODE = "UPDATE expense SET payment_mode = ? WHERE id = ?";
    private static final String SET_CATEGORY = "UPDATE expense SET category = ? WHERE id = ?";
    private static final String SET_AI_CATEGORY = "UPDATE expense SET ai_category = ? WHERE id = ?";
    private static final String SET_CATEGORY_SOURCE = "UPDATE expense SET category_source = ? WHERE id = ?";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    private TestData testData;
    private UUID user;
    private UUID expense;

    /**
     * Creates a user with one expense, whose codes the tests change.
     *
     * @throws DataAccessException if the rows cannot be added
     */
    @BeforeEach
    void createExpense() {
        testData = new TestData(jdbcTemplate, userTransaction);
        user = testData.createUser();
        expense = testData.createExpense(user, "100", "100", "50", "PENDING");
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
     * Checks that an expense added without a category gets Other.
     *
     * @throws AssertionError if it has another category
     */
    @Test
    void cat1ExpenseWithoutACategoryIsOther() {
        String category = userTransaction.execute(user, () ->
                jdbcTemplate.queryForObject("SELECT category FROM expense WHERE id = ?", String.class, expense));

        assertThat(category).isEqualTo("OTHER");
    }

    /**
     * Checks that every payment mode is accepted.
     *
     * @param code the payment mode
     * @throws AssertionError if the expense is not changed
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "UPI", "CASH", "NETBANKING", "CREDIT_CARD", "DEBIT_CARD", "PREPAID_CARD", "WALLET_GIFT_CARD"})
    void everyPaymentModeIsAccepted(String code) {
        assertThat(change(SET_PAYMENT_MODE, code)).isOne();
    }

    /**
     * Checks that every category is accepted, chosen for the expense and chosen by the AI.
     *
     * @param code the category
     * @throws AssertionError if the expense is not changed
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "GROCERIES", "DINING", "BILLS_RECHARGES", "FUEL_TRANSPORT", "SHOPPING", "ENTERTAINMENT",
            "HEALTH", "INSURANCE", "EDUCATION", "TRAVEL", "OTHER_HOUSEHOLD", "TAX_PAYMENTS", "OTHER"})
    void everyCategoryIsAccepted(String code) {
        assertThat(change(SET_CATEGORY, code)).isOne();
        assertThat(change(SET_AI_CATEGORY, code)).isOne();
    }

    /**
     * Checks that the old code of Other household is refused in both columns (CAT-1).
     *
     * @throws AssertionError if it is accepted
     */
    @Test
    void cat1TheOldCodeRentHomeIsRejected() {
        assertRejectedBy("expense_category_code", () -> change(SET_CATEGORY, "RENT_HOME"));
        assertRejectedBy("expense_ai_category_code", () -> change(SET_AI_CATEGORY, "RENT_HOME"));
    }

    /**
     * Checks that every source of a category is accepted.
     *
     * @param code the source
     * @throws AssertionError if the expense is not changed
     */
    @ParameterizedTest
    @ValueSource(strings = {"USER", "AI", "PENDING", "DEFAULT"})
    void everyCategorySourceIsAccepted(String code) {
        assertThat(change(SET_CATEGORY_SOURCE, code)).isOne();
    }

    /**
     * Checks that unknown codes of an expense are refused, each by its own constraint.
     *
     * @throws AssertionError if a code is accepted
     */
    @Test
    void unknownExpenseCodesAreRejected() {
        assertRejectedBy("expense_payment_mode_code", () -> change(SET_PAYMENT_MODE, "CHEQUE"));
        assertRejectedBy("expense_category_code", () -> change(SET_CATEGORY, "PETS"));
        assertRejectedBy("expense_ai_category_code", () -> change(SET_AI_CATEGORY, "PETS"));
        assertRejectedBy("expense_category_source_code", () -> change(SET_CATEGORY_SOURCE, "GUESS"));
        assertRejectedBy("expense_repayment_status_code",
                () -> change("UPDATE expense SET repayment_status = ? WHERE id = ?", "LATER"));
    }

    /**
     * Checks that a user can be active or blocked, and nothing else.
     *
     * @throws AssertionError if a known status is refused, or an unknown one is accepted
     */
    @Test
    void userStatusIsActiveOrBlocked() {
        String setStatus = "UPDATE app_user SET status = ? WHERE id = ?";

        assertThat(jdbcTemplate.update(setStatus, "BLOCKED", user)).isOne();
        assertThat(jdbcTemplate.update(setStatus, "ACTIVE", user)).isOne();
        assertRejectedBy("app_user_status_code", () -> jdbcTemplate.update(setStatus, "DELETED", user));
    }

    /**
     * Checks that Google is the only login provider for now.
     *
     * @throws AssertionError if Google is refused, or another provider is accepted
     */
    @Test
    void userIdentityProviderIsGoogle() {
        String addIdentity = "INSERT INTO user_identity (provider, subject, user_id) VALUES (?, ?, ?)";

        assertThat(jdbcTemplate.update(addIdentity, "GOOGLE", UUID.randomUUID().toString(), user)).isOne();
        assertRejectedBy("user_identity_provider_code",
                () -> jdbcTemplate.update(addIdentity, "OTHER", UUID.randomUUID().toString(), user));
    }

    /**
     * Changes one code of the expense of this test, as its owner.
     *
     * @param statement an update with the code and then the expense ID as parameters
     * @param code      the code to write
     * @return the number of rows changed
     * @throws DataAccessException if the database refuses the code
     */
    private int change(String statement, String code) {
        return userTransaction.execute(user, () -> jdbcTemplate.update(statement, code, expense));
    }
}
