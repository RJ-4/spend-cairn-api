package io.github.rj_4.spendcairn;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.common.UserTransaction;
import java.io.IOException;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.ObjectMapper;

/**
 * Another user's data is answered exactly as data that does not exist, on every endpoint (SEC-1). The
 * endpoints are read from the application, so a new one under {@code /api} fails the first test until it
 * is named here: with an ID of user data in {@link #WITH_ID}, or else in {@link #WITHOUT_ID}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OtherUsersDataTest {

    /**
     * The endpoints that take the ID of an expense or of a collection in their address, each with the bodies
     * to send. The first body is one that the owner's request succeeds with. An endpoint with the ID of
     * something else needs its own data made in the test below.
     */
    private static final Map<String, List<String>> WITH_ID = Map.of(
            "GET /api/v1/expenses/{id}", List.of(""),
            "PATCH /api/v1/expenses/{id}", List.of(
                    "{\"version\": 0, \"description\": \"Changed\", \"category\": \"DINING\"}",
                    "{}",
                    "{\"version\": 7, \"description\": \"Changed\"}",
                    "{\"version\": \"0\"}",
                    "{\"version\": 0, \"billAmount\": \"1\", \"date\": 7, \"repaymentStatus\": \"PENDING\"}"),
            "DELETE /api/v1/expenses/{id}", List.of(""),
            "GET /api/v1/collections/{id}", List.of(""),
            "PATCH /api/v1/collections/{id}", List.of(
                    "{\"name\": \"Changed\"}",
                    "{}",
                    "{\"name\": 7}"),
            "DELETE /api/v1/collections/{id}", List.of(""));

    /** The endpoints that take the ID of a collection and of an expense, which a test of their own checks. */
    private static final Set<String> WITH_TWO_IDS = Set.of(
            "PUT /api/v1/collections/{id}/expenses/{expenseId}",
            "DELETE /api/v1/collections/{id}/expenses/{expenseId}");

    /**
     * The endpoints that act only on what is the caller's own, or on nothing of a user. Adding an expense
     * or a collection takes an ID in its body and answers 409 to a taken one, which {@code ExpenseRetryTest}
     * and {@code collection/CollectionTest} check. The
     * profile, the list and the home summary take no ID of user data, and a test below checks for each that it shows
     * none of another user's.
     */
    private static final Set<String> WITHOUT_ID = Set.of(
            "POST /api/v1/auth/nonce",
            "POST /api/v1/auth/google",
            "POST /api/v1/auth/logout",
            "GET /api/v1/me",
            "DELETE /api/v1/me",
            "PATCH /api/v1/me",
            "GET /api/v1/notice",
            "POST /api/v1/me/notice-acceptance",
            "GET /api/v1/expenses",
            "POST /api/v1/expenses",
            "GET /api/v1/collections",
            "POST /api/v1/collections",
            "GET /api/v1/reports/summary",
            "GET /api/v1/reports/breakdown",
            "GET /api/v1/reports/trend",
            "GET /api/v1/reports/comparison");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping requestMappingHandlerMapping;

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
     * Removes the users of the test with their expenses.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    @AfterEach
    void deleteUsers() {
        testData.deleteUsers();
    }

    /**
     * Every endpoint of the API is named in one of the two lists, and one with a variable in its address
     * is in the list of those with an ID (SEC-1).
     *
     * Throws no exceptions.
     */
    @Test
    void sec1EveryEndpointOfTheApiIsNamedHere() {
        Set<String> endpoints = requestMappingHandlerMapping.getHandlerMethods().keySet().stream()
                .flatMap(mapping -> mapping.getPatternValues().stream()
                        .filter(pattern -> pattern.startsWith("/api/"))
                        // A mapping without a method takes every one.
                        .flatMap(pattern -> mapping.getMethodsCondition().getMethods().isEmpty()
                                ? Stream.of("ANY " + pattern)
                                : mapping.getMethodsCondition().getMethods().stream()
                                        .map(method -> method + " " + pattern)))
                .collect(Collectors.toSet());
        Set<String> named = new HashSet<>(WITHOUT_ID);
        named.addAll(WITH_ID.keySet());
        named.addAll(WITH_TWO_IDS);

        assertThat(endpoints).containsExactlyInAnyOrderElementsOf(named);
        assertThat(WITHOUT_ID).noneMatch(endpoint -> endpoint.contains("{"));
    }

    /**
     * Another user's expense gives the same status, headers and body as an ID that was never used and as
     * a deleted one, whatever is sent, and stays as it is. The owner's request then succeeds, which shows
     * that the ID was a real one for this endpoint (SEC-1).
     *
     * @param endpoint the method and the pattern of the address
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @MethodSource("endpointsWithAnId")
    void sec1AnotherUsersDataIsAnsweredAsDataThatDoesNotExist(String endpoint) throws Exception {
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        String ownerAuthorization = accepted(owner);
        String otherAuthorization = accepted(other);
        String table = endpoint.contains("/collections/") ? "collection" : "expense";
        UUID othersId = create(table, owner);
        UUID deletedId = create(table, other);
        userTransaction.execute(other,
                () -> jdbcTemplate.update("DELETE FROM " + table + " WHERE id = ?", deletedId));
        String row = row(table, owner, othersId);

        for (String body : WITH_ID.get(endpoint)) {
            String unused = answer(endpoint, UUID.randomUUID(), body, otherAuthorization);

            assertThat(unused).startsWith("404").contains("NOT_FOUND");
            assertThat(answer(endpoint, othersId, body, otherAuthorization)).as(body).isEqualTo(unused);
            assertThat(answer(endpoint, deletedId, body, otherAuthorization)).as(body).isEqualTo(unused);
        }
        assertThat(row(table, owner, othersId)).isEqualTo(row);

        assertThat(answer(endpoint, othersId, WITH_ID.get(endpoint).getFirst(), ownerAuthorization))
                .startsWith("2");
    }

    /**
     * A collection or an expense of another user, in either place of the address or in both, is answered
     * as IDs that were never used, and nothing changes. The owner's request with their own two then
     * succeeds (SEC-1, COL-2).
     *
     * @param method {@code PUT} or {@code DELETE}
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"PUT", "DELETE"})
    void sec1Col2AMembershipOfAnothersDataIsAnsweredAsNone(String method) throws Exception {
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        String ownerAuthorization = accepted(owner);
        String otherAuthorization = accepted(other);
        UUID ownersCollection = testData.createCollection(owner, "Test collection");
        UUID ownersExpense = testData.createExpense(owner);
        testData.putInCollection(owner, ownersCollection, ownersExpense);
        UUID othersCollection = testData.createCollection(other, "Test collection");
        UUID othersExpense = testData.createExpense(other);
        String unused = membership(method, UUID.randomUUID(), UUID.randomUUID(), otherAuthorization).body();

        for (List<UUID> pair : List.of(List.of(ownersCollection, ownersExpense),
                List.of(ownersCollection, othersExpense), List.of(othersCollection, ownersExpense))) {
            HttpResponse<String> answer = membership(method, pair.get(0), pair.get(1), otherAuthorization);

            assertThat(answer.statusCode()).isEqualTo(404);
            assertThat(answer.body().replace(pair.get(0).toString(), "").replace(pair.get(1).toString(), ""))
                    .contains("NOT_FOUND", "There is no such collection or expense.");
        }
        assertThat(unused).contains("There is no such collection or expense.");
        assertThat(userTransaction.execute(owner, () -> jdbcTemplate.queryForList(
                "SELECT expense_id FROM collection_expense", UUID.class))).containsExactly(ownersExpense);
        assertThat(userTransaction.execute(other, () -> jdbcTemplate.queryForList(
                "SELECT expense_id FROM collection_expense", UUID.class))).isEmpty();

        assertThat(membership(method, ownersCollection, ownersExpense, ownerAuthorization).statusCode())
                .isEqualTo(200);
    }

    /**
     * Asks to put an expense in a collection or to take it out.
     *
     * @param method        {@code PUT} or {@code DELETE}
     * @param collection    the ID of the collection
     * @param expense       the ID of the expense
     * @param authorization the {@code Authorization} header
     * @return the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private HttpResponse<String> membership(String method, UUID collection, UUID expense, String authorization)
            throws IOException, InterruptedException {
        return LocalHttp.send(port, method, "/api/v1/collections/" + collection + "/expenses/" + expense,
                authorization);
    }

    /**
     * Another user's collection filters no list and cannot be given to an expense (SEC-1, COL-2).
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1Col2AnothersCollectionIsNotUsedByTheListOrAnExpense() throws Exception {
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        accepted(owner);
        String otherAuthorization = accepted(other);
        UUID ownersCollection = testData.createCollection(owner, "Test collection");
        UUID othersExpense = testData.createExpense(other);
        String list = "/api/v1/expenses?period=ALL_TIME&collection=";

        HttpResponse<String> owners = LocalHttp.get(port, list + ownersCollection, otherAuthorization);
        HttpResponse<String> unused = LocalHttp.get(port, list + UUID.randomUUID(), otherAuthorization);
        HttpResponse<String> edited = LocalHttp.patch(port, "/api/v1/expenses/" + othersExpense,
                "{\"version\": 0, \"collectionIds\": [\"" + ownersCollection + "\"]}", otherAuthorization);

        assertThat(owners.statusCode()).isEqualTo(404);
        assertThat(owners.body()).isEqualTo(unused.body());
        assertThat(edited.statusCode()).isEqualTo(400);
        assertThat(edited.body()).contains("INVALID_EXPENSE", "collectionIds");
        assertThat(userTransaction.execute(owner, () -> jdbcTemplate.queryForObject(
                "SELECT count(*) FROM collection_expense", Integer.class))).isZero();
    }

    /**
     * The list of collections of a user holds none of another user's, and no year of their expenses
     * (SEC-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1TheListOfCollectionsShowsNothingOfAnotherUser() throws Exception {
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        accepted(owner);
        String otherAuthorization = accepted(other);
        testData.putInCollection(owner, testData.createCollection(owner, "Test collection"),
                testData.createExpense(owner));

        HttpResponse<String> list = LocalHttp.get(port, "/api/v1/collections", otherAuthorization);

        assertThat(list.statusCode()).isEqualTo(200);
        assertThat(list.body()).contains("\"count\":0", "\"sections\":[]", "\"expenseYears\":[]");
    }

    /**
     * The list of a user holds none of another user's expenses, and its totals count none of them, also
     * with a filter and with the cursor of the other user's list (SEC-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1TheListShowsNothingOfAnotherUser() throws Exception {
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        String ownerAuthorization = accepted(owner);
        String otherAuthorization = accepted(other);
        // More than a page, so that the owner's list has a cursor. They are dated 15 January 2026.
        for (int expense = 0; expense < 31; expense++) {
            testData.createExpense(owner);
        }
        String period = "/api/v1/expenses?period=CUSTOM&from=2026-01-01&to=2026-01-31";
        String ownersList = LocalHttp.get(port, period, ownerAuthorization).body();
        assertThat(ownersList).contains("\"totalPaidAmount\":\"15500.00\"");
        String cursor = new ObjectMapper().readTree(ownersList).get("nextCursor").asString();
        String byAmount = period + "&sort=AMOUNT_HIGH";
        String amountCursor = new ObjectMapper().readTree(LocalHttp.get(port, byAmount, ownerAuthorization).body())
                .get("nextCursor").asString();

        for (String path : List.of(period, period + "&category=OTHER", period + "&cursor=" + cursor,
                period + "&sort=OLDEST", byAmount, byAmount + "&cursor=" + amountCursor,
                period + "&sort=AMOUNT_LOW")) {
            HttpResponse<String> list = LocalHttp.get(port, path, otherAuthorization);

            assertThat(list.statusCode()).as(path).isEqualTo(200);
            assertThat(list.body()).as(path).contains("\"expenses\":[]", "\"nextCursor\":null",
                    "\"myExpenseAmount\":\"0.00\"", "\"totalPaidAmount\":\"0.00\"",
                    "\"pendingBackAmount\":\"0.00\"");
        }
    }

    /**
     * The home summary of a user counts none of another user's expenses, in any total or category (SEC-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1TheHomeSummaryCountsNothingOfAnotherUser() throws Exception {
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        String ownerAuthorization = accepted(owner);
        String otherAuthorization = accepted(other);
        // Dated 15 January 2026.
        testData.createExpense(owner);
        String summary = "/api/v1/reports/summary?period=CUSTOM&from=2026-01-01&to=2026-01-31";

        assertThat(LocalHttp.get(port, summary, ownerAuthorization).body())
                .contains("\"hasExpenses\":true", "\"totalPaidAmount\":\"500.00\"");
        HttpResponse<String> others = LocalHttp.get(port, summary, otherAuthorization);

        assertThat(others.statusCode()).isEqualTo(200);
        assertThat(others.body()).contains("\"hasExpenses\":false", "\"myExpenseAmount\":\"0.00\"",
                "\"totalPaidAmount\":\"0.00\"", "\"pendingBackAmount\":\"0.00\"", "\"myExpenseCategories\":[]",
                "\"totalPaidCategories\":[]");
    }

    /**
     * The comparison of a user counts none of another user's expenses, in either month or view, and shows
     * none of their earlier years (SEC-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1Ana3TheComparisonShowsNothingOfAnotherUser() throws Exception {
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        String ownerAuthorization = accepted(owner);
        String otherAuthorization = accepted(other);
        // Made on 15 January 2026: the shown month of the first address, and the other one of the second.
        testData.createExpense(owner);
        String january = "/api/v1/reports/comparison?month=2026-01";
        String february = "/api/v1/reports/comparison?month=2026-02";

        assertThat(LocalHttp.get(port, january, ownerAuthorization).body()).contains("\"total\":\"500.00\"");
        assertThat(LocalHttp.get(port, february, ownerAuthorization).body())
                .contains("\"hasEarlierData\":true", "\"withTotal\":\"500.00\"");
        for (String comparison : List.of(january, february)) {
            HttpResponse<String> others = LocalHttp.get(port, comparison, otherAuthorization);

            assertThat(others.statusCode()).isEqualTo(200);
            assertThat(others.body())
                    .contains("\"hasEarlierData\":false", "\"otherYears\":[]", "\"categories\":[]")
                    .doesNotContain("500.00");
        }
    }

    /**
     * The breakdown of a user counts none of another user's expenses, in either view (SEC-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1Ana1TheBreakdownCountsNothingOfAnotherUser() throws Exception {
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        String ownerAuthorization = accepted(owner);
        String otherAuthorization = accepted(other);
        // Dated 15 January 2026.
        testData.createExpense(owner);
        String breakdown = "/api/v1/reports/breakdown?period=CUSTOM&from=2026-01-01&to=2026-01-31";

        assertThat(LocalHttp.get(port, breakdown, ownerAuthorization).body())
                .contains("\"hasExpenses\":true", "\"total\":\"500.00\"");
        HttpResponse<String> others = LocalHttp.get(port, breakdown, otherAuthorization);

        assertThat(others.statusCode()).isEqualTo(200);
        assertThat(others.body()).contains("\"hasExpenses\":false",
                "\"myExpenses\":{\"total\":\"0.00\",\"categories\":[]}",
                "\"totalPaid\":{\"total\":\"0.00\",\"categories\":[]}");
    }

    /**
     * The trend of a user counts none of another user's expenses, in either view (SEC-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1Ana2TheTrendCountsNothingOfAnotherUser() throws Exception {
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        String ownerAuthorization = accepted(owner);
        String otherAuthorization = accepted(other);
        // Dated 15 January 2026.
        testData.createExpense(owner);
        String trend = "/api/v1/reports/trend?month=2026-01";

        assertThat(LocalHttp.get(port, trend, ownerAuthorization).body()).contains("\"500.00\"");
        HttpResponse<String> others = LocalHttp.get(port, trend, otherAuthorization);

        assertThat(others.statusCode()).isEqualTo(200);
        assertThat(others.body()).doesNotContain("500.00")
                .contains("\"dayTotals\":{\"myExpenseAmount\":\"0.00\",\"totalPaidAmount\":\"0.00\"}",
                        "\"yearTotals\":{\"myExpenseAmount\":\"0.00\",\"totalPaidAmount\":\"0.00\"}");
    }

    /**
     * The profile counts none of another user's expenses, and a change of the name changes none of
     * another account, also if the body names it (SEC-1, PROF-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1Prof1TheProfileShowsAndChangesNothingOfAnotherUser() throws Exception {
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        String ownerAuthorization = accepted(owner);
        String otherAuthorization = accepted(other);
        jdbcTemplate.update("UPDATE app_user SET display_name = 'Owner' WHERE id = ?", owner);
        testData.createExpense(owner);

        HttpResponse<String> changed = LocalHttp.patch(port, "/api/v1/me",
                "{\"displayName\": \"Changed\", \"id\": \"" + owner + "\", \"userId\": \"" + owner + "\"}",
                otherAuthorization);

        assertThat(changed.statusCode()).isEqualTo(200);
        assertThat(changed.body()).contains("\"displayName\":\"Changed\"", "\"expenseCount\":0");
        assertThat(LocalHttp.get(port, "/api/v1/me", ownerAuthorization).body())
                .contains("\"displayName\":\"Owner\"", "\"expenseCount\":1");
    }

    /**
     * Deleting an account removes nothing of another user, also if the request names that user in its
     * address or body (PROF-3, SEC-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1Prof3DeletingAnAccountLeavesAnotherUsersData() throws Exception {
        UUID owner = testData.createUser();
        UUID other = testData.createUser();
        String ownerAuthorization = accepted(owner);
        String otherAuthorization = accepted(other);
        UUID ownersId = testData.createExpense(owner);
        String row = row("expense", owner, ownersId);

        HttpResponse<String> deletion = LocalHttp.exchange(port, "DELETE", "/api/v1/me?userId=" + owner,
                BodyPublishers.ofString("{\"userId\": \"" + owner + "\"}"), "X-App-Version", "0.1.0",
                "X-Forwarded-For", LocalHttp.newAddress(), "Authorization", otherAuthorization,
                "Content-Type", "application/json");

        assertThat(deletion.statusCode()).isEqualTo(204);
        assertThat(row("expense", owner, ownersId)).isEqualTo(row);
        assertThat(LocalHttp.get(port, "/api/v1/me", ownerAuthorization).statusCode()).isEqualTo(200);
        assertThat(LocalHttp.get(port, "/api/v1/me", otherAuthorization).statusCode()).isEqualTo(401);
    }

    /**
     * Makes the data whose ID an endpoint takes.
     *
     * @param table the table of it: {@code expense} or {@code collection}
     * @param user  the user who owns it
     * @return its ID
     * @throws org.springframework.dao.DataAccessException if the database refuses the row
     */
    private UUID create(String table, UUID user) {
        return table.equals("collection") ? testData.createCollection(user, "Test " + UUID.randomUUID())
                : testData.createExpense(user);
    }

    /**
     * Gives the endpoints with an ID, for the test above.
     *
     * @return their methods and patterns
     *
     * Throws no exceptions.
     */
    private static Stream<String> endpointsWithAnId() {
        return WITH_ID.keySet().stream().sorted();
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
        assertThat(LocalHttp.post(port, "/api/v1/me/notice-acceptance", acceptance, header).statusCode())
                .isEqualTo(204);
        return header;
    }

    /**
     * Sends a request and writes down all that the answer shows, so that two can be compared. The date of
     * the answer is left out, and the ID that was sent is replaced where the answer repeats the address.
     *
     * @param endpoint      the method and the pattern of the address
     * @param id            the ID to put into the address
     * @param body          the body, or an empty string for none
     * @param authorization the {@code Authorization} header
     * @return the status, the headers and the body
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private String answer(String endpoint, UUID id, String body, String authorization)
            throws IOException, InterruptedException {
        String[] parts = endpoint.split(" ");
        BodyPublisher publisher = body.isEmpty() ? BodyPublishers.noBody() : BodyPublishers.ofString(body);
        HttpResponse<String> response = LocalHttp.exchange(port, parts[0], parts[1].replace("{id}", id.toString()),
                publisher, "X-App-Version", "0.1.0", "X-Forwarded-For", LocalHttp.newAddress(),
                "Authorization", authorization, "Content-Type", "application/json");
        String headers = response.headers().map().entrySet().stream()
                .filter(header -> !header.getKey().equalsIgnoreCase("date"))
                .map(header -> header.getKey() + "=" + header.getValue())
                .sorted()
                .collect(Collectors.joining("; "));
        return response.statusCode() + " " + headers + " " + response.body().replace(id.toString(), "{id}");
    }

    /**
     * Reads a stored expense or collection as text, as its owner.
     *
     * @param table its table
     * @param owner the user who owns it
     * @param id    its ID
     * @return the whole row
     * @throws org.springframework.dao.DataAccessException if there is no such row
     */
    private String row(String table, UUID owner, UUID id) {
        return userTransaction.execute(owner, () -> jdbcTemplate.queryForObject(
                "SELECT t::text FROM " + table + " t WHERE id = ?", String.class, id));
    }
}
