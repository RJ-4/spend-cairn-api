package io.github.rj_4.spendcairn.reporting.model;

import java.math.BigDecimal;

/**
 * The totals of a set of expenses, in rupees. Each is 0 if there are no expenses.
 *
 * @param myExpenseAmount   the sum of the user's own expense (MON-5)
 * @param totalPaidAmount   the sum of the amounts paid (MON-6)
 * @param pendingBackAmount the sum of the amounts still to come back (MON-6)
 */
public record Totals(BigDecimal myExpenseAmount, BigDecimal totalPaidAmount, BigDecimal pendingBackAmount) {
}
