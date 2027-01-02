package io.github.rj_4.spendcairn.collection;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.LocalHttp;
import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.common.UserTransaction;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

/** Putting an expense in a collection and taking it out (COL-2, COL-11). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MembershipTest {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    private TestData testData;
    private UUID userId;
    private String authorization;

    /**
     * Creates a user who has accepted the privacy notice.
     *
     * @throws IOException          if a request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    @BeforeEach
    void createUser() throws IOException, InterruptedException {
        testData = new TestData(jdbcTemplate, userTransaction);
        userId = testData.createUser();
        authorization = "Bearer " + testData.createSession(userId);
        String acceptance = "{\"version\": " + LocalHttp.noticeVersion(port) + ", \"adult\": true}";
        assertThat(LocalHttp.post(port, "/api/v1/me/notice-acceptance", acceptance, authorization).statusCode())
                .isEqualTo(204);
    }

    /**
     * Removes the users of the test.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    @AfterEach
    void deleteUsers() {
        testData.deleteUsers();
    }

    /**
     * Each answer gives the count and the sum of the own expense after the change. Doing it again changes
     * nothing, and the expense keeps its version. An expense can be in several collections.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col11PuttingAndTakingOutGiveTheCountAndTheSum() throws Exception {
        UUID trip = testData.createCollection(userId, "Trip");
        UUID home = testData.createCollection(userId, "Home");
        // 300 paid, 100 expected back, so 200 is the own expense.
        UUID shared = testData.createExpense(userId, "300", "300", "100", "PENDING");
        UUID own = testData.createExpense(userId, "40.5", "40.5", "0", null);

        assertThat(answer("PUT", trip, shared)).isEqualTo("{\"expenseCount\":1,\"myExpenseAmount\":\"200.00\"}");
        assertThat(answer("PUT", trip, shared)).isEqualTo("{\"expenseCount\":1,\"myExpenseAmount\":\"200.00\"}");
        assertThat(answer("PUT", trip, own)).isEqualTo("{\"expenseCount\":2,\"myExpenseAmount\":\"240.50\"}");
        assertThat(answer("PUT", home, own)).isEqualTo("{\"expenseCount\":1,\"myExpenseAmount\":\"40.50\"}");
        assertThat(answer("DELETE", trip, shared)).isEqualTo("{\"expenseCount\":1,\"myExpenseAmount\":\"40.50\"}");
        assertThat(answer("DELETE", trip, shared)).isEqualTo("{\"expenseCount\":1,\"myExpenseAmount\":\"40.50\"}");
        assertThat(answer("DELETE", trip, own)).isEqualTo("{\"expenseCount\":0,\"myExpenseAmount\":\"0.00\"}");

        assertThat(userTransaction.execute(userId, () -> jdbcTemplate.queryForObject(
                "SELECT sum(version) FROM expense", Integer.class))).isZero();
    }

    /**
     * A collection or an expense that does not exist is not found, also for taking out.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col11WhatDoesNotExistIsNotFound() throws Exception {
        UUID trip = testData.createCollection(userId, "Trip");
        UUID expense = testData.createExpense(userId);

        for (String method : new String[] {"PUT", "DELETE"}) {
            assertThat(send(method, trip.toString(), UUID.randomUUID().toString()).statusCode()).isEqualTo(404);
            assertThat(send(method, UUID.randomUUID().toString(), expense.toString()).statusCode()).isEqualTo(404);
            assertThat(send(method, "abc", expense.toString()).statusCode()).isEqualTo(404);
            assertThat(send(method, trip.toString(), "abc").statusCode()).isEqualTo(404);
        }
    }

    /**
     * Deleting an expense removes it from its collections, which stay (COL-3).
     *
     * @throws Exception if a request fails
     */
    @Test
    void col3ADeletedExpenseLeavesItsCollections() throws Exception {
        UUID trip = testData.createCollection(userId, "Trip");
        UUID expense = testData.createExpense(userId);
        answer("PUT", trip, expense);

        assertThat(LocalHttp.send(port, "DELETE", "/api/v1/expenses/" + expense, authorization).statusCode())
                .isEqualTo(204);

        assertThat(userTransaction.execute(userId, () -> jdbcTemplate.queryForObject(
                "SELECT count(*) FROM collection_expense", Integer.class))).isZero();
        assertThat(LocalHttp.get(port, "/api/v1/collections/" + trip, authorization).statusCode()).isEqualTo(200);
    }

    /**
     * Makes a change of a membership and checks that it is answered.
     *
     * @param method     {@code PUT} or {@code DELETE}
     * @param collection the collection
     * @param expense    the expense
     * @return the body of the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private String answer(String method, UUID collection, UUID expense) throws IOException, InterruptedException {
        HttpResponse<String> response = send(method, collection.toString(), expense.toString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return response.body();
    }

    /**
     * Asks for a change of a membership of the test's user.
     *
     * @param method     {@code PUT} or {@code DELETE}
     * @param collection the ID of the collection
     * @param expense    the ID of the expense
     * @return the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private HttpResponse<String> send(String method, String collection, String expense)
            throws IOException, InterruptedException {
        return LocalHttp.send(port, method, "/api/v1/collections/" + collection + "/expenses/" + expense,
                authorization);
    }
}
