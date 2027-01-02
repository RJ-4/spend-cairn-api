package io.github.rj_4.spendcairn.expense;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.LocalHttp;
import java.io.IOException;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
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
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** Editing an expense through the API: the changed fields, the money rules and the version (EXP-6, EXP-7). */
class ExpenseEditTest extends ExpenseApiTestBase {

    /**
     * Every field can be changed at once. The answer and a later view show the new values, the version is
     * 1 higher, the chosen category is the user's and the time of the change is set (EXP-6, CAT-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp6EveryFieldCanBeChanged() throws Exception {
        Object id = added(request());
        Map<String, Object> changes = version(0);
        changes.put("date", "2025-12-31");
        changes.put("description", "  Changed expense ");
        changes.put("notes", "New notes");
        changes.put("paymentMode", "CASH");
        changes.put("billAmount", "3000");
        changes.put("paidAmount", "2500.50");
        changes.put("expectedBackAmount", "2000");
        changes.put("repaymentStatus", "RECEIVED");
        changes.put("category", "TRAVEL");

        JsonNode edited = body(200, edit(id, changes));

        assertThat(edited).isEqualTo(objectMapper.readTree("""
                {"id": "%s", "date": "2025-12-31", "description": "Changed expense", "notes": "New notes",
                 "paymentMode": "CASH", "billAmount": "3000.00", "paidAmount": "2500.50",
                 "expectedBackAmount": "2000.00", "repaymentStatus": "RECEIVED", "myExpenseAmount": "500.50",
                 "pendingBackAmount": "0.00", "category": "TRAVEL", "version": 1, "collections": []}
                """.formatted(id)));
        assertThat(body(200, view(id))).isEqualTo(edited);
        assertThat(category(id)).isEqualTo("TRAVEL/USER");
        Boolean timeSet = userTransaction.execute(userId, () -> jdbcTemplate.queryForObject(
                "SELECT updated_at > created_at FROM expense WHERE id = ?::uuid", Boolean.class, id));
        assertThat(timeSet).isTrue();
    }

    /**
     * Only the sent field changes. A field sent as null counts as not sent, and unknown fields, an ID
     * included, are ignored (EXP-6).
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp6OnlyTheSentFieldsChange() throws Exception {
        Map<String, Object> request = shared();
        ObjectNode before = (ObjectNode) body(201, add(request));
        Map<String, Object> changes = with(version(0), "description", "Changed expense");
        changes.put("date", null);
        changes.put("billAmount", null);
        changes.put("repaymentStatus", null);
        changes.put("id", UUID.randomUUID().toString());
        changes.put("userId", UUID.randomUUID().toString());
        changes.put("myExpenseAmount", "1");

        JsonNode edited = body(200, edit(request.get("id"), changes));

        before.put("description", "Changed expense");
        before.put("version", 1);
        assertThat(edited).isEqualTo(before);
    }

    /**
     * An edit of nothing but the version is taken, and raises the version by 1 each time (EXP-7).
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp7EachAcceptedEditRaisesTheVersionByOne() throws Exception {
        Object id = added(request());

        assertThat(body(200, edit(id, version(0))).get("version").asInt()).isOne();
        assertThat(body(200, edit(id, version(1))).get("version").asInt()).isEqualTo(2);
    }

    /**
     * Blank notes remove the notes.
     *
     * @param notes the blank text
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"", " \n "})
    void exp6BlankNotesRemoveTheNotes(String notes) throws Exception {
        Object id = added(with(request(), "notes", "Old notes"));

        assertThat(body(200, edit(id, with(version(0), "notes", notes))).get("notes").isNull()).isTrue();
    }

    /**
     * A later change of the repayment status never changes the expense date. The database works out the
     * own expense and the pending amount again (MON-5, MON-6, MON-7).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon7AStatusChangeKeepsTheExpenseDate() throws Exception {
        Object id = added(shared());

        JsonNode received = body(200, edit(id, with(version(0), "repaymentStatus", "RECEIVED")));
        JsonNode givenUp = body(200, edit(id, with(version(1), "repaymentStatus", "NOT_COMING_BACK")));

        assertThat(List.of(received.get("date").asString(), givenUp.get("date").asString()))
                .containsOnly("2026-01-15");
        assertThat(received.get("myExpenseAmount").asString()).isEqualTo("1000.00");
        assertThat(received.get("pendingBackAmount").asString()).isEqualTo("0.00");
        assertThat(givenUp.get("myExpenseAmount").asString()).isEqualTo("3000.00");
        assertThat(givenUp.get("pendingBackAmount").asString()).isEqualTo("0.00");
    }

    /**
     * Nothing expected back removes the status, and no status can then be sent. An amount expected back
     * again is pending (MON-4).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon4TheStatusGoesAndComesWithTheExpectedAmount() throws Exception {
        Object id = added(with(shared(), "repaymentStatus", "RECEIVED"));

        JsonNode nothing = body(200, edit(id, with(version(0), "expectedBackAmount", "0")));
        assertThat(nothing.get("repaymentStatus").isNull()).isTrue();
        assertThat(nothing.get("myExpenseAmount").asString()).isEqualTo("3000.00");

        assertRefused(id, with(version(1), "repaymentStatus", "RECEIVED"), "repaymentStatus");

        JsonNode again = body(200, edit(id, with(version(1), "expectedBackAmount", "100")));
        assertThat(again.get("repaymentStatus").asString()).isEqualTo("PENDING");
    }

    /**
     * A stored status stays when the expected amount or anything else changes (MON-4).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon4AStoredStatusStays() throws Exception {
        Object id = added(with(shared(), "repaymentStatus", "NOT_COMING_BACK"));

        JsonNode edited = body(200, edit(id, with(version(0), "expectedBackAmount", "100")));

        assertThat(edited.get("repaymentStatus").asString()).isEqualTo("NOT_COMING_BACK");
    }

    /**
     * A sent status and no expected amount are refused also when both are sent (MON-4).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon4AStatusWithAnExpectedAmountOfZeroIsRefused() throws Exception {
        Object id = added(shared());

        assertRefused(id, with(with(version(0), "expectedBackAmount", "0"), "repaymentStatus", "PENDING"),
                "repaymentStatus");
    }

    /**
     * Another bill amount leaves the amount paid as it is (MON-2).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon2AChangedBillLeavesTheAmountPaid() throws Exception {
        Object id = added(request());

        JsonNode edited = body(200, edit(id, with(version(0), "billAmount", "800")));

        assertThat(edited.get("billAmount").asString()).isEqualTo("800.00");
        assertThat(edited.get("paidAmount").asString()).isEqualTo("500.00");
    }

    /**
     * An edit may raise the amount paid above the bill, with an amount expected back that is above the bill
     * too (MON-2, MON-3, MON-5).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon2Mon3Mon5AnEditCanRaiseThePaidAmountAboveTheBill() throws Exception {
        Object id = added(request());

        JsonNode edited = body(200, edit(id, with(with(version(0), "paidAmount", "600"), "expectedBackAmount", "550")));

        assertThat(edited.get("billAmount").asString()).isEqualTo("500.00");
        assertThat(edited.get("paidAmount").asString()).isEqualTo("600.00");
        assertThat(edited.get("myExpenseAmount").asString()).isEqualTo("50.00");
    }

    /**
     * A bill lowered below the stored amount paid is taken, and the amount paid stays (MON-2).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon2ABillCanBeLoweredBelowThePaidAmount() throws Exception {
        Object id = added(shared());

        JsonNode edited = body(200, edit(id, with(version(0), "billAmount", "2999.99")));

        assertThat(edited.get("billAmount").asString()).isEqualTo("2999.99");
        assertThat(edited.get("paidAmount").asString()).isEqualTo("3000.00");
    }

    /**
     * The rules are checked on the expense as it would be: an amount paid lowered below the stored amount
     * expected back is refused, under the name of the stored one (MON-3).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon3TheRulesAreCheckedWithTheStoredValues() throws Exception {
        Object id = added(shared());

        assertRefused(id, with(version(0), "paidAmount", "1999.99"), "expectedBackAmount");
    }

    /**
     * A field that breaks a rule of adding is refused under its own name, nothing changes and no message
     * repeats what was sent (MON-1 to MON-4, MON-8, EXP-5).
     *
     * @param field the field
     * @param json  its value as JSON
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            date               | "2026-02-30"
            date               | "1899-12-31"
            date               | "9999-01-01"
            date               | 20260115
            description        | "   "
            description        | 42
            description        | "a\\u0000b"
            description        | "a\\ud800b"
            notes              | 42
            notes              | "a\\u0000b"
            paymentMode        | "upi"
            billAmount         | 500
            billAmount         | "0"
            billAmount         | "500.505"
            billAmount         | "100000000.01"
            paidAmount         | 500
            paidAmount         | "100000000.01"
            expectedBackAmount | "-1"
            expectedBackAmount | "2500.01"
            repaymentStatus    | "PAID"
            category           | "FOOD"
            """)
    void exp5ARefusedFieldIsNamedAndNothingChanges(String field, String json) throws Exception {
        Map<String, Object> request = with(shared(), "paidAmount", "2500");
        Object id = added(request);
        String row = row(id);
        String edit = objectMapper.writeValueAsString(with(version(0), field, "VALUE")).replace("\"VALUE\"", json);

        HttpResponse<String> response = LocalHttp.patch(port, EXPENSES + "/" + id, edit, authorization);

        JsonNode problem = body(400, response);
        assertThat(problem.get("code").asString()).isEqualTo("INVALID_EXPENSE");
        assertThat(problem.get("errors").propertyNames()).containsExactly(field);
        assertThat(row(id)).isEqualTo(row);
    }

    /**
     * Text that is too long is refused, and every refused field is reported at once (EXP-5).
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp5AllRefusedFieldsAreReportedTogether() throws Exception {
        Object id = added(request());
        Map<String, Object> changes = with(with(version(0), "description", "a".repeat(201)),
                "notes", "a".repeat(1001));

        assertThat(body(400, edit(id, changes)).get("errors").propertyNames())
                .containsExactly("description", "notes");
    }

    /**
     * An edit that started from another version than the stored one is refused and changes nothing. The
     * latest is then there to view (EXP-7).
     *
     * @param version the version that is sent
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"0", "2", "-1", "4294967297", "99999999999999999999"})
    void exp7AnOutdatedEditIsRefused(String version) throws Exception {
        Object id = added(request());
        body(200, edit(id, with(version(0), "description", "Changed elsewhere")));
        String row = row(id);

        HttpResponse<String> response = LocalHttp.patch(port, EXPENSES + "/" + id,
                "{\"version\": " + version + ", \"description\": \"Outdated\"}", authorization);

        JsonNode problem = body(409, response);
        assertThat(problem.get("code").asString()).isEqualTo("EXPENSE_CHANGED");
        assertThat(problem.has("errors")).isFalse();
        assertThat(row(id)).isEqualTo(row);
        assertThat(body(200, view(id)).get("description").asString()).isEqualTo("Changed elsewhere");
    }

    /**
     * The version is checked before the fields: an outdated edit with a refused field is answered as
     * outdated (EXP-7).
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp7TheVersionIsCheckedBeforeTheFields() throws Exception {
        Object id = added(request());

        assertThat(body(409, edit(id, with(version(5), "billAmount", "0"))).get("code").asString())
                .isEqualTo("EXPENSE_CHANGED");
    }

    /**
     * An edit without a version, or with one that is no whole number, is refused under that name alone,
     * whatever else it holds (EXP-7).
     *
     * @param version the value as JSON, or {@code null}
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"null", "\"0\"", "\"\"", "0.0", "1e0", "1e999999999", "true", "[0]", "{\"value\": 0}"})
    void exp7AVersionMustBeAWholeNumber(String version) throws Exception {
        Object id = added(request());
        String row = row(id);

        HttpResponse<String> response = LocalHttp.patch(port, EXPENSES + "/" + id,
                "{\"version\": " + version + ", \"billAmount\": \"0\"}", authorization);

        JsonNode problem = body(400, response);
        assertThat(problem.get("code").asString()).isEqualTo("INVALID_EXPENSE");
        assertThat(problem.get("errors").propertyNames()).containsExactly("version");
        assertThat(row(id)).isEqualTo(row);
    }

    /**
     * An edit that sends a category makes it the user's choice. One that does not leaves the category and
     * who chose it as they are (CAT-1).
     *
     * @param source who chose the stored category
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"AI", "PENDING", "DEFAULT", "USER"})
    void cat1ACategoryThatIsNotSentStays(String source) throws Exception {
        Object id = added(request());
        setCategory(id, "DINING", source);

        body(200, edit(id, with(version(0), "description", "Changed expense")));
        assertThat(category(id)).isEqualTo("DINING/" + source);

        body(200, edit(id, with(version(1), "category", "DINING")));
        assertThat(category(id)).isEqualTo("DINING/USER");
    }

    /**
     * A category that is filled in while an edit runs, which raises no version, is not written over. The
     * test holds that change open until the edit has read the old row and waits to write (CAT-1).
     *
     * @throws Exception if the request fails
     */
    @Test
    void cat1ACategoryFilledInWhileAnEditRunsIsKept() throws Exception {
        Object id = added(request());

        HttpResponse<String> response = editWhileAnotherChangeIsOpen(
                "UPDATE expense SET category = 'DINING', category_source = 'AI' WHERE id = ?::uuid",
                id, with(version(0), "description", "Changed expense"));

        assertThat(body(200, response).get("category").asString()).isEqualTo("DINING");
        assertThat(category(id)).isEqualTo("DINING/AI");
    }

    /**
     * An edit that waits for another one, which started from the same version, is refused when that one
     * is committed, and changes nothing (EXP-7).
     *
     * @throws Exception if the request fails
     */
    @Test
    void exp7AnEditThatWaitsForAnotherOneIsRefused() throws Exception {
        Object id = added(request());

        HttpResponse<String> response = editWhileAnotherChangeIsOpen(
                "UPDATE expense SET description = 'First edit', version = version + 1 WHERE id = ?::uuid",
                id, with(version(0), "description", "Second edit"));

        assertThat(body(409, response).get("code").asString()).isEqualTo("EXPENSE_CHANGED");
        JsonNode stored = body(200, view(id));
        assertThat(stored.get("description").asString()).isEqualTo("First edit");
        assertThat(stored.get("version").asInt()).isOne();
    }

    /**
     * An edit of an expense that is deleted while the edit runs is answered as not found.
     *
     * @throws Exception if the request fails
     */
    @Test
    void exp7AnEditOfAnExpenseThatIsDeletedMeanwhileIsNotFound() throws Exception {
        Object id = added(request());

        HttpResponse<String> response = editWhileAnotherChangeIsOpen(
                "DELETE FROM expense WHERE id = ?::uuid", id, with(version(0), "category", "DINING"));

        assertThat(body(404, response).get("code").asString()).isEqualTo("NOT_FOUND");
        assertThat(stored(userId, id)).isZero();
    }

    /**
     * Of two edits that start from the same version at the same moment, exactly one succeeds. It is tried
     * many times, because what happens depends on which is first (EXP-7).
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp7OfTwoEditsAtTheSameMomentExactlyOneSucceeds() throws Exception {
        for (int round = 0; round < 20; round++) {
            Object id = added(request());
            CyclicBarrier barrier = new CyclicBarrier(2);
            try (ExecutorService executorService = Executors.newFixedThreadPool(2)) {
                List<Future<HttpResponse<String>>> sent = List.of("First", "Second").stream()
                        .map(description -> executorService.submit(() -> {
                            barrier.await(5, TimeUnit.SECONDS);
                            return edit(id, with(version(0), "description", description));
                        }))
                        .toList();

                assertThat(List.of(sent.get(0).get(10, TimeUnit.SECONDS).statusCode(),
                        sent.get(1).get(10, TimeUnit.SECONDS).statusCode())).containsExactlyInAnyOrder(200, 409);
            }
            assertThat(body(200, view(id)).get("version").asInt()).isOne();
        }
    }

    /**
     * A body that cannot be read is an invalid request, also for an expense that does not exist. No body
     * gives a server error.
     *
     * @throws Exception if a request fails
     */
    @Test
    void aBodyThatCannotBeReadIsAnInvalidRequest() throws Exception {
        List<String> ids = List.of(added(request()).toString(), UUID.randomUUID().toString());
        List<String> bodies = List.of("", "null", "[]", "\"text\"", "7", "{", "{\"version\": }", "not JSON",
                "{\"version\": " + "9".repeat(2000) + "}", "[".repeat(2000));
        for (String id : ids) {
            for (String sent : bodies) {
                JsonNode problem = body(400, LocalHttp.patch(port, EXPENSES + "/" + id, sent, authorization));
                assertThat(problem.get("code").asString()).as(sent).isEqualTo("INVALID_REQUEST");
            }
        }
    }

    /**
     * A body in another format or in a character set that does not exist gives no server error and
     * changes nothing.
     *
     * @throws Exception if a request fails
     */
    @Test
    void anUnusualContentTypeGivesNoServerError() throws Exception {
        Object id = added(request());
        String row = row(id);
        for (String type : List.of("application/json; charset=no-such-set", "application/json; charset=",
                "application/x-www-form-urlencoded", "text/plain", "not a type")) {
            HttpResponse<String> response = LocalHttp.exchange(port, "PATCH", EXPENSES + "/" + id,
                    BodyPublishers.ofString("{\"version\": 0, \"description\": \"Changed\"}"),
                    "X-App-Version", "0.1.0", "Authorization", authorization, "Content-Type", type);

            assertThat(response.statusCode()).as(type + " " + response.body()).isBetween(400, 499);
        }
        assertThat(row(id)).isEqualTo(row);
    }

    /**
     * Sends an edit while a change of the same row is not committed yet, and commits that change once the
     * edit waits for it. So the edit reads the old row, and writes after the other change.
     *
     * @param change    a statement that changes the expense, with its ID as the one parameter
     * @param id        the ID of the expense
     * @param changes   the edit
     * @return the answer to the edit
     * @throws Exception if the request fails or takes too long
     */
    private HttpResponse<String> editWhileAnotherChangeIsOpen(String change, Object id, Map<String, Object> changes)
            throws Exception {
        try (ExecutorService executorService = Executors.newSingleThreadExecutor()) {
            Future<HttpResponse<String>> sent = userTransaction.execute(userId, () -> {
                jdbcTemplate.update(change, id);
                Future<HttpResponse<String>> answer = executorService.submit(() -> edit(id, changes));
                awaitAWaitingStatement();
                return answer;
            });
            return sent.get(5, TimeUnit.SECONDS);
        }
    }

    /**
     * Adds an expense of the test's user.
     *
     * @param request the fields of the request
     * @return the ID of the expense
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private Object added(Map<String, Object> request) throws IOException, InterruptedException {
        body(201, add(request));
        return request.get("id");
    }

    /**
     * Sets the category of an expense and who chose it, as a later step's AI would, without a new version.
     *
     * @param id     the ID of the expense of the test's user
     * @param code   the category
     * @param source who chose it
     * @throws org.springframework.dao.DataAccessException if the row cannot be changed
     */
    private void setCategory(Object id, String code, String source) {
        userTransaction.execute(userId, () -> jdbcTemplate.update(
                "UPDATE expense SET category = ?, category_source = ? WHERE id = ?::uuid", code, source, id));
    }

    /**
     * Checks that an edit is refused for one field and changes nothing.
     *
     * @param id      the ID of the expense
     * @param changes the edit
     * @param field   the field that the answer names
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     * @throws AssertionError       if the answer or the stored expense is different
     */
    private void assertRefused(Object id, Map<String, Object> changes, String field)
            throws IOException, InterruptedException {
        String row = row(id);

        JsonNode problem = body(400, edit(id, changes));

        assertThat(problem.get("code").asString()).isEqualTo("INVALID_EXPENSE");
        assertThat(problem.get("errors").propertyNames()).containsExactly(field);
        assertThat(row(id)).isEqualTo(row);
    }

    /**
     * Starts an edit.
     *
     * @param version the version it started from
     * @return the fields of the request, to which a test adds the changed ones
     *
     * Throws no exceptions.
     */
    private static Map<String, Object> version(int version) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("version", version);
        return fields;
    }

    /**
     * Gives a request for a shared expense.
     *
     * @return 3000 rupees, paid in full, of which 2000 are expected back
     *
     * Throws no exceptions.
     */
    private static Map<String, Object> shared() {
        return with(with(request(), "billAmount", "3000"), "expectedBackAmount", "2000");
    }
}
