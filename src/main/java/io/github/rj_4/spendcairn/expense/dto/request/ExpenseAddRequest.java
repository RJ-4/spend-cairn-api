package io.github.rj_4.spendcairn.expense.dto.request;

/**
 * An expense as a caller sent it, not checked yet. Every field takes any JSON value, because a field
 * typed as text would also accept a number, and an amount must be text (design section 4). A field
 * that was not sent, or sent as {@code null}, is null.
 *
 * @param id                 the ID that the app made
 * @param date               the expense date
 * @param description        what the money was for
 * @param notes              further text
 * @param paymentMode        how it was paid
 * @param billAmount         the amount of the bill
 * @param paidAmount         the amount paid
 * @param expectedBackAmount the amount expected back
 * @param repaymentStatus    where that amount stands
 * @param category           the category
 * @param collectionIds      the IDs of the collections that the expense is in, as an array. Optional.
 */
public record ExpenseAddRequest(Object id, Object date, Object description, Object notes, Object paymentMode,
        Object billAmount, Object paidAmount, Object expectedBackAmount, Object repaymentStatus, Object category, Object collectionIds) {
}
