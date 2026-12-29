package io.github.rj_4.spendcairn;

import static io.github.rj_4.spendcairn.TestData.assertRejectedBy;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.common.UserTransaction;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The money rules that the database enforces and calculates (specification sections 3.1 and 3.2).
 * All amounts are in rupees.
 */
@SpringBootTest
class ExpenseMoneyTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    private TestData testData;
    private UUID user;

    /**
     * Creates the user who owns the expenses of a test.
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
     * Checks cases 1 to 8 of the acceptance table: what the database calculates as "my expense" and
     * "pending back".
     *
     * @param scenario     the number of the case in the specification
     * @param bill         the bill amount
     * @param paid         the amount paid
     * @param expectedBack the amount expected back
     * @param status       the repayment status, or null for none
     * @param myExpense    the expected "my expense"
     * @param pendingBack  the expected "pending back"
     * @throws AssertionError if a calculated amount differs
     */
    @ParameterizedTest(name = "case {0}")
    @CsvSource(nullValues = "none", textBlock = """
            1,  500,  500,    0, none,             500,    0
            2, 3000, 3000, 2000, PENDING,         1000, 2000
            3, 3000, 3000, 2000, RECEIVED,        1000,    0
            4, 3000, 3000, 2000, NOT_COMING_BACK, 3000,    0
            5, 2000, 1800,    0, none,            1800,    0
            6, 1000,  900,    0, none,             900,    0
            7,  600,    0,    0, none,               0,    0
            8,  500,  600,    0, none,             600,    0
            """)
    void mon5MyExpenseAndPendingBackFollowTheAcceptanceTable(int scenario, String bill, String paid,
            String expectedBack, String status, BigDecimal myExpense, BigDecimal pendingBack) {
        UUID expense = testData.createExpense(user, bill, paid, expectedBack, status);

        assertCalculated(expense, myExpense, pendingBack);
    }

    /**
     * Checks that amounts with paise are kept and calculated exactly.
     *
     * @throws AssertionError if a calculated amount differs
     */
    @Test
    void mon8AmountsWithPaiseAreCalculatedExactly() {
        UUID expense = testData.createExpense(user, "1234.56", "1234.56", "0.01", "PENDING");

        assertCalculated(expense, new BigDecimal("1234.55"), new BigDecimal("0.01"));
    }

    /**
     * Checks that a third decimal is refused, and not rounded away.
     *
     * @param bill         the bill amount
     * @param paid         the amount paid
     * @param expectedBack the amount expected back
     * @param status       the repayment status, or null for none
     * @throws AssertionError if the row is accepted
     */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {
            "10.005, 10, 0, none",
            "10, 9.999, 0, none",
            "10, 10, 0.001, PENDING"})
    void mon8MoreThanTwoDecimalsAreRejected(String bill, String paid, String expectedBack, String status) {
        assertRejectedBy("expense_amounts_two_decimals",
                () -> testData.createExpense(user, bill, paid, expectedBack, status));
    }

    /**
     * Checks that the amount paid may be the largest amount, whatever the bill is.
     *
     * @throws AssertionError if a calculated amount differs
     */
    @Test
    void mon2AndMon8TheLargestAmountPaidIsAccepted() {
        UUID expense = testData.createExpense(user, "500", "100000000", "0", null);

        assertCalculated(expense, new BigDecimal("100000000"), BigDecimal.ZERO);
    }

    /**
     * Checks that an amount paid above the largest amount is refused.
     *
     * @throws AssertionError if the row is accepted
     */
    @Test
    void mon2AndMon8PaidAboveTheLargestAmountIsRejected() {
        assertRejectedBy("expense_paid_range",
                () -> testData.createExpense(user, "500", "100000000.01", "0", null));
    }

    /**
     * Checks case 9 of the acceptance table: more cannot be expected back than was paid.
     *
     * @throws AssertionError if the row is accepted
     */
    @Test
    void mon3ExpectedBackMoreThanPaidIsRejected() {
        assertRejectedBy("expense_expected_back_within_paid",
                () -> testData.createExpense(user, "2000", "1800", "2000", "PENDING"));
    }

    /**
     * Checks that the smallest and the largest bill, 1 paisa and 10 crore rupees, are accepted, and
     * that zeros after the second decimal do not count.
     *
     * @param bill the bill amount, also paid in full
     * @throws DataAccessException if the row is refused
     */
    @ParameterizedTest
    @CsvSource({"0.01", "100000000", "500.000"})
    void mon8SmallestAndLargestBillAreAccepted(String bill) {
        testData.createExpense(user, bill, bill, "0", null);
    }

    /**
     * Checks that a bill of zero, above the limit or below zero is refused.
     *
     * @param bill the bill amount
     * @param paid the amount paid
     * @throws AssertionError if the row is accepted
     */
    @ParameterizedTest
    @CsvSource({"0, 0", "100000000.01, 100000000.01", "-1, 0"})
    void mon1AndMon8BillOutsideTheRangeIsRejected(String bill, String paid) {
        assertRejectedBy("expense_bill_range", () -> testData.createExpense(user, bill, paid, "0", null));
    }

    /**
     * Checks that a negative amount paid is refused. It also breaks the rule for the amount expected
     * back, which then cannot be between zero and the amount paid. PostgreSQL checks constraints in
     * the order of their names, so that one is reported.
     *
     * @throws AssertionError if the row is accepted
     */
    @Test
    void mon2NegativeAmountPaidIsRejected() {
        assertRejectedBy("expense_expected_back_within_paid",
                () -> testData.createExpense(user, "100", "-1", "0", null));
    }

    /**
     * Checks that a negative amount expected back is refused.
     *
     * @throws AssertionError if the row is accepted
     */
    @Test
    void mon3NegativeAmountExpectedBackIsRejected() {
        assertRejectedBy("expense_expected_back_within_paid",
                () -> testData.createExpense(user, "100", "100", "-1", null));
    }

    /**
     * Checks that a repayment status exists exactly when something is expected back.
     *
     * @param expectedBack the amount expected back
     * @param status       the repayment status, or null for none
     * @throws AssertionError if the row is accepted
     */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {
            "0, PENDING",
            "0, RECEIVED",
            "0, NOT_COMING_BACK",
            "50, none"})
    void mon4StatusExistsOnlyWithAnAmountExpectedBack(String expectedBack, String status) {
        assertRejectedBy("expense_status_only_with_expected_back",
                () -> testData.createExpense(user, "100", "100", expectedBack, status));
    }

    /**
     * Checks the two amounts that the database calculates for an expense. They are compared by value,
     * so that 500 and 500.00 are the same.
     *
     * @param expense     the ID of the expense
     * @param myExpense   the expected "my expense"
     * @param pendingBack the expected "pending back"
     * @throws AssertionError if a calculated amount differs
     */
    private void assertCalculated(UUID expense, BigDecimal myExpense, BigDecimal pendingBack) {
        Map<String, Object> amounts = userTransaction.execute(user, () -> jdbcTemplate.queryForMap(
                "SELECT my_expense_amount, pending_back_amount FROM expense WHERE id = ?", expense));

        assertThat((BigDecimal) amounts.get("my_expense_amount")).isEqualByComparingTo(myExpense);
        assertThat((BigDecimal) amounts.get("pending_back_amount")).isEqualByComparingTo(pendingBack);
    }
}
