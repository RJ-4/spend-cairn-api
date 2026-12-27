package io.github.rj_4.spendcairn.expense;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.LocalHttp;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

/** Viewing and deleting an expense through the API, and the checks that its three endpoints share. */
class ExpenseViewDeleteTest extends ExpenseApiTestBase {

    /**
     * Viewing gives the body that adding answered, also with the ID in capitals (EXP-6).
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp6ViewingGivesTheStoredExpense() throws Exception {
        Map<String, Object> request = with(with(request(), "notes", "Notes"), "expectedBackAmount", "100");
        JsonNode added = body(201, add(request));
        Object id = request.get("id");

        assertThat(body(200, view(id))).isEqualTo(added);
        assertThat(body(200, view(id.toString().toUpperCase(Locale.ROOT)))).isEqualTo(added);
    }

    /**
     * Deleting removes the row for good: it answers 204 without a body, and every request for the expense
     * is then answered as not found. Other expenses stay (EXP-8).
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp8DeletingRemovesTheExpenseForGood() throws Exception {
        Map<String, Object> request = request();
        Map<String, Object> kept = request();
        body(201, add(request));
        body(201, add(kept));
        Object id = request.get("id");

        HttpResponse<String> response = delete(id);

        assertThat(response.statusCode()).as(response.body()).isEqualTo(204);
        assertThat(response.body()).isEmpty();
        assertThat(stored(userId, id)).isZero();
        assertThat(stored(userId, kept.get("id"))).isOne();
        assertNotFound(view(id));
        assertNotFound(delete(id));
        assertNotFound(edit(id, Map.of("version", 0)));
    }

    /**
     * Text that is no ID of the usual form is answered as an ID that no expense has, with the same fixed
     * detail (SEC-1).
     *
     * @param id the text in the address
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"not-an-id", "1-1-1-1-1", "7", "null", "0123456789abcdef0123456789abcdef",
            "01234567-89ab-cdef-0123-456789abcdef0", "g1234567-89ab-cdef-0123-456789abcdef", "%20",
            "%D9%A1", "abc.json"})
    void sec1TextThatIsNoIdIsNotFound(String id) throws Exception {
        assertNotFound(view(id));
        assertNotFound(delete(id));
        assertNotFound(edit(id, Map.of("version", 0)));
        assertNotFound(edit(id, Map.of("billAmount", 1)));
    }

    /**
     * The three endpoints need a session and the accepted privacy notice (AUTH-5).
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth5EveryEndpointNeedsASessionAndTheNotice() throws Exception {
        Map<String, Object> request = request();
        body(201, add(request));
        String path = EXPENSES + "/" + request.get("id");
        String withoutNotice = "Bearer " + testData.createSession(testData.createUser());
        String row = row(request.get("id"));

        for (String method : List.of("GET", "PATCH", "DELETE")) {
            assertThat(body(401, LocalHttp.send(port, method, path, null)).get("code").asString())
                    .isEqualTo("UNAUTHENTICATED");
            assertThat(body(403, LocalHttp.send(port, method, path, withoutNotice)).get("code").asString())
                    .isEqualTo("NOTICE_REQUIRED");
        }
        assertThat(row(request.get("id"))).isEqualTo(row);
    }

    /**
     * No {@code Accept} header gives a server error, whether the expense exists or not.
     *
     * @param accept the header
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"text/xml", "not a type", "application/json;charset=ISO-8859-1",
            "application/problem+json;charset=ISO-8859-1", "application/json;charset=no-such-set",
            "*/*;charset=ISO-8859-1", "text/html, */*;q=0.1"})
    void anUnusualAcceptHeaderGivesNoServerError(String accept) throws Exception {
        Map<String, Object> request = request();
        body(201, add(request));

        for (Object id : List.of(request.get("id"), UUID.randomUUID())) {
            for (String method : List.of("GET", "PATCH", "DELETE")) {
                HttpResponse<String> response = LocalHttp.exchange(port, method, EXPENSES + "/" + id,
                        method.equals("PATCH")
                                ? BodyPublishers.ofString("{\"version\": 0}")
                                : BodyPublishers.noBody(),
                        "X-App-Version", "0.1.0", "Authorization", authorization,
                        "Content-Type", "application/json", "Accept", accept);

                assertThat(response.statusCode()).as(method + " " + response.body()).isLessThan(500);
            }
        }
    }

    /**
     * Checks an answer for an expense that is not found.
     *
     * @param response the answer
     * @throws AssertionError if it is another answer
     */
    private void assertNotFound(HttpResponse<String> response) {
        JsonNode problem = body(404, response);
        assertThat(problem.get("code").asString()).isEqualTo("NOT_FOUND");
        assertThat(problem.get("detail").asString()).isEqualTo("There is no such expense.");
    }
}
