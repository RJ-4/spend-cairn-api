package io.github.rj_4.spendcairn.reporting.model;

import java.time.LocalDate;

/**
 * The expenses of one category in a collection.
 *
 * @param category     the code of the category
 * @param expenseCount how many expenses it has
 * @param firstDate    the date of the earliest one
 * @param lastDate     the date of the latest one
 * @param totals       their totals
 */
public record CollectionCategoryTotals(String category, long expenseCount, LocalDate firstDate, LocalDate lastDate,
        Totals totals) {
}
