package io.github.rj_4.spendcairn.common;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs database work for one user. It names the user to PostgreSQL for one transaction, so that
 * row-level security shows and accepts only that user's rows (SEC-1, design section 3.1). Outside
 * such a transaction no expenses are visible. Repositories and {@code JdbcTemplate} both use the
 * transaction's connection.
 */
@Component
public class UserTransaction {

    private final TransactionTemplate transactionTemplate;
    private final JdbcTemplate jdbcTemplate;

    /**
     * Creates the runner.
     *
     * @param transactionManager starts, commits and rolls back the transactions
     * @param jdbcTemplate       sets the user, on the same connection as the transaction
     *
     * Throws no exceptions.
     */
    public UserTransaction(PlatformTransactionManager transactionManager, JdbcTemplate jdbcTemplate) {
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Starts a transaction, sets its user, runs the work and commits. If the work throws, the
     * transaction is rolled back.
     *
     * <p>A call inside a running transaction is refused. It would join that transaction and change
     * its user.
     *
     * @param <T>    the type of the result
     * @param userId the user whose rows the work may see and write
     * @param work   the database work, run on the calling thread
     * @return what the work returned, which may be null
     * @throws NullPointerException  if {@code userId} or {@code work} is null
     * @throws IllegalStateException if a transaction is already active
     * @throws RuntimeException      if the work throws it, or if the database or the transaction
     *                               fails
     */
    public <T> T execute(UUID userId, Supplier<T> work) {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(work, "work");
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("A transaction is already active, so its user cannot be changed");
        }
        return transactionTemplate.execute(status -> {
            // True makes the setting end with the transaction, so a reused connection has no user.
            jdbcTemplate.queryForObject("select set_config('app.user_id', ?, true)", String.class, userId.toString());
            return work.get();
        });
    }
}
