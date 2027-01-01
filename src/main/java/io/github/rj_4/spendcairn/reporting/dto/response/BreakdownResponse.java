package io.github.rj_4.spendcairn.reporting.dto.response;

import java.time.LocalDate;

/**
 * The answer of the breakdown.
 *
 * @param from        the first day of the period
 * @param to          the last day of the period
 * @param hasExpenses false only if the user has no expense in the period
 * @param myExpenses  the view "My expenses" (ANA-6)
 * @param totalPaid   the view "Total paid"
 */
public record BreakdownResponse(LocalDate from, LocalDate to, boolean hasExpenses, BreakdownViewResponse myExpenses,
        BreakdownViewResponse totalPaid) {
}
