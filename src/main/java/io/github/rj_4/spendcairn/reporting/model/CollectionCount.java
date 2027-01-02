package io.github.rj_4.spendcairn.reporting.model;

import java.math.BigDecimal;

/**
 * What the expenses of a collection come to.
 *
 * @param expenseCount    how many expenses it has
 * @param myExpenseAmount the sum of their own expense, 0 without any
 */
public record CollectionCount(long expenseCount, BigDecimal myExpenseAmount) {
}
