package io.github.rj_4.spendcairn.reporting.dto.response;

import java.time.LocalDate;
import java.util.List;

/**
 * The answer of the home summary.
 *
 * @param from                the first day of the period
 * @param to                  the last day of the period
 * @param hasExpenses         false only if the user has no expense in the period (HOME-6)
 * @param totals              the totals of all expenses of the period (HOME-2)
 * @param myExpenseCategories the own expense of each category, largest first, without those of 0 (HOME-4)
 * @param totalPaidCategories the amount paid in each category, largest first, without those of 0 (HOME-3)
 */
public record SummaryResponse(LocalDate from, LocalDate to, boolean hasExpenses, SummaryTotalsResponse totals,
        List<CategoryAmountResponse> myExpenseCategories, List<CategoryAmountResponse> totalPaidCategories) {
}
