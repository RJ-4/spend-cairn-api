package io.github.rj_4.spendcairn.expense.model;

/**
 * What adding an expense led to.
 *
 * @param created true if this request stored the expense, false if an earlier one had (EXP-10)
 * @param expense the stored expense
 */
public record AddedExpense(boolean created, ExpenseDetails expense) {
}
