package io.github.rj_4.spendcairn.reporting.model;

import java.math.BigDecimal;

/**
 * The amount of one category in one view, in rupees (HOME-4).
 *
 * @param category the code of the category
 * @param amount   the sum of its expenses, in the view of the list that holds this entry
 */
public record CategoryAmount(String category, BigDecimal amount) {
}
