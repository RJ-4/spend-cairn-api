package io.github.rj_4.spendcairn.expense.dto.response;

import io.github.rj_4.spendcairn.expense.enums.Category;
import io.github.rj_4.spendcairn.expense.enums.PaymentMode;
import io.github.rj_4.spendcairn.expense.enums.RepaymentStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * One expense in an answer. Amounts are text with 2 decimals.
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
 * @param myExpenseAmount    the user's own expense
 * @param pendingBackAmount  the amount still to come back
 * @param category           the category
 * @param version            counts the edits
 * @param collections         the collections that it is in, by name
 */
public record ExpenseResponse(UUID id, LocalDate date, String description, String notes, PaymentMode paymentMode,
        String billAmount, String paidAmount, String expectedBackAmount, RepaymentStatus repaymentStatus,
        String myExpenseAmount, String pendingBackAmount, Category category, int version, List<ExpenseCollectionResponse> collections) {
}
