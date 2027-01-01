package io.github.rj_4.spendcairn.reporting.model;

import java.math.BigDecimal;

/**
 * A total in both views (ANA-6), in rupees.
 *
 * @param myExpenseAmount the sum of the user's own expense (MON-5)
 * @param totalPaidAmount the sum of the amounts paid (MON-6)
 */
public record ViewAmounts(BigDecimal myExpenseAmount, BigDecimal totalPaidAmount) {
}
