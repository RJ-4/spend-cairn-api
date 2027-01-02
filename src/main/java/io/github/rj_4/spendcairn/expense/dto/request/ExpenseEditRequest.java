package io.github.rj_4.spendcairn.expense.dto.request;

/**
 * An edit of an expense as a caller sent it, not checked yet. Only the changed fields are sent, so a
 * field that was not sent, or sent as {@code null}, is null and keeps its stored value. Every field takes
 * any JSON value, as in {@link ExpenseAddRequest}. It has no ID, because an ID cannot be changed.
 *
 * @param version            the version of the expense that the edit started from (EXP-7)
 * @param date               the expense date
 * @param description        what the money was for
 * @param notes              further text, blank to remove it
 * @param paymentMode        how it was paid
 * @param billAmount         the amount of the bill
 * @param paidAmount         the amount paid
 * @param expectedBackAmount the amount expected back
 * @param repaymentStatus    where that amount stands
 * @param category           the category
 * @param collectionIds      the IDs of the collections that the expense is in afterwards, as an array.
 *                           If not sent, they stay as they are.
 */
public record ExpenseEditRequest(Object version, Object date, Object description, Object notes, Object paymentMode,
        Object billAmount, Object paidAmount, Object expectedBackAmount, Object repaymentStatus, Object category, Object collectionIds) {
}
