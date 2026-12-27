package io.github.rj_4.spendcairn.auth;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The SQL for the sessions, the table {@code login_session}. A session is known by the hash of its
 * token. Every time is given by the caller, so that the database's own clock plays no part.
 */
@Repository
class SessionRepository {

    private final JdbcTemplate jdbc;

    /**
     * Creates the repository.
     *
     * @param jdbc runs the statements
     *
     * Throws no exceptions.
     */
    SessionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * A stored session.
     *
     * @param userId   the user who is logged in
     * @param lastUsed when the session was last noted as used
     */
    record StoredSession(UUID userId, Instant lastUsed) {
    }

    /**
     * Adds a session that starts now.
     *
     * @param tokenHash the hash of its token
     * @param userId    the user who is logged in
     * @param now       the time of the login
     * @throws org.springframework.dao.DataAccessException if the row cannot be added
     */
    void insert(byte[] tokenHash, UUID userId, Instant now) {
        jdbc.update("INSERT INTO login_session (token_hash, user_id, created_at, last_used_at) VALUES (?, ?, ?, ?)",
                tokenHash, userId, Timestamp.from(now), Timestamp.from(now));
    }

    /**
     * Finds a session that was used recently enough.
     *
     * @param tokenHash    the hash of its token
     * @param usedNotSince the earliest time of last use that still counts, that time included
     * @return the session, or empty if there is none or it was last used before that time
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    Optional<StoredSession> findUsedSince(byte[] tokenHash, Instant usedNotSince) {
        return jdbc.query(
                        "SELECT user_id, last_used_at FROM login_session WHERE token_hash = ? AND last_used_at >= ?",
                        (row, number) -> new StoredSession(row.getObject("user_id", UUID.class),
                                row.getTimestamp("last_used_at").toInstant()),
                        tokenHash, Timestamp.from(usedNotSince))
                .stream()
                .findFirst();
    }

    /**
     * Notes that a session was used.
     *
     * @param tokenHash the hash of its token
     * @param now       the time of the use
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    void updateLastUsed(byte[] tokenHash, Instant now) {
        jdbc.update("UPDATE login_session SET last_used_at = ? WHERE token_hash = ?", Timestamp.from(now), tokenHash);
    }

    /**
     * Removes a session. Nothing happens if there is none.
     *
     * @param tokenHash the hash of its token
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    void delete(byte[] tokenHash) {
        jdbc.update("DELETE FROM login_session WHERE token_hash = ?", tokenHash);
    }

    /**
     * Removes the sessions of all users that were last used before a time.
     *
     * @param time sessions used at that time or later stay
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    void deleteUsedBefore(Instant time) {
        jdbc.update("DELETE FROM login_session WHERE last_used_at < ?", Timestamp.from(time));
    }
}
