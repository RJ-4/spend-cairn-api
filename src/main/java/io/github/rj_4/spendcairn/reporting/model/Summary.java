package io.github.rj_4.spendcairn.reporting.model;

import java.time.LocalDate;
import java.util.List;

/**
 * What the home screen shows of a period.
 *
 * @param from                  the first day of the period
 * @param to                    the last day of the period
 * @param hasExpenses           false only if the user has no expense in the period (HOME-6)
 * @param totals                the totals of all expenses of the period
 * @param myExpenseCategories   the own expense of each category, largest first, without those of 0
 * @param totalPaidCategories   the amount paid in each category, largest first, without those of 0
 */
public record Summary(LocalDate from, LocalDate to, boolean hasExpenses, Totals totals,
        List<CategoryAmount> myExpenseCategories, List<CategoryAmount> totalPaidCategories) {
}
