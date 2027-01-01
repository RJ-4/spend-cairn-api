package io.github.rj_4.spendcairn.reporting.model;

import java.time.LocalDate;

/**
 * What the breakdown shows of a period (ANA-1), in both views (ANA-6).
 *
 * @param from        the first day of the period
 * @param to          the last day of the period
 * @param hasExpenses false only if the user has no expense in the period
 * @param myExpenses  the view "My expenses"
 * @param totalPaid   the view "Total paid"
 */
public record Breakdown(LocalDate from, LocalDate to, boolean hasExpenses, BreakdownView myExpenses,
        BreakdownView totalPaid) {
}
