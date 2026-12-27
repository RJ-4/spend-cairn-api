package io.github.rj_4.spendcairn.expense.service;

import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.expense.model.AddedExpense;
import io.github.rj_4.spendcairn.expense.model.Category;
import io.github.rj_4.spendcairn.expense.model.CategorySource;
import io.github.rj_4.spendcairn.expense.model.Expense;
import io.github.rj_4.spendcairn.expense.model.ExpenseDetails;
import io.github.rj_4.spendcairn.expense.model.ExpenseForm;
import io.github.rj_4.spendcairn.expense.model.NewExpense;
import io.github.rj_4.spendcairn.expense.repository.ExpenseRepository;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The rules of the expenses. Every access to the database runs in {@link UserTransaction} and also
 * names the user (SEC-1), so no method here is {@code @Transactional}.
 */
@Service
public class ExpenseService {

    private final ExpenseFormReader expenseFormReader;
    private final ExpenseRepository expenseRepository;
    private final UserTransaction userTransaction;

    /**
     * Creates the service.
     *
     * @param expenseFormReader checks what a caller sent
     * @param expenseRepository reads and writes the expenses
     * @param userTransaction   runs the database work for one user
     *
     * Throws no exceptions.
     */
    ExpenseService(ExpenseFormReader expenseFormReader, ExpenseRepository expenseRepository,
            UserTransaction userTransaction) {
        this.expenseFormReader = expenseFormReader;
        this.expenseRepository = expenseRepository;
        this.userTransaction = userTransaction;
    }

    /**
     * Adds an expense of a user. A repeated request, one with the ID of a stored expense of the user and
     * the same values, changes nothing and gives that expense (EXP-10). Two such requests at the same
     * moment store one expense.
     *
     * @param userId the user of the session
     * @param form   what the caller sent
     * @return the stored expense, and whether this call stored it
     * @throws ApiException 400 {@code INVALID_EXPENSE} as {@link ExpenseFormReader#read} says, and 409
     *                      {@code EXPENSE_ID_CONFLICT} if the ID belongs to an expense with other
     *                      values, or to another user's
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read or
     *                                                              written
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public AddedExpense add(UUID userId, ExpenseForm form) {
        NewExpense expense = expenseFormReader.read(form);
        return userTransaction.execute(userId, () -> insertOrFindSame(userId, expense));
    }

    /**
     * Inserts an expense, or finds the same one stored already. It runs in the user's transaction.
     *
     * @param userId  the user of the session
     * @param expense the checked expense
     * @return the stored expense, and whether it was inserted now
     * @throws ApiException 409 {@code EXPENSE_ID_CONFLICT} as {@link #add} says
     * @throws org.springframework.dao.DataAccessException if the database cannot be read or written
     */
    private AddedExpense insertOrFindSame(UUID userId, NewExpense expense) {
        boolean chosen = expense.category() != null;
        boolean created = expenseRepository.insertIfAbsent(
                expense.id(), userId, expense.date(), expense.description(), expense.notes(),
                expense.paymentMode().name(), expense.billAmount(), expense.paidAmount(), expense.expectedBackAmount(),
                expense.repaymentStatus() == null ? null : expense.repaymentStatus().name(),
                (chosen ? expense.category() : Category.OTHER).name(),
                (chosen ? CategorySource.USER : CategorySource.DEFAULT).name()) == 1;
        // Read again, also after an insert, because the database works out some amounts (MON-5). Another
        // user's expense is not found, and is answered as other values are, so that nothing shows.
        Expense stored = expenseRepository.findByIdAndUserId(expense.id(), userId)
                .orElseThrow(ExpenseService::idConflict);
        if (!created && !isSame(expense, stored)) {
            throw idConflict();
        }
        return new AddedExpense(created, details(stored));
    }

    /**
     * Tells whether a request asks for the expense that is stored. Amounts are compared by value. A
     * request without a category matches any category that the user did not choose, because a later
     * step may have filled one in.
     *
     * @param expense the checked request
     * @param stored  the stored expense with the same ID
     * @return true if every value is the same
     *
     * Throws no exceptions.
     */
    private static boolean isSame(NewExpense expense, Expense stored) {
        boolean sameCategory = expense.category() == null
                ? stored.getCategorySource() != CategorySource.USER
                : stored.getCategorySource() == CategorySource.USER && stored.getCategory() == expense.category();
        return sameCategory
                && expense.date().equals(stored.getExpenseDate())
                && expense.description().equals(stored.getDescription())
                && Objects.equals(expense.notes(), stored.getNotes())
                && expense.paymentMode() == stored.getPaymentMode()
                && expense.billAmount().compareTo(stored.getBillAmount()) == 0
                && expense.paidAmount().compareTo(stored.getPaidAmount()) == 0
                && expense.expectedBackAmount().compareTo(stored.getExpectedBackAmount()) == 0
                && expense.repaymentStatus() == stored.getRepaymentStatus();
    }

    /**
     * Makes the refusal of an ID that is taken.
     *
     * @return the refusal, the same whoever holds the ID
     *
     * Throws no exceptions.
     */
    private static ApiException idConflict() {
        return new ApiException(HttpStatus.CONFLICT, "EXPENSE_ID_CONFLICT",
                "This ID is already used for another expense.");
    }

    /**
     * Copies a stored expense into what the service gives.
     *
     * @param expense the row
     * @return its values
     *
     * Throws no exceptions.
     */
    private static ExpenseDetails details(Expense expense) {
        return new ExpenseDetails(expense.getId(), expense.getExpenseDate(), expense.getDescription(),
                expense.getNotes(), expense.getPaymentMode(), expense.getBillAmount(), expense.getPaidAmount(),
                expense.getExpectedBackAmount(), expense.getRepaymentStatus(), expense.getMyExpenseAmount(),
                expense.getPendingBackAmount(), expense.getCategory(), expense.getVersion());
    }
}
