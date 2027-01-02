package io.github.rj_4.spendcairn.expense.dto.response;

import java.time.LocalDate;
import java.util.List;

/**
 * One page of the list.
 *
 * @param from       the first day of the period
 * @param to         the last day of the period
 * @param totals     the totals of all matching expenses, not only of this page (LIST-3)
 * @param expenses   the expenses of this page
 * @param days       one total for each expense date of this page, newest first, of all matching expenses
 *                   of that date (LIST-5). Empty in an order by amount (LIST-7).
 * @param nextCursor what to send for the next page, or null if there is nothing more
 */
public record ExpenseListResponse(LocalDate from, LocalDate to, TotalsResponse totals, List<ExpenseResponse> expenses,
        List<DayTotalResponse> days, String nextCursor) {
}
