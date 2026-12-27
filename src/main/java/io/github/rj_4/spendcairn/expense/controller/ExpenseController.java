package io.github.rj_4.spendcairn.expense.controller;

import io.github.rj_4.spendcairn.expense.model.AddedExpense;
import io.github.rj_4.spendcairn.expense.model.Category;
import io.github.rj_4.spendcairn.expense.model.ExpenseDetails;
import io.github.rj_4.spendcairn.expense.model.ExpenseForm;
import io.github.rj_4.spendcairn.expense.model.PaymentMode;
import io.github.rj_4.spendcairn.expense.model.RepaymentStatus;
import io.github.rj_4.spendcairn.expense.service.ExpenseService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The endpoints of the expenses (design section 4). */
@RestController
@RequestMapping("/api/v1/expenses")
class ExpenseController {

    private final ExpenseService expenseService;

    /**
     * Creates the controller.
     *
     * @param expenseService holds the rules of expenses
     *
     * Throws no exceptions.
     */
    ExpenseController(ExpenseService expenseService) {
        this.expenseService = expenseService;
    }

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
     */
    record ExpenseResponse(UUID id, LocalDate date, String description, String notes, PaymentMode paymentMode,
            String billAmount, String paidAmount, String expectedBackAmount, RepaymentStatus repaymentStatus,
            String myExpenseAmount, String pendingBackAmount, Category category, int version) {
    }

    /**
     * {@code POST /api/v1/expenses}: adds an expense of the user of the session.
     *
     * @param userId the user of the session
     * @param form   the expense
     * @return the stored expense, with 201 if this request stored it and 200 if it repeated an earlier
     *         one (EXP-10)
     * @throws io.github.rj_4.spendcairn.common.ApiException as {@link ExpenseService#add} says
     * @throws org.springframework.dao.DataAccessException   if the database cannot be read or written
     */
    @PostMapping
    ResponseEntity<ExpenseResponse> add(@AuthenticationPrincipal UUID userId, @RequestBody ExpenseForm form) {
        AddedExpense added = expenseService.add(userId, form);
        HttpStatus status = added.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(response(added.expense()));
    }

    /**
     * Turns a stored expense into its answer.
     *
     * @param expense the expense
     * @return the answer
     * @throws ArithmeticException if an amount has more than 2 decimals, which the database refuses
     */
    private static ExpenseResponse response(ExpenseDetails expense) {
        return new ExpenseResponse(expense.id(), expense.date(), expense.description(), expense.notes(),
                expense.paymentMode(), text(expense.billAmount()), text(expense.paidAmount()),
                text(expense.expectedBackAmount()), expense.repaymentStatus(), text(expense.myExpenseAmount()),
                text(expense.pendingBackAmount()), expense.category(), expense.version());
    }

    /**
     * Writes an amount as text with exactly 2 decimals. It never rounds.
     *
     * @param amount the amount
     * @return the text, such as {@code 500.00}
     * @throws ArithmeticException if the amount has more than 2 decimals
     */
    private static String text(BigDecimal amount) {
        return amount.setScale(2).toPlainString();
    }
}
