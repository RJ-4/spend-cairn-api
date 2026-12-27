package io.github.rj_4.spendcairn;

import static io.github.rj_4.spendcairn.TestData.assertRejectedBy;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.common.UserTransaction;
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
 * All amounts are in paise.
 */
@SpringBootTest
class ExpenseMoneyTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UserTransaction userTransaction;

    private TestData data;
    private UUID user;

    /**
     * Creates the user who owns the expenses of a test.
     *
     * @throws DataAccessException if the row cannot be added
     */
    @BeforeEach
    void createUser() {
        data = new TestData(jdbc, userTransaction);
        user = data.createUser();
    }

    /**
     * Removes the rows of this test.
     *
     * @throws DataAccessException if a row cannot be removed
     */
    @AfterEach
    void deleteUsers() {
        data.deleteUsers();
    }

    /**
     * Checks cases 1 to 7 of the acceptance table: what the database calculates as "my expense" and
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
            1,  50000,  50000,      0, none,              50000,      0
            2, 300000, 300000, 200000, PENDING,          100000, 200000
            3, 300000, 300000, 200000, RECEIVED,         100000,      0
            4, 300000, 300000, 200000, NOT_COMING_BACK,  300000,      0
            5, 200000, 180000,      0, none,             180000,      0
            6, 100000,  90000,      0, none,              90000,      0
            7,  60000,      0,      0, none,                  0,      0
            """)
    void mon5MyExpenseAndPendingBackFollowTheAcceptanceTable(int scenario, long bill, long paid,
            long expectedBack, String status, long myExpense, long pendingBack) {
        UUID expense = data.createExpense(user, bill, paid, expectedBack, status);

        Map<String, Object> amounts = userTransaction.execute(user, () -> jdbc.queryForMap(
                "SELECT my_expense_paise, pending_back_paise FROM expense WHERE id = ?", expense));

        assertThat(amounts)
                .containsEntry("my_expense_paise", myExpense)
                .containsEntry("pending_back_paise", pendingBack);
    }

    /**
     * Checks case 8 of the acceptance table: more cannot be paid than the bill.
     *
     * @throws AssertionError if the row is accepted
     */
    @Test
    void mon2PaidMoreThanTheBillIsRejected() {
        assertRejectedBy("expense_paid_within_bill",
                () -> data.createExpense(user, 50_000, 60_000, 0, null));
    }

    /**
     * Checks case 9 of the acceptance table: more cannot be expected back than was paid.
     *
     * @throws AssertionError if the row is accepted
     */
    @Test
    void mon3ExpectedBackMoreThanPaidIsRejected() {
        assertRejectedBy("expense_expected_back_within_paid",
                () -> data.createExpense(user, 200_000, 180_000, 200_000, "PENDING"));
    }

    /**
     * Checks that the smallest and the largest bill, 1 paisa and 10 crore rupees, are accepted.
     *
     * @param bill the bill amount, also paid in full
     * @throws DataAccessException if the row is refused
     */
    @ParameterizedTest
    @CsvSource({"1", "10000000000"})
    void mon8SmallestAndLargestBillAreAccepted(long bill) {
        data.createExpense(user, bill, bill, 0, null);
    }

    /**
     * Checks that a bill of zero, above the limit or below zero is refused.
     *
     * @param bill the bill amount
     * @param paid the amount paid
     * @throws AssertionError if the row is accepted
     */
    @ParameterizedTest
    @CsvSource({"0, 0", "10000000001, 10000000001", "-1, 0"})
    void mon1AndMon8BillOutsideTheRangeIsRejected(long bill, long paid) {
        assertRejectedBy("expense_bill_range", () -> data.createExpense(user, bill, paid, 0, null));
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
                () -> data.createExpense(user, 100, -1, 0, null));
    }

    /**
     * Checks that a negative amount expected back is refused.
     *
     * @throws AssertionError if the row is accepted
     */
    @Test
    void mon3NegativeAmountExpectedBackIsRejected() {
        assertRejectedBy("expense_expected_back_within_paid",
                () -> data.createExpense(user, 100, 100, -1, null));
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
    void mon4StatusExistsOnlyWithAnAmountExpectedBack(long expectedBack, String status) {
        assertRejectedBy("expense_status_only_with_expected_back",
                () -> data.createExpense(user, 100, 100, expectedBack, status));
    }
}
