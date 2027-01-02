package io.github.rj_4.spendcairn.expense.model;

import io.github.rj_4.spendcairn.reporting.model.DayTotal;
import io.github.rj_4.spendcairn.reporting.model.Totals;
import java.time.LocalDate;
import java.util.List;

/**
 * One page of the list of expenses, as the service gives it.
 *
 * @param from       the first day of the period
 * @param to         the last day of the period
 * @param totals     the totals of all matching expenses, not only of this page (LIST-3)
 * @param expenses   the expenses of this page, in the order of the list
 * @param days       one total for each expense date of this page, newest first, of all matching expenses
 *                   of that date (LIST-5). Empty in an order by amount (LIST-7).
 * @param nextCursor where the next page starts, or null if there is nothing more
 */
public record ExpensePage(LocalDate from, LocalDate to, Totals totals, List<ExpenseDetails> expenses,
        List<DayTotal> days, String nextCursor) {
}
