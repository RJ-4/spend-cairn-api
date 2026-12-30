package io.github.rj_4.spendcairn.auth.repository;

import io.github.rj_4.spendcairn.auth.entity.LoginSession;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * The sessions, the table {@code login_session}. A session is changed and removed with one statement,
 * without loading it first, so that one that was removed meanwhile causes no error.
 */
public interface LoginSessionRepository extends JpaRepository<LoginSession, byte[]> {

    /**
     * Finds a session that was used recently enough.
     *
     * @param tokenHash    the hash of its token
     * @param usedNotSince the earliest time of last use that still counts, that time included
     * @return the session, or empty if there is none or it was last used before that time
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    Optional<LoginSession> findByTokenHashAndLastUsedAtGreaterThanEqual(byte[] tokenHash, Instant usedNotSince);

    /**
     * Notes that a session was used. Nothing happens if there is none.
     *
     * @param tokenHash the hash of its token
     * @param time      the time of the use
     * @return the number of sessions changed, 0 if there is none
     * @throws org.springframework.dao.DataAccessException if the database cannot be written, or there
     *                                                     is no transaction
     */
    @Modifying
    @Query("update LoginSession s set s.lastUsedAt = :time where s.tokenHash = :tokenHash")
    int updateLastUsed(byte[] tokenHash, Instant time);

    /**
     * Removes a session. Nothing happens if there is none.
     *
     * @param tokenHash the hash of its token
     * @throws org.springframework.dao.DataAccessException if the database cannot be written, or there
     *                                                     is no transaction
     */
    @Modifying
    @Query("delete from LoginSession s where s.tokenHash = :tokenHash")
    void deleteByTokenHash(byte[] tokenHash);

    /**
     * Removes the sessions of all users that were last used before a time.
     *
     * @param time sessions used at that time or later stay
     * @throws org.springframework.dao.DataAccessException if the database cannot be written, or there
     *                                                     is no transaction
     */
    @Modifying
    @Query("delete from LoginSession s where s.lastUsedAt < :time")
    void deleteUsedBefore(Instant time);
}
