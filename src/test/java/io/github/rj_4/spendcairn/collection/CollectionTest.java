package io.github.rj_4.spendcairn.collection;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.LocalHttp;
import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.common.UserTransaction;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Adding, renaming, reading and deleting a collection through the API (COL-1, COL-3). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CollectionTest {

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
        authorization = accepted(userId);
    }

    /**
     * Removes the users of the test with their collections.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    @AfterEach
    void deleteUsers() {
        testData.deleteUsers();
    }

    /**
     * A new collection is answered with 201, stored with its name without the spaces around it, and read
     * back.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col1ACollectionIsAddedWithItsNameTrimmed() throws Exception {
        UUID id = UUID.randomUUID();

        JsonNode added = body(201, add(id, "  Mumbai trip  "));

        assertThat(added.get("id").asString()).isEqualTo(id.toString());
        assertThat(added.get("name").asString()).isEqualTo("Mumbai trip");
        assertThat(body(200, LocalHttp.get(port, COLLECTIONS + "/" + id, authorization)).get("name").asString())
                .isEqualTo("Mumbai trip");
    }

    /**
     * The same request again changes nothing. The same ID with another name, and another user's ID, are
     * refused with the same answer.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col1ARetryAddsOneCollectionAndATakenIdIsRefused() throws Exception {
        UUID id = UUID.randomUUID();
        body(201, add(id, "Mumbai trip"));

        body(200, add(id, "Mumbai trip"));
        HttpResponse<String> changed = add(id, "Goa trip");
        String other = accepted(testData.createUser());
        HttpResponse<String> others = add(id, "Mumbai trip", other);

        assertThat(body(409, changed).get("code").asString()).isEqualTo("COLLECTION_ID_CONFLICT");
        assertThat(others.statusCode()).isEqualTo(409);
        assertThat(others.body()).isEqualTo(changed.body());
        assertThat(names(userId)).containsExactly("Mumbai trip");
    }

    /**
     * Two identical requests at the same moment add one collection, and both succeed.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col1IdenticalAddsAtTheSameMomentBothSucceed() throws Exception {
        try (ExecutorService executorService = Executors.newFixedThreadPool(2)) {
            for (int round = 0; round < 10; round++) {
                UUID id = UUID.randomUUID();
                String name = "Trip " + round;
                List<Future<HttpResponse<String>>> sent = new ArrayList<>();
                for (int request = 0; request < 2; request++) {
                    sent.add(executorService.submit(() -> add(id, name)));
                }
                assertThat(List.of(sent.get(0).get(10, TimeUnit.SECONDS).statusCode(),
                        sent.get(1).get(10, TimeUnit.SECONDS).statusCode())).containsExactlyInAnyOrder(200, 201);
            }
        }
        assertThat(names(userId)).hasSize(10);
    }

    /**
     * A user cannot have two collections with the same name, ignoring capitals, also in letters outside
     * English. Another user can have the name.
     *
     * @param first  the name of a stored collection
     * @param second the same name in other capitals
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource({"Mumbai trip, mumbai TRIP", "\u00c9t\u00e9, \u00e9T\u00c9", "\u0394\u0395\u039b, \u03b4\u03b5\u03bb",
        "\u041c\u043e\u0441\u043a\u0432\u0430, \u043c\u043e\u0441\u043a\u0432\u0430"})
    void col1ANameIsUsedOnceIgnoringCapitals(String first, String second) throws Exception {
        body(201, add(UUID.randomUUID(), first));

        JsonNode refusal = body(409, add(UUID.randomUUID(), " " + second + " "));

        assertThat(refusal.get("code").asString()).isEqualTo("COLLECTION_NAME_USED");
        body(201, add(UUID.randomUUID(), second, accepted(testData.createUser())));
        assertThat(names(userId)).containsExactly(first);
    }

    /**
     * A name of 50 characters is taken, counted as the database counts, so an emoji is one.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col1ANameOfFiftyCharactersIsTaken() throws Exception {
        String name = "\ud83d\ude00".repeat(50);

        assertThat(body(201, add(UUID.randomUUID(), name)).get("name").asString()).isEqualTo(name);
        assertThat(names(userId)).containsExactly(name);
    }

    /**
     * A name that breaks a rule is refused with a message for the field, and nothing is stored.
     *
     * @param name the name as JSON
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"null", "\"\"", "\"   \"", "7", "[\"a\"]", "\"a\\u0000\"", "\"a\\nb\"", "\"a\\ud800\"",
        "\"123456789012345678901234567890123456789012345678901\""})
    void col1ABadNameIsRefused(String name) throws Exception {
        String request = "{\"id\": \"" + UUID.randomUUID() + "\", \"name\": " + name + "}";

        JsonNode refusal = body(400, LocalHttp.post(port, COLLECTIONS, request, authorization));

        assertThat(refusal.get("code").asString()).isEqualTo("INVALID_COLLECTION");
        assertThat(refusal.get("errors").has("name")).isTrue();
        assertThat(names(userId)).isEmpty();
    }

    /**
     * A missing ID and one that is no UUID are refused.
     *
     * @param id the ID as JSON
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"null", "7", "\"\"", "\"1-1-1-1-1\""})
    void col1ABadIdIsRefused(String id) throws Exception {
        String request = "{\"id\": " + id + ", \"name\": \"Trip\"}";

        JsonNode refusal = body(400, LocalHttp.post(port, COLLECTIONS, request, authorization));

        assertThat(refusal.get("errors").has("id")).isTrue();
    }

    /**
     * A user has at most 200 collections. A retry of the last one still succeeds.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col1AUserHasAtMostTwoHundred() throws Exception {
        for (int number = 0; number < 199; number++) {
            testData.createCollection(userId, "Collection " + number);
        }
        UUID last = UUID.randomUUID();
        body(201, add(last, "The 200th"));

        JsonNode refusal = body(409, add(UUID.randomUUID(), "The 201st"));

        assertThat(refusal.get("code").asString()).isEqualTo("COLLECTION_LIMIT");
        body(200, add(last, "The 200th"));
        assertThat(names(userId)).hasSize(200);
    }

    /**
     * A collection is renamed, also to its own name in other capitals, and not to another one's name or a
     * bad one. Its place in another user's data does not exist.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col3ACollectionIsRenamed() throws Exception {
        UUID id = UUID.randomUUID();
        body(201, add(id, "Mumbai trip"));
        body(201, add(UUID.randomUUID(), "Kitchen"));

        assertThat(body(200, rename(id, Map.of("name", "MUMBAI TRIP "))).get("name").asString())
                .isEqualTo("MUMBAI TRIP");
        assertThat(body(409, rename(id, Map.of("name", "kitchen"))).get("code").asString())
                .isEqualTo("COLLECTION_NAME_USED");
        assertThat(body(400, rename(id, Map.of())).get("code").asString()).isEqualTo("INVALID_COLLECTION");
        assertThat(body(404, rename(UUID.randomUUID(), Map.of("name", "Any"))).get("code").asString())
                .isEqualTo("NOT_FOUND");
        assertThat(names(userId)).containsExactly("Kitchen", "MUMBAI TRIP");
    }

    /**
     * A deleted collection is gone, and its expenses stay.
     *
     * @throws Exception if a request fails
     */
    @Test
    void col3DeletingKeepsTheExpenses() throws Exception {
        UUID id = testData.createCollection(userId, "Trip");
        testData.putInCollection(userId, id, testData.createExpense(userId));

        assertThat(LocalHttp.send(port, "DELETE", COLLECTIONS + "/" + id, authorization).statusCode()).isEqualTo(204);

        body(404, LocalHttp.get(port, COLLECTIONS + "/" + id, authorization));
        body(404, LocalHttp.send(port, "DELETE", COLLECTIONS + "/" + id, authorization));
        assertThat(userTransaction.execute(userId,
                () -> jdbcTemplate.queryForObject("SELECT count(*) FROM expense", Integer.class))).isEqualTo(1);
    }

    /**
     * Without a session, or without the accepted notice, nothing is answered.
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1CollectionsNeedASessionAndTheNotice() throws Exception {
        String address = COLLECTIONS + "/" + UUID.randomUUID();
        String unaccepted = "Bearer " + testData.createSession(testData.createUser());

        body(401, LocalHttp.get(port, address));
        assertThat(body(403, LocalHttp.get(port, address, unaccepted)).get("code").asString())
                .isEqualTo("NOTICE_REQUIRED");
    }

    /**
     * Asks to add a collection of the test's user.
     *
     * @param id   its ID
     * @param name its name
     * @return the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private HttpResponse<String> add(UUID id, String name) throws IOException, InterruptedException {
        return add(id, name, authorization);
    }

    /**
     * Asks to add a collection.
     *
     * @param id     its ID
     * @param name   its name
     * @param header the {@code Authorization} header
     * @return the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private HttpResponse<String> add(UUID id, String name, String header) throws IOException, InterruptedException {
        return LocalHttp.post(port, COLLECTIONS,
                objectMapper.writeValueAsString(Map.of("id", id.toString(), "name", name)), header);
    }

    /**
     * Asks to rename a collection of the test's user.
     *
     * @param id     its ID
     * @param fields the body
     * @return the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private HttpResponse<String> rename(UUID id, Map<String, Object> fields)
            throws IOException, InterruptedException {
        return LocalHttp.patch(port, COLLECTIONS + "/" + id, objectMapper.writeValueAsString(fields), authorization);
    }

    /**
     * Checks the status of an answer and reads its body.
     *
     * @param status   the status it must have
     * @param response the answer
     * @return the body
     *
     * Throws no exceptions.
     */
    private JsonNode body(int status, HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return objectMapper.readTree(response.body());
    }

    /**
     * Reads the names of a user's collections.
     *
     * @param user the user
     * @return the names, ordered by them
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    private List<String> names(UUID user) {
        return userTransaction.execute(user, () -> jdbcTemplate.queryForList(
                "SELECT name FROM collection ORDER BY name COLLATE \"C\"", String.class));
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
}
