package io.github.rj_4.spendcairn.expense.service;

import io.github.rj_4.spendcairn.collection.model.NamedCollection;
import io.github.rj_4.spendcairn.collection.service.ExpenseCollectionsService;
import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.common.IdText;
import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.expense.dto.request.ExpenseAddRequest;
import io.github.rj_4.spendcairn.expense.dto.request.ExpenseEditRequest;
import io.github.rj_4.spendcairn.expense.entity.Expense;
import io.github.rj_4.spendcairn.expense.enums.Category;
import io.github.rj_4.spendcairn.expense.enums.CategorySource;
import io.github.rj_4.spendcairn.expense.mapper.ExpenseDetailsMapper;
import io.github.rj_4.spendcairn.expense.model.AddedExpense;
import io.github.rj_4.spendcairn.expense.model.ExpenseDetails;
import io.github.rj_4.spendcairn.expense.model.NewExpense;
import io.github.rj_4.spendcairn.expense.repository.ExpenseRepository;
import io.github.rj_4.spendcairn.user.service.AccountService;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The rules of the expenses. Every access to the database runs in {@link UserTransaction} and also
 * names the user (SEC-1), so no method here is {@code @Transactional}.
 */
@Service
public class ExpenseService {

    private final ExpenseRequestReader expenseRequestReader;
    private final ExpenseRepository expenseRepository;
    private final UserTransaction userTransaction;
    private final ExpenseDetailsMapper expenseDetailsMapper;
    private final AccountService accountService;
    private final ExpenseCollectionsService expenseCollectionsService;

    /**
     * Creates the service.
     *
     * @param expenseRequestReader checks what a caller sent
     * @param expenseRepository    reads and writes the expenses
     * @param userTransaction      runs the database work for one user
     * @param expenseDetailsMapper copies the rows into what is given
     * @param accountService       keeps an account from being deleted while its expenses are written
     * @param expenseCollectionsService reads and writes the collections that an expense is in
     *
     * Throws no exceptions.
     */
    ExpenseService(ExpenseRequestReader expenseRequestReader, ExpenseRepository expenseRepository,
            UserTransaction userTransaction, ExpenseDetailsMapper expenseDetailsMapper,
            AccountService accountService, ExpenseCollectionsService expenseCollectionsService) {
        this.expenseRequestReader = expenseRequestReader;
        this.expenseRepository = expenseRepository;
        this.userTransaction = userTransaction;
        this.expenseDetailsMapper = expenseDetailsMapper;
        this.accountService = accountService;
        this.expenseCollectionsService = expenseCollectionsService;
    }

    /**
     * Adds an expense of a user. A repeated request, one with the ID of a stored expense of the user and
     * the same values, changes nothing and gives that expense (EXP-10). Two such requests at the same
     * moment store one expense.
     *
     * @param userId  the user of the session
     * @param request what the caller sent
     * @return the stored expense, and whether this call stored it
     * @throws ApiException 400 {@code INVALID_EXPENSE} as {@link ExpenseRequestReader#read} says or if a
     *                      collection is not the user's, and 409
     *                      {@code EXPENSE_ID_CONFLICT} if the ID belongs to an expense with other
     *                      values, or to another user's, and 401 {@code UNAUTHENTICATED} if the account
     *                      was deleted while the request ran
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read or
     *                                                              written
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public AddedExpense add(UUID userId, ExpenseAddRequest request) {
        NewExpense expense = expenseRequestReader.read(request);
        return userTransaction.execute(userId, () -> {
            accountService.holdAccount(userId);
            holdCollections(userId, expense.collectionIds());
            return insertOrFindSame(userId, expense);
        });
    }

    /**
     * Gives one expense of a user.
     *
     * @param userId the user of the session
     * @param id     the ID as the caller wrote it
     * @return the stored expense
     * @throws ApiException 404 {@code NOT_FOUND} if the user has no expense with this ID (SEC-1)
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public ExpenseDetails get(UUID userId, String id) {
        UUID expenseId = expenseId(id);
        return userTransaction.execute(userId, () -> details(userId, find(userId, expenseId)));
    }

    /**
     * Edits an expense of a user (EXP-6): the sent fields change and the others stay. The expense is looked
     * up before anything that was sent is checked, so that another user's is answered as one that does not
     * exist, whatever was sent. Of two edits that start from the same version, one is taken (EXP-7). The
     * expense date changes only if it is sent, also when the repayment status does (MON-7).
     *
     * @param userId  the user of the session
     * @param id      the ID as the caller wrote it
     * @param request what the caller sent
     * @return the expense after the edit, with its version raised by 1
     * @throws ApiException 404 {@code NOT_FOUND} if the user has no expense with this ID, also if it was
     *                      deleted while the edit ran, 400 {@code INVALID_EXPENSE} if the version or a
     *                      field is refused, and 409 {@code EXPENSE_CHANGED} if the version is not the
     *                      stored one, and 401 {@code UNAUTHENTICATED} if the account was deleted while
     *                      the request ran
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read or
     *                                                              written
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public ExpenseDetails edit(UUID userId, String id, ExpenseEditRequest request) {
        UUID expenseId = expenseId(id);
        return userTransaction.execute(userId, () -> {
            accountService.holdAccount(userId);
            return update(userId, expenseId, request);
        });
    }

    /**
     * Removes an expense of a user for good (EXP-8). The app asks for confirmation first.
     *
     * @param userId the user of the session
     * @param id     the ID as the caller wrote it
     * @throws ApiException 404 {@code NOT_FOUND} if the user has no expense with this ID (SEC-1)
     * @throws org.springframework.dao.DataAccessException          if the database cannot be written
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public void delete(UUID userId, String id) {
        UUID expenseId = expenseId(id);
        int removed = userTransaction.execute(userId,
                () -> expenseRepository.deleteByIdAndUserId(expenseId, userId));
        if (removed == 0) {
            throw notFound();
        }
    }

    /**
     * Checks an edit and writes it. It runs in the user's transaction.
     *
     * @param userId    the user of the session
     * @param expenseId the ID of the expense
     * @param request   what the caller sent
     * @return the expense after the edit
     * @throws ApiException as {@link #edit} says
     * @throws org.springframework.dao.DataAccessException if the database cannot be read or written
     */
    private ExpenseDetails update(UUID userId, UUID expenseId, ExpenseEditRequest request) {
        Expense stored = find(userId, expenseId);
        BigInteger version = expenseRequestReader.version(request.version());
        if (!version.equals(BigInteger.valueOf(stored.getVersion()))) {
            throw changedElsewhere();
        }
        NewExpense changed = expenseRequestReader.readEdit(expenseDetailsMapper.details(stored, List.of()), request);
        holdCollections(userId, changed.collectionIds());
        int updated = expenseRepository.updateIfVersion(userId, stored.getVersion(), changed);
        if (updated == 0) {
            // Another request changed or removed the expense after it was read above.
            find(userId, expenseId);
            throw changedElsewhere();
        }
        if (changed.category() != null) {
            expenseRepository.updateCategory(expenseId, userId, changed.category(), CategorySource.USER);
        }
        if (changed.collectionIds() != null) {
            expenseCollectionsService.replace(userId, expenseId, changed.collectionIds());
        }
        // Read again, because the database works out some amounts (MON-5).
        return details(userId, find(userId, expenseId));
    }

    /**
     * Gives an expense with the collections that it is in. It runs in the user's transaction.
     *
     * @param userId  the user of the session
     * @param expense the row
     * @return the expense
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    private ExpenseDetails details(UUID userId, Expense expense) {
        return expenseDetailsMapper.details(expense, expenseCollectionsService
                .collectionsOf(userId, List.of(expense.getId())).getOrDefault(expense.getId(), List.of()));
    }

    /**
     * Refuses collections that are not all the user's, and keeps those that are from being deleted until
     * the transaction ends.
     *
     * @param userId        the user of the session
     * @param collectionIds the collections that were sent, or null
     * @throws ApiException 400 {@code INVALID_EXPENSE} with {@code errors.collectionIds} if one of them is not
     *                      the user's
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    private void holdCollections(UUID userId, Set<UUID> collectionIds) {
        if (collectionIds != null && !expenseCollectionsService.holdAll(userId, collectionIds)) {
            throw ExpenseRequestReader.invalid(Map.of("collectionIds", "Not all of these are your collections."));
        }
    }

    /**
     * Tells whether a retried request asks for the collections that the expense is in. A request without
     * them matches any.
     *
     * @param expense the checked request
     * @param stored  the stored expense with the same ID
     * @return true if none were sent or they are the same
     *
     * Throws no exceptions.
     */
    private static boolean isInSameCollections(NewExpense expense, ExpenseDetails stored) {
        return expense.collectionIds() == null || expense.collectionIds()
                .equals(stored.collections().stream().map(NamedCollection::id).collect(Collectors.toSet()));
    }

    /**
     * Finds an expense of a user. It runs in the user's transaction.
     *
     * @param userId    the user of the session
     * @param expenseId the ID of the expense
     * @return the row
     * @throws ApiException 404 {@code NOT_FOUND} if the user has none with this ID
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    private Expense find(UUID userId, UUID expenseId) {
        return expenseRepository.findByIdAndUserId(expenseId, userId).orElseThrow(ExpenseService::notFound);
    }

    /**
     * Reads the ID of an address. Text that is no ID is answered as an ID that no expense has.
     *
     * @param id the ID as the caller wrote it
     * @return the ID
     * @throws ApiException 404 {@code NOT_FOUND} if the text is not a UUID of the usual form
     */
    private static UUID expenseId(String id) {
        return IdText.uuid(id).orElseThrow(ExpenseService::notFound);
    }

    /**
     * Makes the refusal of an ID that the user has no expense with.
     *
     * @return the refusal, the same whether another user holds the ID or nobody does (SEC-1)
     *
     * Throws no exceptions.
     */
    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "There is no such expense.");
    }

    /**
     * Makes the refusal of an edit that started from an older version (EXP-7).
     *
     * @return the refusal
     *
     * Throws no exceptions.
     */
    private static ApiException changedElsewhere() {
        return new ApiException(HttpStatus.CONFLICT, "EXPENSE_CHANGED",
                "The expense was changed elsewhere. Get the latest version and try again.");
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
        boolean created = expenseRepository.insertIfAbsent(userId, expense,
                chosen ? expense.category() : Category.OTHER,
                chosen ? CategorySource.USER : CategorySource.DEFAULT) == 1;
        // Read again, also after an insert, because the database works out some amounts (MON-5). Another
        // user's expense is not found, and is answered as other values are, so that nothing shows.
        Expense stored = expenseRepository.findByIdAndUserId(expense.id(), userId)
                .orElseThrow(ExpenseService::idConflict);
        if (created && expense.collectionIds() != null) {
            expenseCollectionsService.replace(userId, expense.id(), expense.collectionIds());
        }
        ExpenseDetails details = details(userId, stored);
        if (!created && !(isSame(expense, stored) && isInSameCollections(expense, details))) {
            throw idConflict();
        }
        return new AddedExpense(created, details);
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
}
