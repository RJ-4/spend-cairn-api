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

    /** The address of the endpoint. */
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
}
