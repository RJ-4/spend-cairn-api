package io.github.rj_4.spendcairn.reporting.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * What was spent on one day, in rupees, in both views (ANA-6).
 *
 * @param date            the expense date
 * @param myExpenseAmount the sum of the user's own expense of that day (MON-5)
 * @param totalPaidAmount the sum of the amounts paid on it (MON-6)
 */
public record DayAmounts(LocalDate date, BigDecimal myExpenseAmount, BigDecimal totalPaidAmount) {
}
