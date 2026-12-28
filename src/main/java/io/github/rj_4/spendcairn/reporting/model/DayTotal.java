package io.github.rj_4.spendcairn.reporting.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The total of one day, in rupees (LIST-5).
 *
 * @param date            the expense date
 * @param myExpenseAmount the sum of the user's own expense of that day (MON-5)
 */
public record DayTotal(LocalDate date, BigDecimal myExpenseAmount) {
}
