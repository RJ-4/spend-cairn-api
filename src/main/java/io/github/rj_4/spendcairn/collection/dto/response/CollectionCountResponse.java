package io.github.rj_4.spendcairn.collection.dto.response;

/**
 * What a collection holds after an expense was put in or taken out.
 *
 * @param expenseCount    how many expenses it has
 * @param myExpenseAmount the sum of their own expense, as text with 2 decimals
 */
public record CollectionCountResponse(long expenseCount, String myExpenseAmount) {
}
