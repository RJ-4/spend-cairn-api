package io.github.rj_4.spendcairn.collection;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.LocalHttp;
import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.common.UserTransaction;
import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** The list of collections and what one collection holds (COL-5 to COL-10). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CollectionListTest {

    private static final String COLLECTIONS = "/api/v1/collections";

    private final ObjectMapper objectMapper = new ObjectMapper();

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
     * A user without collections gets no sections.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col7WithoutCollectionsThereAreNoSections() throws Exception {
        JsonNode list = list("");

        assertThat(list.get("from").asString()).isEqualTo("1900-01-01");
        assertThat(list.get("count").asInt()).isZero();
        assertThat(list.get("sectioned").asBoolean()).isTrue();
        assertThat(list.get("expenseYears").size()).isZero();
        assertThat(list.get("sections").size()).isZero();
        assertThat(list("sort=AMOUNT_HIGH").get("sectioned").asBoolean()).isFalse();
    }

    /**
     * In all time the orders by date separate the collections by the year of their latest expense, with
     * the empty ones first, the one created last before the others. The orders by amount have one section.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col7Col8AllTimeSeparatesByYearAndPutsEmptyOnesFirst() throws Exception {
        collection("Old", "2022-12-31:900");
        collection("Empty one");
        collection("New", "2022-01-01:10", "2024-02-01:20");
        collection("Empty two");
        collection("Same day", "2024-02-01:5");

        assertThat(names(list(""))).isEqualTo("[null: Empty two, Empty one][2024: Same day, New][2022: Old]");
        assertThat(names(list("sort=NEWEST"))).isEqualTo(names(list("")));
        assertThat(names(list("sort=OLDEST"))).isEqualTo("[null: Empty two, Empty one][2022: Old][2024: Same day, New]");
        assertThat(names(list("sort=AMOUNT_HIGH"))).isEqualTo("[null: Empty two, Empty one, Old, New, Same day]");
        assertThat(names(list("sort=AMOUNT_LOW"))).isEqualTo("[null: Empty two, Empty one, Same day, New, Old]");
        assertThat(list("").get("expenseYears").toString()).isEqualTo("[2024,2022]");
        assertThat(list("").get("count").asInt()).isEqualTo(5);
    }

    /**
     * A year lists only the collections with an expense in it, each with its full total, and the part of
     * the year below it only if some expenses are outside.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col5Col6APeriodShowsTheFullTotalAndItsPart() throws Exception {
        collection("Across", "2022-12-31:100", "2023-01-01:40.50");
        collection("Inside", "2023-06-01:7");
        collection("Outside", "2022-06-01:1");
        collection("Empty");

        JsonNode list = list("period=CUSTOM&from=2023-01-01&to=2023-12-31");

        assertThat(names(list)).isEqualTo("[null: Inside, Across]");
        assertThat(list.get("sectioned").asBoolean()).isFalse();
        assertThat(list.get("expenseYears").toString()).isEqualTo("[2023,2022]");
        JsonNode across = list.get("sections").get(0).get("collections").get(1);
        assertThat(across.get("expenseCount").asInt()).isEqualTo(2);
        assertThat(across.get("firstDate").asString()).isEqualTo("2022-12-31");
        assertThat(across.get("lastDate").asString()).isEqualTo("2023-01-01");
        assertThat(across.get("myExpenseAmount").asString()).isEqualTo("140.50");
        assertThat(across.get("periodMyExpenseAmount").asString()).isEqualTo("40.50");
        assertThat(list.get("sections").get(0).get("collections").get(0).get("periodMyExpenseAmount").isNull())
                .isTrue();
    }

    /**
     * The search finds the collections whose name holds every word, ignoring capitals, and takes a
     * character of patterns as itself. A blank search is none.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col9TheSearchMatchesEveryWordOfTheName() throws Exception {
        collection("Goa trip", "2024-01-01:1");
        collection("Goa winter", "2023-01-01:1");
        collection("100% home");

        assertThat(names(list("search=goa"))).isEqualTo("[2024: Goa trip][2023: Goa winter]");
        assertThat(list("search=goa").get("count").asInt()).isEqualTo(2);
        assertThat(names(list("search=" + encoded("TRIP goa")))).isEqualTo("[2024: Goa trip]");
        assertThat(names(list("search=" + encoded("%")))).isEqualTo("[null: 100% home]");
        assertThat(names(list("search=_"))).isEmpty();
        assertThat(list("search=nothing").get("count").asInt()).isZero();
        assertThat(list("search=" + encoded("  ")).get("count").asInt()).isEqualTo(3);
        assertThat(list("search=nothing").get("expenseYears").toString()).isEqualTo("[2024,2023]");
    }

    /**
     * A parameter that the list does not take is refused.
     *
     * @param query the parameters
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"period=", "period=WEEK", "period=CURRENT_MONTH", "period=LAST_YEAR",
        "period=PREVIOUS_MONTH", "period=CUSTOM", "back=1", "period=CURRENT_YEAR&back=-1", "sort=", "sort=newest",
        "sort=NEWEST&sort=NEWEST", "search=a&search=b"})
    void col5ABadParameterIsRefused(String query) throws Exception {
        HttpResponse<String> answer = LocalHttp.get(port, COLLECTIONS + "?" + query, authorization);

        assertThat(answer.statusCode()).as(answer.body()).isEqualTo(400);
        assertThat(answer.body()).contains("INVALID_REQUEST");
    }

    /**
     * One collection gives its count, dates, totals and the own expense of each category. An empty one has
     * no dates and totals of 0.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col10ACollectionGivesWhatItHolds() throws Exception {
        UUID empty = testData.createCollection(userId, "Empty");
        UUID trip = testData.createCollection(userId, "Trip");
        put(trip, testData.createExpense(userId, "500", "500", "200", "PENDING"));
        put(trip, testData.createExpense(userId, "100", "100", "100", "RECEIVED"));

        assertThat(body(LocalHttp.get(port, COLLECTIONS + "/" + empty, authorization)))
                .isEqualTo(objectMapper.readTree("""
                        {"id": "%s", "name": "Empty", "expenseCount": 0, "firstDate": null, "lastDate": null,
                         "totals": {"myExpenseAmount": "0.00", "totalPaidAmount": "0.00",
                                    "pendingBackAmount": "0.00"},
                         "categories": []}
                        """.formatted(empty)));
        JsonNode full = body(LocalHttp.get(port, COLLECTIONS + "/" + trip, authorization));
        assertThat(full.get("expenseCount").asInt()).isEqualTo(2);
        assertThat(full.get("totals")).isEqualTo(objectMapper.readTree("""
                {"myExpenseAmount": "300.00", "totalPaidAmount": "600.00", "pendingBackAmount": "200.00"}"""));
        assertThat(full.get("categories"))
                .isEqualTo(objectMapper.readTree("[{\"category\": \"OTHER\", \"amount\": \"300.00\"}]"));
    }

    /**
     * Creates a collection with expenses of the test's user.
     *
     * @param name     its name
     * @param expenses each as its date and amount, with a colon between
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be written
     */
    private void collection(String name, String... expenses) {
        UUID collection = testData.createCollection(userId, name);
        for (String expense : expenses) {
            String[] parts = expense.split(":");
            UUID id = testData.createExpense(userId, parts[1], parts[1], "0", null);
            userTransaction.execute(userId, () -> jdbcTemplate.update(
                    "UPDATE expense SET expense_date = ? WHERE id = ?", LocalDate.parse(parts[0]), id));
            put(collection, id);
        }
    }

    /**
     * Puts an expense of the test's user in a collection.
     *
     * @param collection the collection
     * @param expense    the expense
     *
     * @throws org.springframework.dao.DataAccessException if the row cannot be written
     */
    private void put(UUID collection, UUID expense) {
        testData.putInCollection(userId, collection, expense);
    }

    /**
     * Gets the list.
     *
     * @param query the parameters
     * @return the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private JsonNode list(String query) throws IOException, InterruptedException {
        return body(LocalHttp.get(port, COLLECTIONS + "?" + query, authorization));
    }

    /**
     * Checks that a request succeeded and reads its answer.
     *
     * @param response the answer
     * @return its body
     *
     * Throws no exceptions.
     */
    private JsonNode body(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return objectMapper.readTree(response.body());
    }

    /**
     * Writes the sections of a list briefly.
     *
     * @param list the answer of the list
     * @return each section as its year and names, in order
     *
     * Throws no exceptions.
     */
    private static String names(JsonNode list) {
        StringBuilder text = new StringBuilder();
        for (JsonNode section : list.get("sections")) {
            List<String> names = section.get("collections").valueStream()
                    .map(collection -> collection.get("name").asString())
                    .toList();
            text.append('[').append(section.get("year").isNull() ? "null" : section.get("year").asString())
                    .append(": ").append(String.join(", ", names)).append(']');
        }
        return text.toString();
    }

    /**
     * Writes a value as it goes in an address.
     *
     * @param value the value
     * @return the value with its special characters escaped
     *
     * Throws no exceptions.
     */
    private static String encoded(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
