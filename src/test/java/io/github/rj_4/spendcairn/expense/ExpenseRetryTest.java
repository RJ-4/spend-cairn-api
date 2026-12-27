package io.github.rj_4.spendcairn.expense;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;

/** An ID that is sent again (EXP-10): a retry, another expense under the same ID, or another user's. */
class ExpenseRetryTest extends ExpenseApiTestBase {

    /**
     * The same request again answers 200 with the stored expense and changes nothing.
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp10TheSameRequestAgainCreatesOneExpense() throws Exception {
        Map<String, Object> request = full();
        JsonNode first = body(201, add(request));
        String row = row(request.get("id"));

        assertThat(body(200, add(request))).isEqualTo(first);
        assertThat(row(request.get("id"))).isEqualTo(row);
    }

    /**
     * A retry is the same request when its values are the stored ones after the defaults and the
     * trimming, with amounts compared by value.
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp10ValuesAreComparedAfterDefaultsAndTrimming() throws Exception {
        Map<String, Object> request = request();
        JsonNode first = body(201, add(request));
        Map<String, Object> written = with(with(with(with(with(request, "billAmount", "500.00"),
                "paidAmount", "0500.0"), "expectedBackAmount", "0"), "description", "  Test expense "), "notes", "  ");
        written.put("id", request.get("id").toString().toUpperCase());

        assertThat(body(200, add(written))).isEqualTo(first);
    }

    /**
     * Another value under the same ID is refused, and the stored expense stays.
     *
     * @param field the field that differs
     * @param value its other value
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource({"date, 2026-01-14", "description, Other text", "notes, Other notes", "paymentMode, CASH",
            "billAmount, 3000.01", "paidAmount, 2999", "expectedBackAmount, 1999", "repaymentStatus, RECEIVED",
            "category, GROCERIES"})
    void exp10AnotherValueUnderTheSameIdIsAConflict(String field, String value) throws Exception {
        Map<String, Object> request = full();
        body(201, add(request));
        String row = row(request.get("id"));

        JsonNode problem = body(409, add(with(request, field, value)));

        assertThat(problem.get("code").asString()).isEqualTo("EXPENSE_ID_CONFLICT");
        assertThat(row(request.get("id"))).isEqualTo(row);
    }

    /**
     * A field that was stored and is left out of a retry makes it another request.
     *
     * @param field the field that is left out
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource({"notes", "paidAmount", "expectedBackAmount", "category"})
    void exp10ALeftOutValueUnderTheSameIdIsAConflict(String field) throws Exception {
        Map<String, Object> request = with(full(), "repaymentStatus", null);
        body(201, add(request));

        assertThat(add(with(request, field, null)).statusCode()).isEqualTo(409);
    }

    /**
     * A retry without a category matches the category that nobody or the AI chose, because the AI may
     * fill one in between the two requests. A retry that sends a category does not match it (CAT-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp10Cat1ARetryWithoutACategoryMatchesOneThatTheUserDidNotChoose() throws Exception {
        Map<String, Object> request = request();
        body(201, add(request));

        assertThat(add(with(request, "category", "OTHER")).statusCode()).isEqualTo(409);

        userTransaction.execute(userId, () -> jdbcTemplate.update(
                "UPDATE expense SET category = 'DINING', category_source = 'AI' WHERE id = ?::uuid",
                request.get("id")));

        assertThat(body(200, add(request)).get("category").asString()).isEqualTo("DINING");
        assertThat(add(with(request, "category", "DINING")).statusCode()).isEqualTo(409);
    }

    /**
     * Another user who sends the ID of an expense gets the refusal that the owner gets for other values,
     * with none of the expense's data, and changes nothing (SEC-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1Exp10AnotherUsersIdIsAConflictThatShowsNothing() throws Exception {
        Map<String, Object> request = with(full(), "description", "Text of the first user");
        body(201, add(request));
        String row = row(request.get("id"));
        UUID other = testData.createUser();
        String otherAuthorization = accepted(other);

        // The same values, and then other values.
        HttpResponse<String> same = add(request, otherAuthorization);
        HttpResponse<String> different = add(with(request, "billAmount", "4000"), otherAuthorization);
        HttpResponse<String> own = add(with(request, "billAmount", "4000"));

        assertThat(List.of(same.statusCode(), different.statusCode(), own.statusCode())).containsOnly(409);
        assertThat(same.body()).isEqualTo(own.body()).doesNotContain("first user", "3000", "Notes of");
        assertThat(different.body()).isEqualTo(own.body());
        assertThat(stored(other, request.get("id"))).isZero();
        assertThat(row(request.get("id"))).isEqualTo(row);
    }

    /**
     * Two requests that arrive together create one expense, and both succeed. It is tried many times,
     * because what happens depends on which is first.
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp10TwoIdenticalRequestsAtTheSameMomentCreateOneExpense() throws Exception {
        for (int round = 0; round < 20; round++) {
            Map<String, Object> request = request();

            List<HttpResponse<String>> answers = together(request, request);

            assertThat(answers).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(201, 200);
            assertThat(answers.get(0).body()).isEqualTo(answers.get(1).body());
            assertThat(stored(userId, request.get("id"))).isOne();
        }
    }

    /**
     * Of two requests with the same ID and other values that arrive together, one creates the expense and
     * the other is refused.
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp10TwoDifferentRequestsWithOneIdAtTheSameMomentAreNotBothTaken() throws Exception {
        for (int round = 0; round < 10; round++) {
            Map<String, Object> request = request();

            List<HttpResponse<String>> answers = together(request, with(request, "billAmount", "600"));

            assertThat(answers).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(201, 409);
            assertThat(stored(userId, request.get("id"))).isOne();
        }
    }

    /**
     * A request that arrives while an identical one has inserted its row and not yet committed waits for
     * it, and answers 200. The test holds the first transaction open itself, so that this order is
     * certain.
     *
     * @throws Exception if the request fails
     */
    @Test
    void exp10ARequestWaitsForAnIdenticalOneThatIsNotCommittedYet() throws Exception {
        Map<String, Object> request = request();
        UUID expenseId = UUID.fromString(request.get("id").toString());

        try (ExecutorService executorService = Executors.newSingleThreadExecutor()) {
            Future<HttpResponse<String>> second = userTransaction.execute(userId, () -> {
                testData.insertExpense(expenseId, userId, "500", "500", "0", null);
                Future<HttpResponse<String>> sent = executorService.submit(() -> add(request));
                awaitAWaitingStatement();
                return sent;
            });

            assertThat(body(200, second.get(5, TimeUnit.SECONDS)).get("id").asString())
                    .isEqualTo(expenseId.toString());
        }
        assertThat(stored(userId, request.get("id"))).isOne();
    }

    /**
     * Gives a request with every field.
     *
     * @return a shared expense of 3000 rupees with notes and a chosen category
     *
     * Throws no exceptions.
     */
    private static Map<String, Object> full() {
        Map<String, Object> request = with(with(request(), "billAmount", "3000"), "paidAmount", "2500");
        request.put("expectedBackAmount", "2000");
        request.put("repaymentStatus", "PENDING");
        request.put("notes", "Notes of the expense");
        request.put("category", "DINING");
        return request;
    }

    /**
     * Reads a stored expense of the test's user as text, with the times it was written.
     *
     * @param id the ID of the expense
     * @return the whole row
     * @throws org.springframework.dao.DataAccessException if there is no such expense
     */
    private String row(Object id) {
        return userTransaction.execute(userId, () -> jdbcTemplate.queryForObject(
                "SELECT expense::text FROM expense WHERE id = ?::uuid", String.class, id));
    }

    /**
     * Sends two requests of the test's user from two threads that start together.
     *
     * @param first  one request
     * @param second the other
     * @return both answers, in the order of the requests
     * @throws Exception if a request fails or takes too long
     */
    private List<HttpResponse<String>> together(Map<String, Object> first, Map<String, Object> second)
            throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(2);
        try (ExecutorService executorService = Executors.newFixedThreadPool(2)) {
            List<Future<HttpResponse<String>>> sent = List.of(first, second).stream()
                    .map(request -> executorService.submit(() -> {
                        barrier.await(5, TimeUnit.SECONDS);
                        return add(request);
                    }))
                    .toList();
            return List.of(sent.get(0).get(10, TimeUnit.SECONDS), sent.get(1).get(10, TimeUnit.SECONDS));
        }
    }

    /**
     * Waits until some statement in the database waits for a lock, which here is the second insert.
     *
     * @throws AssertionError        if none does within 3 seconds
     * @throws IllegalStateException if the thread is interrupted
     */
    private void awaitAWaitingStatement() {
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
