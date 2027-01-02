package io.github.rj_4.spendcairn.reporting.model;

import java.time.LocalDate;
import java.util.List;

/**
 * What one collection holds, of all dates (COL-10).
 *
 * @param expenseCount how many expenses it has
 * @param firstDate    the date of the earliest one, or null without expenses
 * @param lastDate     the date of the latest one, or null without expenses
 * @param totals       the three totals, 0 without expenses
 * @param categories   the own expense of each category, largest first, without those of 0
 */
public record CollectionSummary(long expenseCount, LocalDate firstDate, LocalDate lastDate, Totals totals,
        List<CategoryAmount> categories) {
}
