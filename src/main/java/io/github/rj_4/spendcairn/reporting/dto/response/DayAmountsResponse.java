package io.github.rj_4.spendcairn.reporting.dto.response;

import java.time.LocalDate;

/**
 * One day of the trend.
 *
 * @param date            the day
 * @param myExpenseAmount the amount of "My expenses", such as {@code 500.00}
 * @param totalPaidAmount the amount of "Total paid"
 */
public record DayAmountsResponse(LocalDate date, String myExpenseAmount, String totalPaidAmount) {
}
