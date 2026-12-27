package io.github.rj_4.spendcairn.expense;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.LocalHttp;
import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.common.UserTransaction;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * What the end-to-end tests of the expenses share: the running application, a user who may add
 * expenses, and the requests.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
abstract class ExpenseApiTestBase {

    /** The address of the expenses. */
    static final String EXPENSES = "/api/v1/expenses";

    final ObjectMapper objectMapper = new ObjectMapper();

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    UserTransaction userTransaction;

    TestData testData;

    /** A user with a session who has accepted the privacy notice. */
    UUID userId;

    /** The {@code Authorization} header of that user. */
    String authorization;

    /**
     * Creates the user of the test.
     *
     * @throws IOException          if the notice cannot be accepted
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    @BeforeEach
    void createUser() throws IOException, InterruptedException {
        testData = new TestData(jdbcTemplate, userTransaction);
        userId = testData.createUser();
        authorization = accepted(userId);
    }

    /**
     * Removes the users of the test with their expenses.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    @AfterEach
    void deleteUsers() {
        testData.deleteUsers();
    }

    /**
     * Logs a user in and accepts the privacy notice for them.
     *
     * @param user the account
     * @return the {@code Authorization} header of the new session
     * @throws IOException          if a request cannot be sent
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    String accepted(UUID user) throws IOException, InterruptedException {
        String header = "Bearer " + testData.createSession(user);
        String acceptance = "{\"version\": " + LocalHttp.noticeVersion(port) + ", \"adult\": true}";
        assertThat(LocalHttp.post(port, "/api/v1/me/notice-acceptance", acceptance, header).statusCode())
                .isEqualTo(204);
        return header;
    }

    /**
     * Gives the smallest request that adds an expense, with a new ID: 500 rupees by UPI.
     *
     * @return the fields of the request, which a test may change
     *
     * Throws no exceptions.
     */
    static Map<String, Object> request() {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("id", UUID.randomUUID().toString());
        request.put("date", "2026-01-15");
        request.put("description", "Test expense");
        request.put("paymentMode", "UPI");
        request.put("billAmount", "500");
        return request;
    }

    /**
     * Copies a request with one field set.
     *
     * @param request the request
     * @param field   the name of the field
     * @param value   its value in the copy
     * @return the copy
     *
     * Throws no exceptions.
     */
    static Map<String, Object> with(Map<String, Object> request, String field, Object value) {
        Map<String, Object> copy = new LinkedHashMap<>(request);
        copy.put(field, value);
        return copy;
    }

    /**
     * Sends a request to add an expense as the user of the test.
     *
     * @param request the fields of the request
     * @return the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    HttpResponse<String> add(Map<String, Object> request) throws IOException, InterruptedException {
        return add(request, authorization);
    }

    /**
     * Sends a request to add an expense with a given session.
     *
     * @param request the fields of the request
     * @param header  the {@code Authorization} header, or null to send none
     * @return the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    HttpResponse<String> add(Map<String, Object> request, String header) throws IOException, InterruptedException {
        return LocalHttp.post(port, EXPENSES, objectMapper.writeValueAsString(request), header);
    }

    /**
     * Asks for one expense as the user of the test.
     *
     * @param id the ID, as the address takes it
     * @return the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    HttpResponse<String> view(Object id) throws IOException, InterruptedException {
        return LocalHttp.get(port, EXPENSES + "/" + id, authorization);
    }

    /**
     * Sends an edit of an expense as the user of the test.
     *
     * @param id     the ID, as the address takes it
     * @param fields the version and the changed fields
     * @return the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    HttpResponse<String> edit(Object id, Map<String, Object> fields) throws IOException, InterruptedException {
        return LocalHttp.patch(port, EXPENSES + "/" + id, objectMapper.writeValueAsString(fields), authorization);
    }

    /**
     * Sends a request to delete an expense as the user of the test.
     *
     * @param id the ID, as the address takes it
     * @return the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    HttpResponse<String> delete(Object id) throws IOException, InterruptedException {
        return LocalHttp.send(port, "DELETE", EXPENSES + "/" + id, authorization);
    }

    /**
     * Reads the body of an answer after checking its status.
     *
     * @param status   the expected status
     * @param response the answer
     * @return the body
     * @throws AssertionError if the status is different
     */
    JsonNode body(int status, HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return objectMapper.readTree(response.body());
    }

    /**
     * Counts the stored expenses of a user with one ID.
     *
     * @param user the user
     * @param id   the ID, as the request sent it
     * @return 0 or 1
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    int stored(UUID user, Object id) {
        return userTransaction.execute(user, () -> jdbcTemplate.queryForObject(
                "SELECT count(*) FROM expense WHERE id = ?::uuid", Integer.class, id));
    }

    /**
     * Reads a stored expense of the test's user as text, with the times it was written.
     *
     * @param id the ID of the expense
     * @return the whole row
     * @throws org.springframework.dao.DataAccessException if there is no such expense
     */
    String row(Object id) {
        return userTransaction.execute(userId, () -> jdbcTemplate.queryForObject(
                "SELECT expense::text FROM expense WHERE id = ?::uuid", String.class, id));
    }

    /**
     * Reads the category of a stored expense of the test's user and who chose it.
     *
     * @param id the ID of the expense
     * @return both codes, with a slash between
     * @throws org.springframework.dao.DataAccessException if there is no such expense
     */
    String category(Object id) {
        return userTransaction.execute(userId, () -> jdbcTemplate.queryForObject(
                "SELECT category || '/' || category_source FROM expense WHERE id = ?::uuid", String.class, id));
    }

    /**
     * Waits until some statement in the database waits for a lock that a test holds.
     *
     * @throws AssertionError        if none does within 3 seconds
     * @throws IllegalStateException if the thread is interrupted
     */
    void awaitAWaitingStatement() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (jdbcTemplate.queryForObject("SELECT count(*) FROM pg_locks WHERE NOT granted", Integer.class) == 0) {
            assertThat(System.nanoTime()).as("a statement that waits").isLessThan(deadline);
            try {
                Thread.sleep(20);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(interrupted);
            }
        }
    }
}
