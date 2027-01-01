package io.github.rj_4.spendcairn.reporting.model;

import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * What was spent in one month, in rupees, in both views (ANA-6).
 *
 * @param month           the month
 * @param myExpenseAmount the sum of the user's own expense of that month (MON-5)
 * @param totalPaidAmount the sum of the amounts paid in it (MON-6)
 */
public record MonthAmounts(YearMonth month, BigDecimal myExpenseAmount, BigDecimal totalPaidAmount) {
}
