package io.github.rj_4.spendcairn.reporting.model;

import java.math.BigDecimal;

/**
 * One category of the breakdown in one view (ANA-1).
 *
 * @param category   the code of the category
 * @param amount     the sum of its expenses, in rupees
 * @param percentage its share of the view's total, with 1 decimal
 */
public record CategoryShare(String category, BigDecimal amount, BigDecimal percentage) {
}
