package io.github.rj_4.spendcairn.reporting.dto.response;

/**
 * The totals of the home summary, with the names that the totals of the list have. Amounts are text
 * with 2 decimals.
 *
 * @param myExpenseAmount   the user's own expense (MON-5)
 * @param totalPaidAmount   the sum of the amounts paid (MON-6)
 * @param pendingBackAmount the amount still to come back (MON-6)
 */
public record SummaryTotalsResponse(String myExpenseAmount, String totalPaidAmount, String pendingBackAmount) {
}
