package io.github.rj_4.spendcairn.reporting.model;

/**
 * The totals of the expenses of one category.
 *
 * @param category the code of the category
 * @param totals   what its expenses add up to
 */
public record CategoryTotals(String category, Totals totals) {
}
