package io.github.rj_4.spendcairn.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rj_4.spendcairn.LocalHttp;
import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.user.service.AccountService;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Deleting the own account, {@code DELETE /api/v1/me} (PROF-3). The rows of a user are found in every
 * table of the database, whose names are read from its catalog, so that a later table cannot be
 * forgotten.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccountDeletionTest {

    private static final String ME = "/api/v1/me";
    private static final String EXPENSES = "/api/v1/expenses";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    @Autowired
    private Flyway flyway;

    @Autowired
    private AccountService accountService;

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
     * No table holds a row of a deleted user, and another user's rows stay as they are. A table without
     * a row of the user before the deletion fails the test: {@link #createUserWithRows} must then make
     * one, so that the deletion is checked for it too.
     *
     * @throws Exception if a request fails
     */
    @Test
    void prof3DeletionRemovesEveryRowOfTheUserAndNoOthers() throws Exception {
        UUID deleted = createUserWithRows();
        UUID kept = createUserWithRows();
        String authorization = accepted(deleted);
        Map<String, List<String>> keptRows = rowsOf(kept);
        assertThat(rowsOf(deleted)).allSatisfy((table, rows) -> assertThat(rows).as(table).isNotEmpty());

        assertThat(delete(authorization).statusCode()).isEqualTo(204);

        assertThat(rowsOf(deleted)).allSatisfy((table, rows) -> assertThat(rows).as(table).isEmpty());
        assertThat(rowsOf(kept)).isEqualTo(keptRows);
    }

    /**
     * Every session of a deleted user is refused, also one that did not make the deletion.
     *
     * @throws Exception if a request fails
     */
    @Test
    void prof3EverySessionOfTheUserEnds() throws Exception {
        UUID user = testData.createUser();
        String first = accepted(user);
        String second = accepted(user);

        assertThat(delete(first).statusCode()).isEqualTo(204);

        for (String authorization : List.of(first, second)) {
            for (String path : List.of(ME, EXPENSES)) {
                HttpResponse<String> answer = LocalHttp.get(port, path, authorization);

                assertThat(answer.statusCode()).as(path).isEqualTo(401);
                assertThat(answer.body()).contains("UNAUTHENTICATED");
            }
            assertThat(delete(authorization).statusCode()).isEqualTo(401);
        }
    }

    /**
     * A user who never accepted the privacy notice can delete the account.
     *
     * @throws Exception if a request fails
     */
    @Test
    void prof3WorksWithoutAnAcceptedNotice() throws Exception {
        UUID user = testData.createUser();

        assertThat(delete("Bearer " + testData.createSession(user)).statusCode()).isEqualTo(204);

        assertThat(rowsOf(user).values()).allSatisfy(rows -> assertThat(rows).isEmpty());
    }

    /**
     * An expense that is added while the account is being deleted is refused as the request of an ended
     * session, and leaves no row.
     *
     * @throws Exception if a request fails
     */
    @Test
    void prof3AnExpenseAddedDuringTheDeletionIsRefused() throws Exception {
        UUID user = testData.createUser();
        String authorization = accepted(user);
        String expense = """
                {"id": "%s", "date": "2026-01-15", "description": "Test expense", "paymentMode": "UPI",
                 "billAmount": "500"}""".formatted(UUID.randomUUID());

        HttpResponse<String> answer = sendWhileDeletionIsOpen(user,
                () -> LocalHttp.post(port, EXPENSES, expense, authorization));

        assertThat(answer.statusCode()).isEqualTo(401);
        assertThat(rowsOf(user).values()).allSatisfy(rows -> assertThat(rows).isEmpty());
    }

    /**
     * An edit that arrives while the account is being deleted is refused as the request of an ended
     * session. It waits for the deletion before it touches the expense: the other order could leave the
     * two waiting for each other.
     *
     * @throws Exception if a request fails
     */
    @Test
    void prof3AnEditDuringTheDeletionIsRefused() throws Exception {
        UUID user = testData.createUser();
        String authorization = accepted(user);
        UUID expenseId = testData.createExpense(user);

        HttpResponse<String> answer = sendWhileDeletionIsOpen(user, () -> LocalHttp.patch(port,
                EXPENSES + "/" + expenseId, "{\"version\": 0, \"category\": \"DINING\"}", authorization));

        assertThat(answer.statusCode()).isEqualTo(401);
        assertThat(rowsOf(user).values()).allSatisfy(rows -> assertThat(rows).isEmpty());
    }

    /**
     * A collection added or renamed while the account is being deleted is refused as the request of a
     * session that has ended, and leaves nothing.
     *
     * @throws Exception if a request fails
     */
    @Test
    void prof3ACollectionWrittenDuringTheDeletionIsRefused() throws Exception {
        UUID adding = testData.createUser();
        String addingAuthorization = accepted(adding);
        String collection = "{\"id\": \"" + UUID.randomUUID() + "\", \"name\": \"Test collection\"}";

        HttpResponse<String> added = sendWhileDeletionIsOpen(adding,
                () -> LocalHttp.post(port, "/api/v1/collections", collection, addingAuthorization));

        assertThat(added.statusCode()).isEqualTo(401);
        assertThat(rowsOf(adding).values()).allSatisfy(rows -> assertThat(rows).isEmpty());

        UUID renaming = testData.createUser();
        String renamingAuthorization = accepted(renaming);
        UUID collectionId = testData.createCollection(renaming, "Test collection");

        HttpResponse<String> renamed = sendWhileDeletionIsOpen(renaming, () -> LocalHttp.patch(port,
                "/api/v1/collections/" + collectionId, "{\"name\": \"Changed\"}", renamingAuthorization));

        assertThat(renamed.statusCode()).isEqualTo(401);
        assertThat(rowsOf(renaming).values()).allSatisfy(rows -> assertThat(rows).isEmpty());

        UUID ticking = testData.createUser();
        String tickingAuthorization = accepted(ticking);
        String membership = "/api/v1/collections/" + testData.createCollection(ticking, "Test collection")
                + "/expenses/" + testData.createExpense(ticking);

        HttpResponse<String> ticked = sendWhileDeletionIsOpen(ticking,
                () -> LocalHttp.send(port, "PUT", membership, tickingAuthorization));

        assertThat(ticked.statusCode()).isEqualTo(401);
        assertThat(rowsOf(ticking).values()).allSatisfy(rows -> assertThat(rows).isEmpty());
    }

    /**
     * A second deletion that runs at the same moment as the first succeeds too.
     *
     * @throws Exception if a request fails
     */
    @Test
    void prof3ASecondDeletionAtTheSameMomentSucceeds() throws Exception {
        UUID user = testData.createUser();
        String authorization = accepted(user);

        HttpResponse<String> answer = sendWhileDeletionIsOpen(user, () -> delete(authorization));

        assertThat(answer.statusCode()).isEqualTo(204);
    }

    /**
     * A deletion that arrives while an expense is being stored waits for it, and removes it too.
     *
     * @throws Exception if a request fails
     */
    @Test
    void prof3AnExpenseStoredDuringTheDeletionIsRemovedToo() throws Exception {
        UUID user = testData.createUser();
        String authorization = accepted(user);

        try (ExecutorService executorService = Executors.newSingleThreadExecutor()) {
            Future<HttpResponse<String>> sent = userTransaction.execute(user, () -> {
                testData.insertExpense(UUID.randomUUID(), user, "500", "500", "0", null);
                Future<HttpResponse<String>> answer = executorService.submit(() -> delete(authorization));
                awaitAStatementThatWaitsForThisTransaction();
                return answer;
            });

            assertThat(sent.get(5, TimeUnit.SECONDS).statusCode()).isEqualTo(204);
        }
        assertThat(rowsOf(user).values()).allSatisfy(rows -> assertThat(rows).isEmpty());
    }

    /**
     * A change of the display name that meets the deletion of the account is refused as the request of an
     * ended session.
     *
     * @throws Exception if a request fails
     */
    @Test
    void prof3AChangeOfTheNameDuringTheDeletionIsRefused() throws Exception {
        UUID user = testData.createUser();
        String authorization = accepted(user);

        HttpResponse<String> answer = sendWhileDeletionIsOpen(user,
                () -> LocalHttp.patch(port, ME, "{\"displayName\": \"Changed\"}", authorization));

        assertThat(answer.statusCode()).isEqualTo(401);
        assertThat(answer.body()).contains("UNAUTHENTICATED");
        assertThat(rowsOf(user).values()).allSatisfy(rows -> assertThat(rows).isEmpty());
    }

    /**
     * A request that meets the deletion while the use of its session is noted, because the session was
     * idle for more than 5 minutes, is refused as one of an ended session.
     *
     * @throws Exception if a request fails
     */
    @Test
    void prof3ARequestOfAnIdleSessionDuringTheDeletionIsUnauthenticated() throws Exception {
        UUID user = testData.createUser();
        String authorization = accepted(user);
        jdbcTemplate.update("UPDATE login_session SET last_used_at = now() - interval '6 minutes' WHERE user_id = ?",
                user);

        HttpResponse<String> answer = sendWhileDeletionIsOpen(user,
                () -> LocalHttp.get(port, EXPENSES, authorization));

        assertThat(answer.statusCode()).isEqualTo(401);
        assertThat(answer.body()).contains("UNAUTHENTICATED");
    }

    /**
     * A request that reads the profile after the account was deleted, because its session was checked
     * just before, is refused as one of an ended session.
     *
     * Throws no exceptions.
     */
    @Test
    void prof3TheProfileOfADeletedAccountIsUnauthenticated() {
        UUID user = testData.createUser();
        accountService.delete(user);

        assertThatThrownBy(() -> accountService.profileOf(user))
                .isInstanceOfSatisfying(ApiException.class,
                        refusal -> assertThat(refusal.status()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }

    /**
     * Creates a made-up user with a row in every table that holds data of users.
     *
     * @return the ID of the user
     * @throws org.springframework.dao.DataAccessException if a row cannot be added
     */
    private UUID createUserWithRows() {
        UUID user = testData.createUser();
        jdbcTemplate.update("INSERT INTO user_identity (provider, subject, user_id, email) VALUES ('GOOGLE', ?, ?, ?)",
                UUID.randomUUID().toString(), user, "test@example.com");
        testData.createSession(user);
        testData.putInCollection(user, testData.createCollection(user, "Test collection"),
                testData.createExpense(user));
        return user;
    }

    /**
     * Finds the rows of every table that hold the ID of a user, in whatever column. It reads as the owner
     * of the tables, who also sees what row-level security hides.
     *
     * @param user the user
     * @return for each table of the application, its rows with the ID, as text and in a fixed order
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    private Map<String, List<String>> rowsOf(UUID user) {
        JdbcTemplate ownerJdbcTemplate = new JdbcTemplate(flyway.getConfiguration().getDataSource());
        List<String> tables = ownerJdbcTemplate.queryForList("""
                SELECT quote_ident(table_name) FROM information_schema.tables
                WHERE table_schema = current_schema() AND table_type = 'BASE TABLE'
                  AND table_name <> 'flyway_schema_history'
                """, String.class);
        assertThat(tables).contains("app_user", "user_identity", "login_session", "expense", "collection",
                "collection_expense");
        Map<String, List<String>> rows = new LinkedHashMap<>();
        for (String table : tables) {
            rows.put(table, ownerJdbcTemplate.queryForList("SELECT t::text FROM " + table
                    + " t WHERE t::text LIKE ? ORDER BY 1", String.class, "%" + user + "%"));
        }
        return rows;
    }

    /**
     * Sends a request while a deletion of the account is done but not committed, waits until the request
     * waits for it, and commits.
     *
     * @param user    the account that is deleted
     * @param request sends the request and gives its answer
     * @return the answer
     * @throws Exception if the request fails or does not end
     */
    private HttpResponse<String> sendWhileDeletionIsOpen(UUID user,
            java.util.concurrent.Callable<HttpResponse<String>> request) throws Exception {
        try (ExecutorService executorService = Executors.newSingleThreadExecutor()) {
            Future<HttpResponse<String>> sent = userTransaction.execute(user, () -> {
                jdbcTemplate.update("DELETE FROM app_user WHERE id = ?", user);
                Future<HttpResponse<String>> answer = executorService.submit(request);
                awaitAStatementThatWaitsForThisTransaction();
                return answer;
            });
            return sent.get(5, TimeUnit.SECONDS);
        }
    }

    /**
     * Waits until a statement of another connection waits for the running transaction.
     *
     * @throws AssertionError        if none does within 3 seconds
     * @throws IllegalStateException if the thread is interrupted
     */
    private void awaitAStatementThatWaitsForThisTransaction() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        // A transaction keeps what it first read of pg_stat_activity, so that is cleared before each look.
        while (jdbcTemplate.queryForObject("SELECT count(*) FROM pg_stat_activity "
                + "WHERE pg_backend_pid() = ANY (pg_blocking_pids(pid))", Integer.class) == 0) {
            assertThat(System.nanoTime()).as("a statement that waits").isLessThan(deadline);
            jdbcTemplate.execute("SELECT pg_stat_clear_snapshot()");
            try {
                Thread.sleep(20);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(interrupted);
            }
        }
    }

    /**
     * Logs a user in and accepts the privacy notice for them.
     *
     * @param user the account
     * @return the {@code Authorization} header of the new session
     * @throws IOException          if a request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private String accepted(UUID user) throws IOException, InterruptedException {
        String header = "Bearer " + testData.createSession(user);
        String acceptance = "{\"version\": " + LocalHttp.noticeVersion(port) + ", \"adult\": true}";
        assertThat(LocalHttp.post(port, ME + "/notice-acceptance", acceptance, header).statusCode()).isEqualTo(204);
        return header;
    }

    /**
     * Asks for the deletion of the account of a session.
     *
     * @param authorization the {@code Authorization} header
     * @return the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private HttpResponse<String> delete(String authorization) throws IOException, InterruptedException {
        return LocalHttp.send(port, "DELETE", ME, authorization);
    }
}
