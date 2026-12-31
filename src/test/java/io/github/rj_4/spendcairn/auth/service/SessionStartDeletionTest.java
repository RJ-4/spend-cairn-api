package io.github.rj_4.spendcairn.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.common.UserTransaction;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/** A session is started at the moment its account is deleted (PROF-3). */
@SpringBootTest
class SessionStartDeletionTest {

    @Autowired
    private SessionService sessionService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    private TestData testData;

    /**
     * Prepares the helper that creates users.
     *
     * Throws no exceptions.
     */
    @BeforeEach
    void prepare() {
        testData = new TestData(jdbcTemplate, userTransaction);
    }

    /**
     * Removes the users that a test left.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    @AfterEach
    void deleteUsers() {
        testData.deleteUsers();
    }

    /**
     * With an ended session of the account still stored, the deletion succeeds, and the start of the new
     * session fails because the account is gone, not because the two waited for each other. The test
     * takes the lock of the account first and removes it after the start waits, as a deletion does that
     * has locked the account and has not reached its sessions.
     *
     * @throws Exception if the deletion fails or the start does not end
     */
    @Test
    void prof3ADeletionAndALoginWithAnEndedSessionDoNotWaitForEachOther() throws Exception {
        UUID user = testData.createUser();
        testData.createSession(user);
        jdbcTemplate.update("UPDATE login_session SET last_used_at = now() - interval '31 days' WHERE user_id = ?",
                user);

        try (ExecutorService executorService = Executors.newSingleThreadExecutor()) {
            Future<String> started = userTransaction.execute(user, () -> {
                jdbcTemplate.queryForList("SELECT 1 FROM app_user WHERE id = ? FOR UPDATE", user);
                Future<String> token = executorService.submit(() -> sessionService.start(user));
                awaitAStatementThatWaitsForThisTransaction();
                jdbcTemplate.update("DELETE FROM app_user WHERE id = ?", user);
                return token;
            });

            assertThatThrownBy(() -> started.get(5, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(DataIntegrityViolationException.class);
        }
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM app_user WHERE id = ?", Integer.class, user))
                .isZero();
    }

    /**
     * Waits until a statement of another connection waits for the running transaction.
     *
     * @throws AssertionError        if none does within 3 seconds
     * @throws IllegalStateException if the thread is interrupted
     */
    private void awaitAStatementThatWaitsForThisTransaction() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (jdbcTemplate.queryForObject("SELECT count(*) FROM pg_stat_activity "
                + "WHERE pg_backend_pid() = ANY (pg_blocking_pids(pid))", Integer.class) == 0) {
            assertThat(System.nanoTime()).as("a statement that waits").isLessThan(deadline);
            // A transaction keeps what it first read of pg_stat_activity until this is called.
            jdbcTemplate.execute("SELECT pg_stat_clear_snapshot()");
            try {
                Thread.sleep(20);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(interrupted);
            }
        }
    }
}
