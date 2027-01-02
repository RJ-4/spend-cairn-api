package io.github.rj_4.spendcairn.collection.service;

import io.github.rj_4.spendcairn.collection.model.Membership;
import io.github.rj_4.spendcairn.collection.model.NamedCollection;
import io.github.rj_4.spendcairn.collection.repository.CollectionRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The collections of expenses, for the module that stores expenses (COL-2, COL-12). Every method runs in
 * the caller's transaction of the user, so that an expense and its collections are read or written
 * together, and refuses to run without one.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class ExpenseCollectionsService {

    private final CollectionRepository collectionRepository;

    /**
     * Creates the service.
     *
     * @param collectionRepository reads and writes the collections and what is in them
     *
     * Throws no exceptions.
     */
    ExpenseCollectionsService(CollectionRepository collectionRepository) {
        this.collectionRepository = collectionRepository;
    }

    /**
     * Gives the collections that each of some expenses is in.
     *
     * @param userId     the user of the session
     * @param expenseIds the expenses
     * @return for each expense that is in a collection, its collections by name. An expense in none has no
     *         entry.
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    public Map<UUID, List<NamedCollection>> collectionsOf(UUID userId, Collection<UUID> expenseIds) {
        // An empty list would give "IN ()", which is not SQL.
        if (expenseIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<NamedCollection>> collections = new LinkedHashMap<>();
        for (Membership membership : collectionRepository.findMemberships(userId, expenseIds)) {
            collections.computeIfAbsent(membership.getExpenseId(), expense -> new ArrayList<>())
                    .add(new NamedCollection(membership.getId(), membership.getName()));
        }
        return collections;
    }

    /**
     * Tells whether all of some collections are the user's, and keeps those from being deleted until the
     * transaction ends.
     *
     * @param userId        the user of the session
     * @param collectionIds the collections, which may be none
     * @return false if one of them does not exist or is another user's
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    public boolean holdAll(UUID userId, Set<UUID> collectionIds) {
        return collectionIds.isEmpty()
                || collectionRepository.lockCollections(userId, collectionIds).size() == collectionIds.size();
    }

    /**
     * Puts an expense in exactly these collections, and takes it out of the others.
     *
     * @param userId        the user of the session, who owns the expense
     * @param expenseId     the expense
     * @param collectionIds collections that {@link #holdAll} accepted, which may be none
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    public void replace(UUID userId, UUID expenseId, Set<UUID> collectionIds) {
        collectionRepository.deleteMembershipsOfExpense(userId, expenseId);
        collectionIds.forEach(id -> collectionRepository.insertMembership(userId, id, expenseId));
    }
}
