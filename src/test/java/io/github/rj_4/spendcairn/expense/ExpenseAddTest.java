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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

/** Adding an expense through the API: the money rules of spec section 3, the category and the defaults. */
class ExpenseAddTest extends ExpenseApiTestBase {

    /**
     * Cases 1 to 8 of spec section 3.2: each is stored with the own expense and the pending amount that
     * the table gives.
     *
     * @param number       the number of the case
     * @param bill         the bill amount
     * @param paid         the amount paid
     * @param expectedBack the amount expected back
     * @param status       the repayment status, or null for none
     * @param myExpense    the own expense
     * @param pendingBack  the amount still to come back
     * @throws Exception if a request fails
     */
    @ParameterizedTest(name = "case {0}")
    @CsvSource(nullValues = "none", value = {
            "1, 500, 500, 0, none, 500.00, 0.00",
            "2, 3000, 3000, 2000, PENDING, 1000.00, 2000.00",
            "3, 3000, 3000, 2000, RECEIVED, 1000.00, 0.00",
            "4, 3000, 3000, 2000, NOT_COMING_BACK, 3000.00, 0.00",
            "5, 2000, 1800, 0, none, 1800.00, 0.00",
            "6, 1000, 900, 0, none, 900.00, 0.00",
            "7, 600, 0, 0, none, 0.00, 0.00",
            "8, 500, 600, 0, none, 600.00, 0.00"})
    void mon1ToMon6AcceptanceCases(int number, String bill, String paid, String expectedBack, String status,
            String myExpense, String pendingBack) throws Exception {
        Map<String, Object> request = with(with(with(request(), "billAmount", bill), "paidAmount", paid),
                "expectedBackAmount", expectedBack);
        request.put("repaymentStatus", status);

        JsonNode expense = body(201, add(request));

        assertThat(expense.get("billAmount").asString()).isEqualTo(bill + ".00");
        assertThat(expense.get("paidAmount").asString()).isEqualTo(paid + ".00");
        assertThat(expense.get("expectedBackAmount").asString()).isEqualTo(expectedBack + ".00");
        assertThat(expense.get("repaymentStatus").isNull()).isEqualTo(status == null);
        if (status != null) {
            assertThat(expense.get("repaymentStatus").asString()).isEqualTo(status);
        }
        assertThat(expense.get("myExpenseAmount").asString()).isEqualTo(myExpense);
        assertThat(expense.get("pendingBackAmount").asString()).isEqualTo(pendingBack);
        assertThat(stored(userId, request.get("id"))).isOne();
    }

    /**
     * More paid than the bill, as with a card surcharge, is stored, and counts in the own expense and in the
     * totals of the list and of the summary (MON-2, MON-5, MON-6).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon2Mon5Mon6PaidAboveTheBillCountsInTheTotals() throws Exception {
        JsonNode expense = body(201, add(with(request(), "paidAmount", "510.50")));

        assertThat(expense.get("myExpenseAmount").asString()).isEqualTo("510.50");
        String period = "?period=CUSTOM&from=2026-01-15&to=2026-01-15";
        for (String address : List.of(EXPENSES + period, "/api/v1/reports/summary" + period)) {
            JsonNode totals = body(200, LocalHttp.get(port, address, authorization)).get("totals");
            assertThat(totals.get("myExpenseAmount").asString()).as(address).isEqualTo("510.50");
            assertThat(totals.get("totalPaidAmount").asString()).as(address).isEqualTo("510.50");
        }
    }

    /**
     * The amount expected back may be more than the bill, as long as it is at most the amount paid (MON-3).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon3ExpectedBackAboveTheBillButWithinPaidIsAccepted() throws Exception {
        Map<String, Object> request = with(with(request(), "paidAmount", "600"), "expectedBackAmount", "550");

        JsonNode expense = body(201, add(request));

        assertThat(expense.get("myExpenseAmount").asString()).isEqualTo("50.00");
        assertThat(expense.get("pendingBackAmount").asString()).isEqualTo("550.00");
    }

    /**
     * The amount paid may be the largest amount, whatever the bill is (MON-2, MON-8).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon2AndMon8TheLargestAmountPaidIsAccepted() throws Exception {
        JsonNode expense = body(201, add(with(request(), "paidAmount", "100000000")));

        assertThat(expense.get("paidAmount").asString()).isEqualTo("100000000.00");
    }

    /**
     * Case 9 of spec section 3.2: more expected back than paid is refused, and nothing is stored (MON-3).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon3Case9ExpectedBackMoreThanPaidIsRefused() throws Exception {
        Map<String, Object> request = with(with(with(with(request(), "billAmount", "2000"), "paidAmount", "1800"),
                "expectedBackAmount", "2000"), "repaymentStatus", "PENDING");

        JsonNode problem = body(400, add(request));

        assertThat(problem.get("code").asString()).isEqualTo("INVALID_EXPENSE");
        assertThat(problem.get("errors").propertyNames()).containsExactly("expectedBackAmount");
        assertThat(stored(userId, request.get("id"))).isZero();
    }

    /**
     * The smallest request: the amount paid is the bill, nothing is expected back, so there is no status,
     * and the category is Other, chosen by nobody (MON-2, MON-3, MON-4, CAT-1). The answer holds every
     * field.
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon2Mon3Mon4Cat1TheDefaultsAreFilledIn() throws Exception {
        Map<String, Object> request = request();

        JsonNode expense = body(201, add(request));

        assertThat(expense).isEqualTo(objectMapper.readTree("""
                {"id": "%s", "date": "2026-01-15", "description": "Test expense", "notes": null,
                 "paymentMode": "UPI", "billAmount": "500.00", "paidAmount": "500.00",
                 "expectedBackAmount": "0.00", "repaymentStatus": null, "myExpenseAmount": "500.00",
                 "pendingBackAmount": "0.00", "category": "OTHER", "version": 0, "collections": []}
                """.formatted(request.get("id"))));
        assertThat(category(request.get("id"))).isEqualTo("OTHER/DEFAULT");
    }

    /**
     * An amount expected back without a status is pending (MON-4).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon4AnExpectedAmountWithoutAStatusIsPending() throws Exception {
        JsonNode expense = body(201, add(with(request(), "expectedBackAmount", "200.50")));

        assertThat(expense.get("repaymentStatus").asString()).isEqualTo("PENDING");
        assertThat(expense.get("myExpenseAmount").asString()).isEqualTo("299.50");
        assertThat(expense.get("pendingBackAmount").asString()).isEqualTo("200.50");
    }

    /**
     * A status without an amount expected back is refused, whether that amount is left out or 0 (MON-4).
     *
     * @param expectedBack the amount expected back, or null to leave it out
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"none", "0", "0.00"})
    void mon4AStatusWithoutAnExpectedAmountIsRefused(String expectedBack) throws Exception {
        Map<String, Object> request = with(with(request(), "expectedBackAmount", expectedBack),
                "repaymentStatus", "RECEIVED");

        assertThat(body(400, add(request)).get("errors").propertyNames()).containsExactly("repaymentStatus");
    }

    /**
     * A chosen category is stored as the user's choice (CAT-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void cat1AChosenCategoryIsStoredAsTheUsers() throws Exception {
        Map<String, Object> request = with(request(), "category", "GROCERIES");

        assertThat(body(201, add(request)).get("category").asString()).isEqualTo("GROCERIES");
        assertThat(category(request.get("id"))).isEqualTo("GROCERIES/USER");
    }

    /**
     * An expense can be added with a category and another edited to it. Both are then listed with that
     * category, found by its filter, and in the home summary (CAT-1).
     *
     * @param category the category
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"EDUCATION", "OTHER_HOUSEHOLD"})
    void cat1AnExpenseCanBeAddedOrEditedToACategory(String category) throws Exception {
        Map<String, Object> added = with(request(), "category", category);
        Map<String, Object> edited = with(request(), "category", "DINING");

        assertThat(body(201, add(added)).get("category").asString()).isEqualTo(category);
        body(201, add(edited));
        JsonNode changed = body(200, edit(edited.get("id"), Map.of("version", 0, "category", category)));

        assertThat(changed.get("category").asString()).isEqualTo(category);
        assertThat(category(added.get("id"))).isEqualTo(category + "/USER");
        assertThat(category(edited.get("id"))).isEqualTo(category + "/USER");
        String day = "?period=CUSTOM&from=2026-01-15&to=2026-01-15";
        JsonNode list = body(200, LocalHttp.get(port, EXPENSES + day + "&category=" + category, authorization));
        assertThat(list.get("expenses").valueStream().map(expense -> expense.get("id").asString()))
                .containsExactlyInAnyOrder((String) added.get("id"), (String) edited.get("id"));
        assertThat(list.get("expenses").valueStream().map(expense -> expense.get("category").asString()))
                .containsOnly(category);
        assertThat(list.get("totals").get("myExpenseAmount").asString()).isEqualTo("1000.00");
        JsonNode summary = body(200, LocalHttp.get(port, "/api/v1/reports/summary" + day, authorization));
        assertThat(summary.get("myExpenseCategories")).isEqualTo(objectMapper.readTree(
                "[{\"category\": \"" + category + "\", \"amount\": \"1000.00\"}]"));
    }

    /**
     * The description is trimmed, blank notes are stored as none, and both take text in any script, up to
     * 200 and 1000 characters as PostgreSQL counts them.
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp5TextIsTrimmedAndCountedInCharacters() throws Exception {
        JsonNode blankNotes = body(201, add(with(with(request(), "description", "  चाय  "), "notes", " \n ")));
        assertThat(blankNotes.get("description").asString()).isEqualTo("चाय");
        assertThat(blankNotes.get("notes").isNull()).isTrue();

        // Each of these characters takes two Java chars.
        String description = "😀".repeat(200);
        String notes = "😀".repeat(1000);
        JsonNode longest = body(201, add(with(with(request(), "description", description), "notes", notes)));
        assertThat(longest.get("description").asString()).isEqualTo(description);
        assertThat(longest.get("notes").asString()).isEqualTo(notes);
    }

    /**
     * The smallest and the largest amount are taken and stored exactly (MON-1, MON-8).
     *
     * @param sent     the amount of the request
     * @param returned the amount of the answer
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource({"0.01, 0.01", "500.5, 500.50", "0500, 500.00", "100000000, 100000000.00",
            "100000000.00, 100000000.00"})
    void mon1Mon8AmountsAtTheLimitsAreExact(String sent, String returned) throws Exception {
        JsonNode expense = body(201, add(with(request(), "billAmount", sent)));

        assertThat(expense.get("billAmount").asString()).isEqualTo(returned);
        assertThat(expense.get("myExpenseAmount").asString()).isEqualTo(returned);
    }

    /**
     * A field that is missing, of the wrong type or out of range is refused under its own name, and no
     * message repeats what was sent (MON-1 to MON-4, MON-8, EXP-5).
     *
     * @param field the field
     * @param json  its value as JSON, or {@code null} for a field that was not filled
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            id                 | null
            id                 | "not-an-id"
            id                 | "1-1-1-1-1"
            id                 | 7
            date               | null
            date               | "15-01-2026"
            date               | "2026-02-30"
            date               | "+12026-01-15"
            date               | "1899-12-31"
            date               | "9999-01-01"
            date               | 20260115
            description        | null
            description        | "   "
            description        | 42
            description        | ["Tea"]
            description        | "a\\u0000b"
            description        | "a\\ud800b"
            notes              | 42
            notes              | {"a": 1}
            notes              | "a\\u0000b"
            paymentMode        | null
            paymentMode        | "upi"
            paymentMode        | 1
            billAmount         | null
            billAmount         | 500
            billAmount         | 500.5
            billAmount         | true
            billAmount         | "0"
            billAmount         | "-5"
            billAmount         | "+5"
            billAmount         | "5e2"
            billAmount         | "500.505"
            billAmount         | "500."
            billAmount         | ".5"
            billAmount         | " 500"
            billAmount         | "5,000"
            billAmount         | "٥٠٠"
            billAmount         | ""
            billAmount         | "100000000.01"
            paidAmount         | 500
            paidAmount         | "-1"
            paidAmount         | "100000000.01"
            expectedBackAmount | 0
            expectedBackAmount | "-1"
            expectedBackAmount | "500.01"
            category           | "FOOD"
            category           | "RENT_HOME"
            category           | 3
            """)
    void exp5ARefusedFieldIsNamedAndItsValueNotRepeated(String field, String json) throws Exception {
        // The value goes into the body as it is written here. Java would replace half of a surrogate
        // pair before it is sent, and write a number in its own way.
        String request = objectMapper.writeValueAsString(with(request(), field, "VALUE")).replace("\"VALUE\"", json);

        HttpResponse<String> response = LocalHttp.post(port, EXPENSES, request, authorization);

        JsonNode problem = body(400, response);
        assertThat(problem.get("code").asString()).isEqualTo("INVALID_EXPENSE");
        assertThat(problem.get("errors").propertyNames()).containsExactly(field);
        assertThat(problem.get("errors").get(field).asString()).isNotBlank();
        // Short values, such as 0, could be part of a message by chance.
        String sent = objectMapper.readTree(json).asString("");
        if (sent.strip().length() > 3 && !sent.equals("100000000.01")) {
            assertThat(response.body()).doesNotContain(sent);
        }
    }

    /**
     * A repayment status that does not exist is refused (MON-4).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon4AnUnknownStatusIsRefused() throws Exception {
        Map<String, Object> request = with(with(request(), "expectedBackAmount", "10"), "repaymentStatus", "PAID");

        assertThat(body(400, add(request)).get("errors").propertyNames()).containsExactly("repaymentStatus");
    }

    /**
     * Text that is too long is refused, not cut (EXP-5).
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp5TooLongTextIsRefused() throws Exception {
        Map<String, Object> request = with(with(request(), "description", "a".repeat(201)),
                "notes", "a".repeat(1001));

        assertThat(body(400, add(request)).get("errors").propertyNames()).containsExactly("description", "notes");
    }

    /**
     * Every refused field is reported at once (EXP-5).
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp5AllRefusedFieldsAreReportedTogether() throws Exception {
        JsonNode problem = body(400, add(new LinkedHashMap<>()));

        assertThat(problem.get("errors").propertyNames())
                .containsExactlyInAnyOrder("id", "date", "description", "paymentMode", "billAmount");
    }

    /**
     * No body that a caller sends gives a server error. One that cannot be read is
     * {@code INVALID_REQUEST}.
     *
     * @throws Exception if a request fails
     */
    @Test
    void aBodyThatCannotBeReadIsAnInvalidRequest() throws Exception {
        List<String> bodies = List.of("", "null", "[]", "\"text\"", "7", "{", "{\"id\": }", "not JSON",
                "{\"billAmount\": " + "9".repeat(2000) + "}", "[".repeat(2000), "{\"notes\": ".repeat(2000));
        for (String sent : bodies) {
            JsonNode problem = body(400, LocalHttp.post(port, EXPENSES, sent, authorization));
            assertThat(problem.get("code").asString()).as(sent).isEqualTo("INVALID_REQUEST");
        }
    }

    /**
     * Unusual bodies that can be read are answered without a server error: fields sent twice, numbers
     * out of range and fields that do not exist.
     *
     * @throws Exception if a request fails
     */
    @Test
    void anUnusualBodyGivesNoServerError() throws Exception {
        String complete = objectMapper.writeValueAsString(with(with(request(), "notes", "n"), "paidAmount", "1"));
        String allFields = complete.substring(0, complete.length() - 1)
                + ",\"expectedBackAmount\":\"0\",\"repaymentStatus\":null,\"category\":\"OTHER\"";
        List<String> bodies = List.of(
                allFields + ",\"id\":\"" + UUID.randomUUID() + "\"}",
                allFields + ",\"billAmount\":\"600\",\"billAmount\":5}",
                "{\"billAmount\": \"1\", \"billAmount\": \"2\"}",
                "{\"billAmount\": 1e999999999}",
                allFields + ",\"myExpenseAmount\":\"1\",\"userId\":\"" + UUID.randomUUID() + "\"}");
        for (String sent : bodies) {
            HttpResponse<String> response = LocalHttp.post(port, EXPENSES, sent, authorization);
            assertThat(response.statusCode()).as(sent + " " + response.body()).isLessThan(500);
        }
    }

    /**
     * A body in another format, in a character set that does not exist, or with bytes that are no text
     * gives no server error.
     *
     * @throws Exception if a request fails
     */
    @Test
    void anUnusualContentTypeOrEncodingGivesNoServerError() throws Exception {
        byte[] json = objectMapper.writeValueAsBytes(request());
        byte[] noText = {'{', '"', 'n', 'o', 't', 'e', 's', '"', ':', '"', (byte) 0xC3, (byte) 0x28, '"', '}'};
        for (String type : List.of("application/json; charset=no-such-set", "application/json; charset=",
                "application/x-www-form-urlencoded", "text/plain", "not a type", "application/json")) {
            HttpResponse<String> response = LocalHttp.exchange(port, "POST", EXPENSES,
                    BodyPublishers.ofByteArray(type.equals("application/json") ? noText : json),
                    "X-App-Version", "0.1.0", "Authorization", authorization, "Content-Type", type);

            assertThat(response.statusCode()).as(type + " " + response.body()).isLessThan(500);
        }
    }

    /**
     * A refusal is answered in the API's format although the {@code Accept} header asks for it in a
     * character set that JSON is not written in: a refused expense, an ID that is taken, a body that
     * cannot be read and a request without a session.
     *
     * @throws Exception if a request fails
     */
    @Test
    void aRefusalIgnoresACharacterSetThatItCannotBeWrittenIn() throws Exception {
        Map<String, Object> stored = request();
        body(201, add(stored));
        String refused = objectMapper.writeValueAsString(with(request(), "billAmount", "0"));
        String taken = objectMapper.writeValueAsString(with(stored, "billAmount", "600"));

        assertRefusal(400, "INVALID_EXPENSE", refused, authorization);
        assertRefusal(409, "EXPENSE_ID_CONFLICT", taken, authorization);
        assertRefusal(400, "INVALID_REQUEST", "{", authorization);
        assertRefusal(401, "UNAUTHENTICATED", refused, "Bearer made-up-token");
    }

    /**
     * A field that the request cannot set, such as the user, is ignored: the expense is the session's
     * (SEC-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1TheExpenseBelongsToTheUserOfTheSession() throws Exception {
        UUID other = testData.createUser();
        Map<String, Object> request = with(with(request(), "userId", other.toString()), "myExpenseAmount", "1");

        assertThat(body(201, add(request)).get("myExpenseAmount").asString()).isEqualTo("500.00");
        assertThat(stored(userId, request.get("id"))).isOne();
        assertThat(stored(other, request.get("id"))).isZero();
    }

    /**
     * Adding needs a session and the accepted privacy notice (AUTH-5).
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth5AddingNeedsASessionAndTheNotice() throws Exception {
        Map<String, Object> request = request();
        UUID newUser = testData.createUser();

        assertThat(body(401, add(request, null)).get("code").asString()).isEqualTo("UNAUTHENTICATED");
        assertThat(body(403, add(request, "Bearer " + testData.createSession(newUser))).get("code").asString())
                .isEqualTo("NOTICE_REQUIRED");
        assertThat(stored(newUser, request.get("id"))).isZero();
    }

    /**
     * Sends a request to add an expense that asks for the error in ISO-8859-1, and checks the refusal.
     *
     * @param status the expected status
     * @param code   the expected code
     * @param sent   the body of the request
     * @param header the {@code Authorization} header
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     * @throws AssertionError       if the answer is different
     */
    private void assertRefusal(int status, String code, String sent, String header)
            throws IOException, InterruptedException {
        HttpResponse<String> response = LocalHttp.exchange(port, "POST", EXPENSES, BodyPublishers.ofString(sent),
                "X-App-Version", "0.1.0", "Authorization", header, "Content-Type", "application/json",
                "Accept", "application/problem+json;charset=ISO-8859-1");

        assertThat(body(status, response).get("code").asString()).isEqualTo(code);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    }
}
