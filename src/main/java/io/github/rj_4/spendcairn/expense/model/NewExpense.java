package io.github.rj_4.spendcairn.expense.model;

import io.github.rj_4.spendcairn.expense.enums.Category;
import io.github.rj_4.spendcairn.expense.enums.PaymentMode;
import io.github.rj_4.spendcairn.expense.enums.RepaymentStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/**
 * The values of an expense to store, of a new one or of one after an edit: checked, with the defaults
 * filled in and the text trimmed.
 *
 * @param id                 the ID that the app made
 * @param date               the expense date
 * @param description        what the money was for, 1 to 200 characters
 * @param notes              further text, or null
 * @param paymentMode        how it was paid
 * @param billAmount         the amount of the bill
 * @param paidAmount         the amount paid
 * @param expectedBackAmount the amount expected back
 * @param repaymentStatus    where that amount stands, or null if it is 0
 * @param category           the category that was sent, or null if none was, and the stored one then stays
 * @param collectionIds      the collections that it is to be in, or null if none were sent
 */
public record NewExpense(UUID id, LocalDate date, String description, String notes, PaymentMode paymentMode,
        BigDecimal billAmount, BigDecimal paidAmount, BigDecimal expectedBackAmount, RepaymentStatus repaymentStatus,
        Category category, Set<UUID> collectionIds) {
}
