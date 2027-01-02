package io.github.rj_4.spendcairn.collection.service;

import io.github.rj_4.spendcairn.collection.dto.request.CollectionAddRequest;
import io.github.rj_4.spendcairn.collection.dto.request.CollectionRenameRequest;
import io.github.rj_4.spendcairn.collection.entity.ExpenseCollection;
import io.github.rj_4.spendcairn.collection.model.AddedCollection;
import io.github.rj_4.spendcairn.collection.model.CollectionDetails;
import io.github.rj_4.spendcairn.collection.model.NamedCollection;
import io.github.rj_4.spendcairn.collection.repository.CollectionRepository;
import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.common.IdText;
import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.reporting.model.CollectionCount;
import io.github.rj_4.spendcairn.reporting.model.CollectionSummary;
import io.github.rj_4.spendcairn.reporting.service.ReportingService;
import io.github.rj_4.spendcairn.user.service.AccountService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The rules of the collections (COL-1 to COL-3, COL-11). Every access to the database runs in
 * {@link UserTransaction} and also names the user (SEC-1), so no method here is {@code @Transactional}.
 */
@Service
public class CollectionService {

    /** The most characters of a name (COL-1). */
    private static final int LONGEST_NAME = 50;

    /** The most collections of a user (COL-1). */
    private static final int MOST_COLLECTIONS = 200;

    private final CollectionRepository collectionRepository;
    private final UserTransaction userTransaction;
    private final AccountService accountService;
    private final ReportingService reportingService;

    /**
     * Creates the service.
     *
     * @param collectionRepository reads and writes the collections
     * @param userTransaction      runs the database work for one user
     * @param accountService       keeps an account from being deleted while its collections are written
     * @param reportingService     adds up what a collection holds
     *
     * Throws no exceptions.
     */
    CollectionService(CollectionRepository collectionRepository, UserTransaction userTransaction,
            AccountService accountService, ReportingService reportingService) {
        this.collectionRepository = collectionRepository;
        this.userTransaction = userTransaction;
        this.accountService = accountService;
        this.reportingService = reportingService;
    }

    /**
     * Adds a collection of a user. A repeated request, with the ID of a stored collection of the user and
     * the same name, changes nothing and gives that collection.
     *
     * @param userId  the user of the session
     * @param request what the caller sent
     * @return the stored collection, and whether this call stored it
     * @throws ApiException 400 {@code INVALID_COLLECTION} if the ID or the name is refused, 409
     *                      {@code COLLECTION_ID_CONFLICT} if the ID is taken otherwise, by this user or
     *                      another, 409 {@code COLLECTION_NAME_USED} if another collection of the user has
     *                      the name, 409 {@code COLLECTION_LIMIT} if the user has 200, and 401
     *                      {@code UNAUTHENTICATED} if the account was deleted while the request ran
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read or
     *                                                              written
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public AddedCollection add(UUID userId, CollectionAddRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        UUID id = id(request.id(), errors);
        String name = name(request.name(), errors);
        if (!errors.isEmpty()) {
            throw invalid(errors);
        }
        return userTransaction.execute(userId, () -> {
            accountService.holdAccount(userId);
            collectionRepository.lockChanges(userId);
            ExpenseCollection stored = collectionRepository.findByIdAndUserId(id, userId).orElse(null);
            if (stored != null) {
                if (!stored.getName().equals(name)) {
                    throw idConflict();
                }
                return new AddedCollection(false, new NamedCollection(id, name));
            }
            refuseAUsedName(userId, name, id);
            if (collectionRepository.countByUserId(userId) >= MOST_COLLECTIONS) {
                throw new ApiException(HttpStatus.CONFLICT, "COLLECTION_LIMIT",
                        "You can have at most " + MOST_COLLECTIONS + " collections.");
            }
            // Nothing is added if another user holds the ID, which this one cannot see.
            if (collectionRepository.insertIfAbsent(id, userId, name) == 0) {
                throw idConflict();
            }
            return new AddedCollection(true, new NamedCollection(id, name));
        });
    }

    /**
     * Gives one collection of a user.
     *
     * @param userId the user of the session
     * @param id     the ID as the caller wrote it
     * @return the collection
     * @throws ApiException 404 {@code NOT_FOUND} if the user has no collection with this ID (SEC-1)
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public NamedCollection get(UUID userId, String id) {
        UUID collectionId = collectionId(id);
        return userTransaction.execute(userId, () -> {
            ExpenseCollection stored = find(userId, collectionId);
            return new NamedCollection(stored.getId(), stored.getName());
        });
    }

    /**
     * Gives a collection of a user with what it holds: how many expenses, their dates, totals and
     * categories (COL-10).
     *
     * @param userId     the user of the session
     * @param collection a collection of the user, as {@link #get}, {@link #add} or {@link #rename} gave it
     * @return the collection with what it holds
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public CollectionDetails details(UUID userId, NamedCollection collection) {
        CollectionSummary summary = reportingService.collectionSummary(userId, collection.id());
        return new CollectionDetails(collection.id(), collection.name(), summary.expenseCount(), summary.firstDate(),
                summary.lastDate(), summary.totals(), summary.categories());
    }

    /**
     * Renames a collection of a user (COL-3). The collection is looked up before the name is checked, so
     * that another user's is answered as one that does not exist, whatever was sent. The last rename wins.
     *
     * @param userId  the user of the session
     * @param id      the ID as the caller wrote it
     * @param request the new name
     * @return the collection after the rename
     * @throws ApiException 404 {@code NOT_FOUND} if the user has no collection with this ID, 400
     *                      {@code INVALID_COLLECTION} if the name is refused, 409
     *                      {@code COLLECTION_NAME_USED} if another collection of the user has it, and 401
     *                      {@code UNAUTHENTICATED} if the account was deleted while the request ran
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read or
     *                                                              written
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public NamedCollection rename(UUID userId, String id, CollectionRenameRequest request) {
        UUID collectionId = collectionId(id);
        return userTransaction.execute(userId, () -> {
            accountService.holdAccount(userId);
            collectionRepository.lockChanges(userId);
            find(userId, collectionId);
            Map<String, String> errors = new LinkedHashMap<>();
            String name = name(request.name(), errors);
            if (!errors.isEmpty()) {
                throw invalid(errors);
            }
            refuseAUsedName(userId, name, collectionId);
            // 0 if it was deleted since it was read above.
            if (collectionRepository.rename(collectionId, userId, name) == 0) {
                throw notFound();
            }
            return new NamedCollection(collectionId, name);
        });
    }

    /**
     * Removes a collection of a user for good. Its expenses stay (COL-3).
     *
     * @param userId the user of the session
     * @param id     the ID as the caller wrote it
     * @throws ApiException 404 {@code NOT_FOUND} if the user has no collection with this ID (SEC-1)
     * @throws org.springframework.dao.DataAccessException          if the database cannot be written
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public void delete(UUID userId, String id) {
        UUID collectionId = collectionId(id);
        int removed = userTransaction.execute(userId,
                () -> collectionRepository.deleteByIdAndUserId(collectionId, userId));
        if (removed == 0) {
            throw notFound();
        }
    }

    /**
     * Puts an expense of a user in one of their collections. If it is in it, nothing changes. The expense
     * and its version stay as they are.
     *
     * @param userId    the user of the session
     * @param id        the ID of the collection as the caller wrote it
     * @param expenseId the ID of the expense as the caller wrote it
     * @return what the collection holds afterwards
     * @throws ApiException 404 {@code NOT_FOUND} if the user has no collection or no expense with its ID,
     *                      and 401 {@code UNAUTHENTICATED} if the account was deleted while the request ran
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read or
     *                                                              written
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public CollectionCount putExpense(UUID userId, String id, String expenseId) {
        return changeMembership(userId, id, expenseId, collectionRepository::insertMembership);
    }

    /**
     * Takes an expense of a user out of one of their collections. If it is not in it, nothing changes.
     * The expense and its version stay as they are.
     *
     * @param userId    the user of the session
     * @param id        the ID of the collection as the caller wrote it
     * @param expenseId the ID of the expense as the caller wrote it
     * @return what the collection holds afterwards
     * @throws ApiException as {@link #putExpense} says
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read or
     *                                                              written
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    public CollectionCount removeExpense(UUID userId, String id, String expenseId) {
        return changeMembership(userId, id, expenseId, collectionRepository::deleteMembership);
    }

    /**
     * Checks that both are the user's, changes the membership and adds up the collection.
     *
     * @param userId    the user of the session
     * @param id        the ID of the collection as the caller wrote it
     * @param expenseId the ID of the expense as the caller wrote it
     * @param change    puts the expense in or takes it out
     * @return what the collection holds afterwards
     * @throws ApiException as {@link #putExpense} says
     * @throws org.springframework.dao.DataAccessException if the database cannot be read or written
     */
    private CollectionCount changeMembership(UUID userId, String id, String expenseId, MembershipChange change) {
        UUID collectionId = IdText.uuid(id).orElseThrow(CollectionService::noSuchPair);
        UUID expense = IdText.uuid(expenseId).orElseThrow(CollectionService::noSuchPair);
        userTransaction.execute(userId, () -> {
            accountService.holdAccount(userId);
            if (collectionRepository.lockCollections(userId, List.of(collectionId)).isEmpty()
                    || collectionRepository.lockExpense(userId, expense).isEmpty()) {
                throw noSuchPair();
            }
            return change.apply(userId, collectionId, expense);
        });
        return reportingService.collectionCount(userId, collectionId);
    }

    /**
     * Makes the refusal of a collection or an expense that is not the user's.
     *
     * @return the refusal, which does not say which of the two it is (SEC-1)
     *
     * Throws no exceptions.
     */
    private static ApiException noSuchPair() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "There is no such collection or expense.");
    }

    /**
     * Finds a collection of a user. It runs in the user's transaction.
     *
     * @param userId       the user of the session
     * @param collectionId the ID of the collection
     * @return the row
     * @throws ApiException 404 {@code NOT_FOUND} if the user has none with this ID
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    private ExpenseCollection find(UUID userId, UUID collectionId) {
        return collectionRepository.findByIdAndUserId(collectionId, userId)
                .orElseThrow(CollectionService::notFound);
    }

    /**
     * Refuses a name that another collection of the user has, ignoring capitals. It runs in the user's
     * transaction, after {@link CollectionRepository#lockChanges}.
     *
     * @param userId the user of the session
     * @param name   the checked name
     * @param id     the ID of the collection that gets the name
     * @throws ApiException 409 {@code COLLECTION_NAME_USED} if another one has it
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    private void refuseAUsedName(UUID userId, String name, UUID id) {
        if (collectionRepository.nameUsedByAnother(userId, name, id)) {
            throw new ApiException(HttpStatus.CONFLICT, "COLLECTION_NAME_USED",
                    "You already have a collection with this name.");
        }
    }

    /**
     * Reads the ID of an address. Text that is no ID is answered as an ID that no collection has.
     *
     * @param id the ID as the caller wrote it
     * @return the ID
     * @throws ApiException 404 {@code NOT_FOUND} if the text is not a UUID of the usual form
     */
    private static UUID collectionId(String id) {
        return IdText.uuid(id).orElseThrow(CollectionService::notFound);
    }

    /**
     * Reads the ID of a new collection.
     *
     * @param value  what was sent, or null
     * @param errors gets a message under {@code id} if the value is refused
     * @return the ID, or null if it is refused
     *
     * Throws no exceptions.
     */
    private static UUID id(Object value, Map<String, String> errors) {
        if (value == null) {
            errors.put("id", "Required.");
            return null;
        }
        return IdText.uuid(value).orElseGet(() -> {
            errors.put("id", "Must be a UUID.");
            return null;
        });
    }

    /**
     * Reads a name: text of 1 to 50 characters, counted as the database counts them, after spaces around
     * it are removed, without characters that cannot be stored.
     *
     * @param value  what was sent, or null
     * @param errors gets a message under {@code name} if the value is refused
     * @return the name without the spaces around it, or null if it is refused
     *
     * Throws no exceptions.
     */
    private static String name(Object value, Map<String, String> errors) {
        if (value != null && !(value instanceof String)) {
            errors.put("name", "Must be text.");
            return null;
        }
        String name = value == null ? "" : ((String) value).strip();
        if (name.isEmpty()) {
            errors.put("name", "Required.");
        } else if (name.codePointCount(0, name.length()) > LONGEST_NAME) {
            errors.put("name", "Must be at most " + LONGEST_NAME + " characters.");
        } else if (name.codePoints().anyMatch(character -> Character.isISOControl(character)
                || (character >= Character.MIN_SURROGATE && character <= Character.MAX_SURROGATE))) {
            errors.put("name", "Has a character that cannot be stored.");
        } else {
            return name;
        }
        return null;
    }

    /**
     * Makes the refusal of fields of a collection.
     *
     * @param errors one message for each refused field
     * @return the refusal
     *
     * Throws no exceptions.
     */
    private static ApiException invalid(Map<String, String> errors) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_COLLECTION", "The collection is not valid.",
                Map.of("errors", errors));
    }

    /**
     * Makes the refusal of an ID that the user has no collection with.
     *
     * @return the refusal, the same whether another user holds the ID or nobody does (SEC-1)
     *
     * Throws no exceptions.
     */
    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "There is no such collection.");
    }

    /**
     * Makes the refusal of an ID that is taken.
     *
     * @return the refusal, the same whoever holds the ID
     *
     * Throws no exceptions.
     */
    private static ApiException idConflict() {
        return new ApiException(HttpStatus.CONFLICT, "COLLECTION_ID_CONFLICT",
                "This ID is already used for another collection.");
    }

    /** A change of whether an expense is in a collection. */
    private interface MembershipChange {

        /**
         * Makes the change.
         *
         * @param userId       the user
         * @param collectionId the collection
         * @param expenseId    the expense
         * @return how many rows changed
         * @throws org.springframework.dao.DataAccessException if the database cannot be written
         */
        int apply(UUID userId, UUID collectionId, UUID expenseId);
    }
}
