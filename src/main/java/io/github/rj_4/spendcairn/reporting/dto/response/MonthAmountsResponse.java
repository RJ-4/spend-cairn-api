package io.github.rj_4.spendcairn.reporting.dto.response;

/**
 * One month of the trend.
 *
 * @param month           the month as {@code yyyy-MM}
 * @param myExpenseAmount the amount of "My expenses", such as {@code 500.00}
 * @param totalPaidAmount the amount of "Total paid"
 */
public record MonthAmountsResponse(String month, String myExpenseAmount, String totalPaidAmount) {
}
