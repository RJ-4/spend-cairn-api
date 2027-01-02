package io.github.rj_4.spendcairn.expense.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.rj_4.spendcairn.expense.dto.response.ExpenseResponse;
import io.github.rj_4.spendcairn.expense.dto.response.TotalsResponse;
import io.github.rj_4.spendcairn.expense.enums.Category;
import io.github.rj_4.spendcairn.expense.enums.PaymentMode;
import io.github.rj_4.spendcairn.expense.enums.RepaymentStatus;
import io.github.rj_4.spendcairn.expense.model.ExpenseDetails;
import io.github.rj_4.spendcairn.reporting.model.Totals;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** How {@link ExpenseResponseMapper} writes amounts. */
class ExpenseResponseMapperTest {

    private final ExpenseResponseMapper expenseResponseMapper = new ExpenseResponseMapperImpl();

    /**
     * Every amount of an expense has 2 decimals and is in its own field.
     *
     * Throws no exceptions.
     */
    @Test
    void expenseAmountsKeepTwoDecimalsInTheirOwnFields() {
        ExpenseResponse response = expenseResponseMapper.response(expense(new BigDecimal("500")));

        assertEquals("500.00", response.billAmount());
        assertEquals("400.50", response.paidAmount());
        assertEquals("300.25", response.expectedBackAmount());
        assertEquals("100.00", response.myExpenseAmount());
        assertEquals("200.00", response.pendingBackAmount());
    }

    /**
     * Every total has 2 decimals and is in its own field.
     *
     * Throws no exceptions.
     */
    @Test
    void totalsKeepTwoDecimalsInTheirOwnFields() {
        TotalsResponse response = expenseResponseMapper.totals(
                new Totals(new BigDecimal("500"), new BigDecimal("600.5"), new BigDecimal("0")));

        assertEquals("500.00", response.myExpenseAmount());
        assertEquals("600.50", response.totalPaidAmount());
        assertEquals("0.00", response.pendingBackAmount());
    }

    /**
     * An amount with a third decimal fails, and is not rounded.
     *
     * Throws no exceptions.
     */
    @Test
    void thirdDecimalFails() {
        ExpenseDetails expense = expense(new BigDecimal("500.005"));

        assertThrows(ArithmeticException.class, () -> expenseResponseMapper.response(expense));
    }

    /**
     * Makes an expense whose amounts all differ.
     *
     * @param billAmount the amount of the bill
     * @return the expense
     *
     * Throws no exceptions.
     */
    private static ExpenseDetails expense(BigDecimal billAmount) {
        return new ExpenseDetails(UUID.randomUUID(), LocalDate.of(2026, 1, 1), "Made-up dinner", null,
                PaymentMode.values()[0], billAmount, new BigDecimal("400.5"), new BigDecimal("300.25"),
                RepaymentStatus.values()[0], new BigDecimal("100"), new BigDecimal("200.0"), Category.OTHER, 0, List.of());
    }
}
