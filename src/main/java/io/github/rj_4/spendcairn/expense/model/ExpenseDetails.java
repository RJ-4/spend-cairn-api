package io.github.rj_4.spendcairn.expense.model;

import io.github.rj_4.spendcairn.collection.model.NamedCollection;
import io.github.rj_4.spendcairn.expense.enums.Category;
import io.github.rj_4.spendcairn.expense.enums.PaymentMode;
import io.github.rj_4.spendcairn.expense.enums.RepaymentStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A stored expense, as the service gives it.
 *
 * @param id                 the ID of the expense
 * @param date               the expense date
 * @param description        what the money was for
 * @param notes              further text, or null
 * @param paymentMode        how it was paid
 * @param billAmount         the amount of the bill
 * @param paidAmount         the amount paid
 * @param expectedBackAmount the amount expected back
 * @param repaymentStatus    where that amount stands, or null if it is 0
 * @param myExpenseAmount    the user's own expense, as the database worked it out (MON-5)
 * @param pendingBackAmount  the amount still to come back, as the database worked it out (MON-6)
 * @param category           the category
 * @param version            counts the edits, so that an outdated one can be refused
 * @param collections         the collections that it is in, by name
 */
public record ExpenseDetails(UUID id, LocalDate date, String description, String notes, PaymentMode paymentMode,
        BigDecimal billAmount, BigDecimal paidAmount, BigDecimal expectedBackAmount, RepaymentStatus repaymentStatus,
        BigDecimal myExpenseAmount, BigDecimal pendingBackAmount, Category category, int version, List<NamedCollection> collections) {
}
