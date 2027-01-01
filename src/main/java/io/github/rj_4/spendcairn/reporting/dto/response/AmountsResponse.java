package io.github.rj_4.spendcairn.reporting.dto.response;

/**
 * A total in both views in an answer.
 *
 * @param myExpenseAmount the amount of "My expenses", such as {@code 500.00}
 * @param totalPaidAmount the amount of "Total paid"
 */
public record AmountsResponse(String myExpenseAmount, String totalPaidAmount) {
}
