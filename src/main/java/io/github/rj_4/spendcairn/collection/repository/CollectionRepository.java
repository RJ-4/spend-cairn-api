package io.github.rj_4.spendcairn.collection.repository;

import io.github.rj_4.spendcairn.collection.entity.ExpenseCollection;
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
    int lockCollections(UUID userId);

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
}
