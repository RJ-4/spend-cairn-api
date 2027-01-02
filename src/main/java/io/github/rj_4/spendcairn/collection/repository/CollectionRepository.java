package io.github.rj_4.spendcairn.collection.repository;

import io.github.rj_4.spendcairn.collection.entity.ExpenseCollection;
import io.github.rj_4.spendcairn.collection.model.Membership;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * The collections. Every query names the user, and row-level security allows only that user's rows
 * (SEC-1), so each runs inside {@code UserTransaction}.
 */
public interface CollectionRepository extends Repository<ExpenseCollection, UUID> {

    /**
     * Keeps this user's collections from being added or renamed by another request until the transaction
     * ends, so that a check of the names or of the number of collections stays true until it is used.
     *
     * @param userId the user
     * @return 1, which means nothing
     * @throws org.springframework.dao.DataAccessException if the database cannot be reached
     */
    // Native SQL, because JPQL has no advisory lock.
    @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended('collection:' || :userId, 0))",
            nativeQuery = true)
    int lockChanges(UUID userId);

    /**
     * Finds a collection of a user.
     *
     * @param id     its ID
     * @param userId the user
     * @return the collection, or none if the user has none with this ID
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    Optional<ExpenseCollection> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Finds the collections of a user whose name holds every word (COL-9).
     *
     * @param userId   the user
     * @param patterns the words as {@code DescriptionSearch} writes them, which also means no search
     * @return the collections, in no order
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    // Native SQL, because JPQL cannot match one column against a list of patterns.
    @Query(value = "SELECT * FROM collection WHERE user_id = :userId "
            + "AND name ILIKE ALL (string_to_array(:patterns, ' '))", nativeQuery = true)
    List<ExpenseCollection> findByName(UUID userId, String patterns);

    /**
     * Counts the collections of a user.
     *
     * @param userId the user
     * @return how many there are
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    long countByUserId(UUID userId);

    /**
     * Tells whether another collection of a user has a name, ignoring capitals (COL-1). It compares as
     * the unique index does.
     *
     * @param userId the user
     * @param name   the name
     * @param id     the ID of the collection that may have it: the one that gets the name
     * @return true if another one has it
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    @Query(value = "SELECT EXISTS (SELECT 1 FROM collection WHERE user_id = :userId AND lower(name) = lower(:name) "
            + "AND id <> :id)", nativeQuery = true)
    boolean nameUsedByAnother(UUID userId, String name, UUID id);

    /**
     * Adds a collection, unless its ID is taken.
     *
     * @param id     the ID
     * @param userId the user
     * @param name   the checked name, which no other collection of the user has
     * @return 1 if it was added, and 0 if not
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    // Native SQL, because JPQL has no ON CONFLICT. Without a target it covers every unique index, so that two
    // identical requests at the same moment cannot fail on one of them.
    @Modifying
    @Query(value = "INSERT INTO collection (id, user_id, name) VALUES (:id, :userId, :name) ON CONFLICT DO NOTHING",
            nativeQuery = true)
    int insertIfAbsent(UUID id, UUID userId, String name);

    /**
     * Renames a collection of a user.
     *
     * @param id     its ID
     * @param userId the user
     * @param name   the checked name, which no other collection of the user has
     * @return 1 if it was renamed, and 0 if the user has none with this ID
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    // Cleared, so that a read afterwards gives the new name.
    @Modifying(clearAutomatically = true)
    @Query("update ExpenseCollection c set c.name = :name where c.id = :id and c.userId = :userId")
    int rename(UUID id, UUID userId, String name);

    /**
     * Removes a collection of a user. Its memberships go with it, and its expenses stay (COL-3).
     *
     * @param id     its ID
     * @param userId the user
     * @return 1 if it was removed, and 0 if the user has none with this ID
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    @Modifying
    @Query("delete from ExpenseCollection c where c.id = :id and c.userId = :userId")
    int deleteByIdAndUserId(UUID id, UUID userId);

    /**
     * Finds some of the user's collections, and keeps them from being deleted until the transaction ends.
     *
     * @param userId the user
     * @param ids    the IDs asked for, at least one
     * @return the IDs among them that are the user's
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    // Native SQL, because JPQL cannot name this lock, which a foreign key takes too.
    @Query(value = "SELECT id FROM collection WHERE user_id = :userId AND id IN (:ids) FOR KEY SHARE",
            nativeQuery = true)
    List<UUID> lockCollections(UUID userId, Collection<UUID> ids);

    /**
     * Finds an expense of a user, and keeps it from being deleted until the transaction ends.
     *
     * @param userId    the user
     * @param expenseId the expense
     * @return its ID, or none if the user has no expense with it
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    // Reads the table, not the entity of the module expense, which this module does not use.
    @Query(value = "SELECT id FROM expense WHERE id = :expenseId AND user_id = :userId FOR KEY SHARE",
            nativeQuery = true)
    Optional<UUID> lockExpense(UUID userId, UUID expenseId);

    /**
     * Reads which collections some expenses are in.
     *
     * @param userId     the user
     * @param expenseIds the expenses, at least one
     * @return one entry for each expense in each collection, the collections of an expense by name
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    @Query(value = """
            SELECT m.expense_id AS "expenseId", c.id AS "id", c.name AS "name"
            FROM collection_expense m JOIN collection c ON c.id = m.collection_id
            WHERE m.user_id = :userId AND c.user_id = :userId AND m.expense_id IN (:expenseIds)
            ORDER BY lower(c.name), c.id
            """, nativeQuery = true)
    List<Membership> findMemberships(UUID userId, Collection<UUID> expenseIds);

    /**
     * Puts an expense in a collection, unless it is in it. Both must be the user's, which the database
     * checks too.
     *
     * @param userId       the user
     * @param collectionId the collection
     * @param expenseId    the expense
     * @return 1 if it was added, and 0 if it was in it
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    @Modifying
    @Query(value = "INSERT INTO collection_expense (collection_id, expense_id, user_id) "
            + "VALUES (:collectionId, :expenseId, :userId) ON CONFLICT DO NOTHING", nativeQuery = true)
    int insertMembership(UUID userId, UUID collectionId, UUID expenseId);

    /**
     * Takes an expense out of a collection.
     *
     * @param userId       the user
     * @param collectionId the collection
     * @param expenseId    the expense
     * @return 1 if it was taken out, and 0 if it was not in it
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    @Modifying
    @Query(value = "DELETE FROM collection_expense WHERE user_id = :userId AND collection_id = :collectionId "
            + "AND expense_id = :expenseId", nativeQuery = true)
    int deleteMembership(UUID userId, UUID collectionId, UUID expenseId);

    /**
     * Takes an expense out of every collection.
     *
     * @param userId    the user
     * @param expenseId the expense
     * @return how many it was in
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    @Modifying
    @Query(value = "DELETE FROM collection_expense WHERE user_id = :userId AND expense_id = :expenseId",
            nativeQuery = true)
    int deleteMembershipsOfExpense(UUID userId, UUID expenseId);
}
