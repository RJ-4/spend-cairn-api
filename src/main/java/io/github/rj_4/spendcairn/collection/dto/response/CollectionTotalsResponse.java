package io.github.rj_4.spendcairn.collection.dto.response;

/**
 * The totals of a collection, as text with 2 decimals.
 *
 * @param myExpenseAmount   the sum of the own expense
 * @param totalPaidAmount   the sum paid
 * @param pendingBackAmount the sum still expected back
 */
public record CollectionTotalsResponse(String myExpenseAmount, String totalPaidAmount, String pendingBackAmount) {
}
