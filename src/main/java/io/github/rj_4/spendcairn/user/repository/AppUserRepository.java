package io.github.rj_4.spendcairn.user.repository;

import io.github.rj_4.spendcairn.user.entity.AppUser;
import io.github.rj_4.spendcairn.user.enums.AccountStatus;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The accounts, the table {@code app_user}. */
public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

    /**
     * Tells whether an account has a status.
     *
     * @param id     the account
     * @param status the status
     * @return true if there is such an account and it has this status
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    boolean existsByIdAndStatus(UUID id, AccountStatus status);

    /**
     * Tells whether an account has accepted a version of the privacy notice, as its latest one.
     *
     * @param id            the account
     * @param noticeVersion the version of the notice
     * @return true if there is such an account and it accepted this version
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    boolean existsByIdAndNoticeVersion(UUID id, int noticeVersion);

    /**
     * Stores that an account accepted a version of the privacy notice. It replaces what was stored for
     * an earlier acceptance, and writes no other column, so that it cannot undo a change made at the
     * same moment. Nothing happens if there is no such account.
     *
     * @param id      the account
     * @param version the accepted version
     * @param time    when it was accepted
     * @throws org.springframework.dao.DataAccessException if the database cannot be written, or there
     *                                                     is no transaction
     */
    @Modifying
    @Query("update AppUser u set u.noticeVersion = :version, u.noticeAcceptedAt = :time where u.id = :id")
    void saveNoticeAcceptance(UUID id, int version, Instant time);

    /**
     * Stores the display name of an account. It writes no other column, so that it cannot undo a change
     * made at the same moment. Nothing happens if there is no such account.
     *
     * @param id          the account
     * @param displayName the name, 1 to 50 characters
     * @throws org.springframework.dao.DataAccessException if the database cannot be written, or there
     *                                                     is no transaction
     */
    @Modifying
    @Query("update AppUser u set u.displayName = :displayName where u.id = :id")
    void saveDisplayName(UUID id, String displayName);

    /**
     * Removes an account. The database removes the rows that belong to it in the same statement, also
     * those that row-level security hides. Nothing happens if there is no such account.
     *
     * @param id the account
     * @throws org.springframework.dao.DataAccessException if the database cannot be written, or there
     *                                                     is no transaction
     */
    @Modifying
    @Query("delete from AppUser u where u.id = :id")
    void deleteAccount(UUID id);

    /**
     * Locks an account against deletion until the running transaction ends. Changes of its columns are
     * not held up. It waits for a deletion that is running. Without a transaction the lock would end at
     * once, so the call is refused.
     *
     * @param id the account
     * @return 1, or empty if there is no such account
     * @throws org.springframework.transaction.IllegalTransactionStateException if no transaction is
     *                                                                          running
     * @throws org.springframework.dao.DataAccessException                      if the database cannot
     *                                                                          be read
     */
    // The lock that a foreign key takes, which JPQL cannot name.
    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = "SELECT 1 FROM app_user WHERE id = :id FOR KEY SHARE", nativeQuery = true)
    Optional<Integer> lockAgainstDeletion(UUID id);
}
