package io.github.rj_4.spendcairn.expense.dto.response;

import java.time.LocalDate;

/**
 * The total of one day of the list (LIST-5). The amount is text with 2 decimals.
 *
 * @param date            the expense date
 * @param myExpenseAmount the user's own expense of that day (MON-5), also of the expenses on other pages
 */
public record DayTotalResponse(LocalDate date, String myExpenseAmount) {
}
