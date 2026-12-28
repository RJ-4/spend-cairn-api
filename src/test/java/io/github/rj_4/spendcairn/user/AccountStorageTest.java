package io.github.rj_4.spendcairn.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.user.entity.UserIdentity;
import io.github.rj_4.spendcairn.user.entity.UserIdentityKey;
import io.github.rj_4.spendcairn.user.repository.AppUserRepository;
import io.github.rj_4.spendcairn.user.repository.UserIdentityRepository;
import io.github.rj_4.spendcairn.user.service.AccountService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** How accounts and their logins are stored, against the real PostgreSQL. */
@SpringBootTest
class AccountStorageTest {

    private static final String GOOGLE = "GOOGLE";

    @Autowired
    private AccountService accountService;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private UserIdentityRepository userIdentityRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    private final List<UUID> accounts = new ArrayList<>();

    /**
     * Removes the accounts that a test created, with their logins.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    @AfterEach
    void deleteAccounts() {
        accounts.forEach(userId -> jdbcTemplate.update("DELETE FROM app_user WHERE id = ?", userId));
    }

    /**
     * Checks that the lock of a login is held until the transaction that finds or creates its account
     * ends, so that another first login of the same person waits.
     *
     * @throws AssertionError if another connection gets the lock before the end, or not after it
     */
    @Test
    void auth2TheLoginStaysLockedUntilTheAccountIsStored() {
        String subject = newSubject();
        Supplier<Boolean> anotherConnectionGetsTheLock = () -> elsewhere(() -> jdbcTemplate.queryForObject(
                "SELECT pg_try_advisory_xact_lock(hashtextextended(?, 0))", Boolean.class, GOOGLE + ":" + subject));

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            accounts.add(accountService.findOrCreateGoogleAccount(subject, "made.up@example.com", "Test Person"));

            assertThat(anotherConnectionGetsTheLock.get()).isFalse();
        });

        assertThat(anotherConnectionGetsTheLock.get()).isTrue();
    }

    /**
     * Checks that the lock is refused outside a transaction, where it would end at once.
     *
     * @throws AssertionError if the call runs
     */
    @Test
    void auth2ALoginCannotBeLockedOutsideATransaction() {
        assertThatThrownBy(() -> userIdentityRepository.lockLogin(GOOGLE, newSubject()))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    /**
     * Checks that saving a new login only inserts: a second one with the same key is refused, and does
     * not change the stored one.
     *
     * @throws AssertionError if the second one is saved, or the first changes
     */
    @Test
    void auth2ASecondLoginWithTheSameKeyIsRefused() {
        String subject = newSubject();
        accounts.add(accountService.findOrCreateGoogleAccount(subject, "first@example.com", "Test Person"));
        UserIdentity second = new UserIdentity(new UserIdentityKey(GOOGLE, subject), accounts.getFirst(),
                "second@example.com");

        assertThatThrownBy(() -> userIdentityRepository.save(second))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbcTemplate.queryForObject("SELECT email FROM user_identity WHERE subject = ?", String.class,
                subject))
                .isEqualTo("first@example.com");
    }

    /**
     * Checks that accepting the notice writes only the acceptance: a block made after the account was
     * read, in the same transaction, stays.
     *
     * @throws AssertionError if the account is active again, or the acceptance is not stored
     */
    @Test
    void adm4AcceptingTheNoticeDoesNotUndoABlockMadeAtTheSameMoment() {
        UUID userId = createUser();
        int version = accountService.currentNotice().version();

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            appUserRepository.findById(userId).orElseThrow();
            elsewhere(() -> jdbcTemplate.update("UPDATE app_user SET status = 'BLOCKED' WHERE id = ?", userId));

            accountService.acceptNotice(userId, version, true);
        });

        assertThat(jdbcTemplate.queryForMap("SELECT status, notice_version FROM app_user WHERE id = ?", userId))
                .containsEntry("status", "BLOCKED")
                .containsEntry("notice_version", version);
    }

    /**
     * Checks that an acceptance of an account that was removed meanwhile does nothing.
     *
     * @throws AssertionError if it fails
     */
    @Test
    void auth5AnAcceptanceOfARemovedAccountDoesNothing() {
        int version = accountService.currentNotice().version();

        assertThatCode(() -> accountService.acceptNotice(UUID.randomUUID(), version, true))
                .doesNotThrowAnyException();
    }

    /**
     * Adds an account that is removed after the test.
     *
     * @return its ID
     * @throws org.springframework.dao.DataAccessException if the row cannot be added
     */
    private UUID createUser() {
        UUID userId = new TestData(jdbcTemplate, userTransaction).createUser();
        accounts.add(userId);
        return userId;
    }

    /**
     * Gives a made-up ID of a Google user.
     *
     * @return the ID, new each time
     *
     * Throws no exceptions.
     */
    private static String newSubject() {
        return "storage-test-" + UUID.randomUUID();
    }

    /**
     * Runs work on another thread, so that it has a connection of its own and is outside the running
     * transaction.
     *
     * @param <T>  the type of the result
     * @param work the work
     * @return what the work returned
     * @throws java.util.concurrent.CompletionException if the work throws
     */
    private static <T> T elsewhere(Supplier<T> work) {
        return CompletableFuture.supplyAsync(work).join();
    }
}
