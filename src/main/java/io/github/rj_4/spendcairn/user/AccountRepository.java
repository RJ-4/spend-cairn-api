package io.github.rj_4.spendcairn.user;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** The SQL for accounts and their logins, the tables {@code app_user} and {@code user_identity}. */
@Repository
class AccountRepository {

    private final JdbcTemplate jdbc;

    /**
     * Creates the repository.
     *
     * @param jdbc runs the statements
     *
     * Throws no exceptions.
     */
    AccountRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Makes others who log in with the same login wait until the running transaction ends. There is
     * no row to lock before the first login, so this locks a number made from the login.
     *
     * @param provider the kind of login, such as GOOGLE
     * @param subject  the provider's permanent ID of the user
     * @throws org.springframework.dao.DataAccessException if the database cannot be reached
     */
    void lockLogin(String provider, String subject) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", row -> { }, provider + ":" + subject);
    }

    /**
     * Stores the current email address of a login.
     *
     * @param provider the kind of login
     * @param subject  the provider's permanent ID of the user
     * @param email    the address now
     * @return the account of the login, or empty if this login is unknown
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    Optional<UUID> updateEmail(String provider, String subject, String email) {
        return jdbc.queryForList(
                        "UPDATE user_identity SET email = ? WHERE provider = ? AND subject = ? RETURNING user_id",
                        UUID.class, email, provider, subject)
                .stream()
                .findFirst();
    }

    /**
     * Reads the profile of an account.
     *
     * @param userId the account
     * @return the display name and the accepted version of the notice
     * @throws org.springframework.dao.DataAccessException if there is no such account, or the database
     *                                                     cannot be read
     */
    Profile findProfile(UUID userId) {
        return jdbc.queryForObject("SELECT display_name, notice_version FROM app_user WHERE id = ?",
                (row, number) -> new Profile(row.getString("display_name"),
                        row.getObject("notice_version", Integer.class)),
                userId);
    }

    /**
     * Tells whether an account has accepted a version of the privacy notice, as its latest one.
     *
     * @param userId  the account
     * @param version the version of the notice
     * @return true if there is such an account and it accepted this version
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    boolean hasAcceptedNotice(UUID userId, int version) {
        return jdbc.queryForObject("SELECT EXISTS (SELECT FROM app_user WHERE id = ? AND notice_version = ?)",
                Boolean.class, userId, version);
    }

    /**
     * Stores that an account accepted a version of the privacy notice. It replaces what was stored for
     * an earlier acceptance.
     *
     * @param userId  the account
     * @param version the accepted version
     * @param time    when it was accepted
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    void saveNoticeAcceptance(UUID userId, int version, Instant time) {
        jdbc.update("UPDATE app_user SET notice_version = ?, notice_accepted_at = ? WHERE id = ?",
                version, Timestamp.from(time), userId);
    }

    /**
     * Tells whether an account is blocked.
     *
     * @param userId the account
     * @return true if there is such an account and its status is BLOCKED
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    boolean isBlocked(UUID userId) {
        return jdbc.queryForObject("SELECT EXISTS (SELECT FROM app_user WHERE id = ? AND status = 'BLOCKED')",
                Boolean.class, userId);
    }

    /**
     * Adds an account.
     *
     * @param userId      the ID of the new account
     * @param displayName the name shown in the app, 1 to 50 characters
     * @throws org.springframework.dao.DataAccessException if the row cannot be added
     */
    void insertAccount(UUID userId, String displayName) {
        jdbc.update("INSERT INTO app_user (id, display_name) VALUES (?, ?)", userId, displayName);
    }

    /**
     * Adds a login to an account.
     *
     * @param provider the kind of login
     * @param subject  the provider's permanent ID of the user
     * @param userId   the account
     * @param email    the email address of the login
     * @throws org.springframework.dao.DataAccessException if the row cannot be added
     */
    void insertLogin(String provider, String subject, UUID userId, String email) {
        jdbc.update("INSERT INTO user_identity (provider, subject, user_id, email) VALUES (?, ?, ?, ?)",
                provider, subject, userId, email);
    }
}
