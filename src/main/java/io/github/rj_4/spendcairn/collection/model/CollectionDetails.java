package io.github.rj_4.spendcairn.collection.model;

import io.github.rj_4.spendcairn.reporting.model.CategoryAmount;
import io.github.rj_4.spendcairn.reporting.model.Totals;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * One collection with what it holds (COL-10).
 *
 * @param id           its ID
 * @param name         its name
 * @param expenseCount how many expenses it has
 * @param firstDate    the date of the earliest one, or null without expenses
 * @param lastDate     the date of the latest one, or null without expenses
 * @param totals       the three totals
 * @param categories   the own expense of each category, largest first
 */
public record CollectionDetails(UUID id, String name, long expenseCount, LocalDate firstDate, LocalDate lastDate,
        Totals totals, List<CategoryAmount> categories) {
}
