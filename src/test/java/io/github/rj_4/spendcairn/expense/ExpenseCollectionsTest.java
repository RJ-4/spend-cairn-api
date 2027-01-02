package io.github.rj_4.spendcairn.expense;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.LocalHttp;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

/**
 * The collections of an expense, sent with adding and editing it and shown with it (COL-2, COL-12), and
 * the list of one collection.
 */
class ExpenseCollectionsTest extends ExpenseApiTestBase {

    /**
     * An added expense is in the collections that were sent, each once, and every answer names them by
     * name: adding, viewing, editing and the list.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col12AnExpenseIsAddedInItsCollections() throws Exception {
        UUID trip = testData.createCollection(userId, "trip");
        UUID home = testData.createCollection(userId, "Home");
        Map<String, Object> request = with(request(), "collectionIds",
                List.of(trip.toString(), home.toString(), trip.toString()));

        JsonNode added = body(201, add(request));

        assertThat(collections(added)).containsExactly(home + " Home", trip + " trip");
        assertThat(collections(body(200, view(request.get("id"))))).isEqualTo(collections(added));
        assertThat(collections(body(200, edit(request.get("id"), Map.of("version", 0, "description", "Changed")))))
                .isEqualTo(collections(added));
        JsonNode list = body(200, LocalHttp.get(port, EXPENSES + "?period=ALL_TIME", authorization));
        assertThat(collections(list.get("expenses").get(0))).isEqualTo(collections(added));
    }

    /**
     * A request without collections, as an older app sends it, adds an expense in none.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col12WithoutCollectionsAnExpenseIsInNone() throws Exception {
        JsonNode added = body(201, add(request()));

        assertThat(collections(added)).isEmpty();
    }

    /**
     * A retry is the same request if its collections are the same ones, in any order, or if it sends none.
     * Other ones are a conflict, and change nothing.
     *
     * @throws Exception if a request fails
     */
    @Test
    void exp10ARetryComparesTheCollectionsOnlyIfSent() throws Exception {
        UUID trip = testData.createCollection(userId, "Trip");
        UUID home = testData.createCollection(userId, "Home");
        Map<String, Object> request = request();
        Map<String, Object> both = with(request, "collectionIds", List.of(trip.toString(), home.toString()));
        body(201, add(both));

        body(200, add(with(request, "collectionIds", List.of(home.toString(), trip.toString()))));
        body(200, add(request));
        assertThat(body(409, add(with(request, "collectionIds", List.of(trip.toString())))).get("code").asString())
                .isEqualTo("EXPENSE_ID_CONFLICT");
        body(409, add(with(request, "collectionIds", List.of())));

        assertThat(collections(body(200, view(request.get("id"))))).hasSize(2);
    }

    /**
     * An edit that sends the collections replaces them and raises the version, also when nothing else
     * changed. An empty list takes the expense out of all. Without them they stay.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col12AnEditReplacesTheCollections() throws Exception {
        UUID trip = testData.createCollection(userId, "Trip");
        UUID home = testData.createCollection(userId, "Home");
        Map<String, Object> request = with(request(), "collectionIds", List.of(trip.toString()));
        Object id = request.get("id");
        body(201, add(request));

        JsonNode moved = body(200, edit(id, Map.of("version", 0, "collectionIds", List.of(home.toString()))));
        assertThat(moved.get("version").asInt()).isEqualTo(1);
        assertThat(collections(moved)).containsExactly(home + " Home");
        assertThat(body(409, edit(id, Map.of("version", 0, "collectionIds", List.of()))).get("code").asString())
                .isEqualTo("EXPENSE_CHANGED");

        JsonNode none = body(200, edit(id, Map.of("version", 1, "collectionIds", List.of())));
        assertThat(collections(none)).isEmpty();
        assertThat(none.get("version").asInt()).isEqualTo(2);
    }

    /**
     * Collections that are not a list of the user's are refused, with a message for the field, and nothing
     * is stored or changed.
     *
     * @param value the collections as JSON
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"\"a\"", "7", "[7]", "[\"a\"]", "[null]", "{}",
        "[\"00000000-0000-0000-0000-000000000000\"]"})
    void col12CollectionsThatAreNotTheUsersAreRefused(String value) throws Exception {
        Map<String, Object> request = request();
        Map<String, Object> bad = with(request, "collectionIds", objectMapper.readTree(value));

        JsonNode refusal = body(400, add(bad));

        assertThat(refusal.get("code").asString()).isEqualTo("INVALID_EXPENSE");
        assertThat(refusal.get("errors").propertyNames()).containsExactly("collectionIds");
        assertThat(stored(userId, request.get("id"))).isZero();

        body(201, add(request));
        JsonNode edit = body(400, edit(request.get("id"),
                Map.of("version", 0, "collectionIds", objectMapper.readTree(value))));
        assertThat(edit.get("errors").propertyNames()).containsExactly("collectionIds");
        assertThat(body(200, view(request.get("id"))).get("version").asInt()).isZero();
    }

    /**
     * More than 200 IDs are refused, also if they are the same one.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col1MoreThanTwoHundredCollectionsAreRefused() throws Exception {
        String trip = testData.createCollection(userId, "Trip").toString();
        Map<String, Object> request = request();

        body(400, add(with(request, "collectionIds", java.util.Collections.nCopies(201, trip))));
        body(201, add(with(request, "collectionIds", java.util.Collections.nCopies(200, trip))));
    }

    /**
     * The list of a collection holds only its expenses, on every page and in every order, with their totals
     * and day totals, also with a category and a search.
     *
     * @param sort the order
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"NEWEST", "OLDEST", "AMOUNT_HIGH", "AMOUNT_LOW"})
    void col11TheListOfACollectionHoldsOnlyItsExpenses(String sort) throws Exception {
        UUID trip = testData.createCollection(userId, "Trip");
        List<String> inTheTrip = new ArrayList<>();
        for (int number = 0; number < 35; number++) {
            inTheTrip.add(testData.createExpense(userId, "10.25", "10.25", "0", null).toString());
            testData.createExpense(userId, "99", "99", "0", null);
        }
        inTheTrip.forEach(id -> testData.putInCollection(userId, trip, UUID.fromString(id)));
        String query = EXPENSES + "?period=ALL_TIME&sort=" + sort + "&collection=" + trip;

        JsonNode first = body(200, LocalHttp.get(port, query, authorization));
        JsonNode second = body(200,
                LocalHttp.get(port, query + "&cursor=" + first.get("nextCursor").asString(), authorization));

        List<String> listed = new ArrayList<>();
        first.get("expenses").forEach(expense -> listed.add(expense.get("id").asString()));
        second.get("expenses").forEach(expense -> listed.add(expense.get("id").asString()));
        assertThat(listed).containsExactlyInAnyOrderElementsOf(inTheTrip);
        for (JsonNode page : List.of(first, second)) {
            assertThat(page.get("totals").get("myExpenseAmount").asString()).isEqualTo("358.75");
            if (!sort.startsWith("AMOUNT")) {
                assertThat(page.get("days").get(0).get("myExpenseAmount").asString()).isEqualTo("358.75");
            }
        }
        JsonNode filtered = body(200, LocalHttp.get(port, query + "&category=DINING&search=nothing", authorization));
        assertThat(filtered.get("expenses").size()).isZero();
        assertThat(filtered.get("totals").get("myExpenseAmount").asString()).isEqualTo("0.00");
    }

    /**
     * A collection that does not exist, text that is no ID and an empty value are not found, and a second
     * collection is refused.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col11ABadCollectionFilterIsRefused() throws Exception {
        UUID trip = testData.createCollection(userId, "Trip");

        for (String value : List.of(UUID.randomUUID().toString(), "abc", "", trip + "," + trip)) {
            HttpResponse<String> answer =
                    LocalHttp.get(port, EXPENSES + "?collection=" + value, authorization);

            assertThat(body(404, answer).get("code").asString()).isEqualTo("NOT_FOUND");
        }
        assertThat(body(400, LocalHttp.get(port, EXPENSES + "?collection=" + trip + "&collection=" + trip,
                authorization)).get("code").asString()).isEqualTo("INVALID_REQUEST");
    }

    /**
     * Gives the collections of an expense of an answer.
     *
     * @param expense the expense
     * @return each ID and name with a space between, in the order of the answer
     *
     * Throws no exceptions.
     */
    private static List<String> collections(JsonNode expense) {
        return expense.get("collections").valueStream()
                .map(each -> each.get("id").asString() + " " + each.get("name").asString())
                .collect(Collectors.toList());
    }
}
