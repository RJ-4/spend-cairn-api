package io.github.rj_4.spendcairn.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.auth.entity.LoginSession;
import io.github.rj_4.spendcairn.auth.repository.LoginSessionRepository;
import io.github.rj_4.spendcairn.auth.service.SessionService;
import io.github.rj_4.spendcairn.common.UserTransaction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** How sessions are stored, against the real PostgreSQL. */
@SpringBootTest
class SessionStorageTest {

    private static final Instant TIME = Instant.parse("2026-03-04T05:06:07.123456Z");

    @Autowired
    private LoginSessionRepository loginSessionRepository;

    @Autowired
    private SessionService sessionService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    private TestData testData;
    private UUID user;

    /**
     * Creates the user of the sessions.
     *
     * @throws org.springframework.dao.DataAccessException if the row cannot be added
     */
    @BeforeEach
    void createUser() {
        testData = new TestData(jdbcTemplate, userTransaction);
        user = testData.createUser();
    }

    /**
     * Removes the user of the test, with the sessions.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    @AfterEach
    void deleteUsers() {
        testData.deleteUsers();
    }

    /**
     * Checks that saving a new session only inserts: a second one with the same hash is refused, and
     * does not change the stored one.
     *
     * @throws AssertionError if the second one is saved, or the first changes
     */
    @Test
    void auth6ASecondSessionWithTheSameHashIsRefused() {
        byte[] tokenHash = hash(UUID.randomUUID().toString());
        loginSessionRepository.save(new LoginSession(tokenHash, user, TIME));
        LoginSession second = new LoginSession(tokenHash.clone(), user, TIME.plusSeconds(60));

        assertThatThrownBy(() -> loginSessionRepository.save(second))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(storedSeconds("last_used_at", tokenHash)).isEqualTo(TIME.getEpochSecond());
    }

    /**
     * Checks that noting the use of a session that was removed after it was read does nothing.
     *
     * @throws AssertionError if it fails
     */
    @Test
    void auth6ASessionRemovedMeanwhileCanStillBeNotedAsUsed() {
        byte[] tokenHash = hash(testData.createSession(user));

        assertThatCode(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            loginSessionRepository.findByTokenHashAndLastUsedAtGreaterThanEqual(tokenHash, Instant.EPOCH)
                    .orElseThrow();
            CompletableFuture.runAsync(() ->
                    jdbcTemplate.update("DELETE FROM login_session WHERE user_id = ?", user)).join();

            loginSessionRepository.updateLastUsed(tokenHash, TIME);
        })).doesNotThrowAnyException();
    }

    /**
     * Checks that ending a session that has ended already does nothing.
     *
     * @throws AssertionError if it fails
     */
    @Test
    void auth6ASessionCanBeEndedTwice() {
        String token = testData.createSession(user);

        sessionService.end(token);

        assertThatCode(() -> sessionService.end(token)).doesNotThrowAnyException();
        assertThat(sessionService.use(token)).isEmpty();
    }

    /**
     * Checks that a time is stored as the same moment whatever the time zone of Java is.
     *
     * @throws AssertionError if the database or the repository gives another moment
     */
    @Test
    void auth6TimesDoNotDependOnTheTimeZone() {
        byte[] tokenHash = hash(UUID.randomUUID().toString());
        TimeZone before = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Chatham"));
            loginSessionRepository.save(new LoginSession(tokenHash, user, TIME));

            assertThat(storedSeconds("created_at", tokenHash)).isEqualTo(TIME.getEpochSecond());
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
            assertThat(loginSessionRepository.findByTokenHashAndLastUsedAtGreaterThanEqual(tokenHash, TIME))
                    .hasValueSatisfying(session -> assertThat(session.getLastUsedAt()).isEqualTo(TIME));
        } finally {
            TimeZone.setDefault(before);
        }
    }

    /**
     * Reads a time of a session as the database has it.
     *
     * @param column    the column of the time
     * @param tokenHash the hash of the session's token
     * @return the whole seconds since 1970 in UTC
     * @throws org.springframework.dao.DataAccessException if there is no such session
     */
    private long storedSeconds(String column, byte[] tokenHash) {
        return jdbcTemplate.queryForObject(
                "SELECT floor(extract(epoch FROM " + column + "))::bigint FROM login_session WHERE token_hash = ?",
                Long.class, (Object) tokenHash);
    }

    /**
     * Hashes a token as the server stores it.
     *
     * @param token the token
     * @return the SHA-256 of its text
     * @throws IllegalStateException if Java has no SHA-256
     */
    private static byte[] hash(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
