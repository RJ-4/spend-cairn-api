package io.github.rj_4.spendcairn.user;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.LocalHttp;
import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.common.UserTransaction;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The profile through the API of the running application, against the real database: what
 * {@code GET /api/v1/me} shows (PROF-1, PROF-2) and the change of the display name (PROF-1).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ProfileTest {

    private static final String ME = "/api/v1/me";

    private final ObjectMapper objectMapper = new ObjectMapper();

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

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
     * Removes the users of the test with their logins and expenses.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    @AfterEach
    void deleteUsers() {
        testData.deleteUsers();
    }

    /**
     * Of the stored address the profile shows the first two characters before the {@code @}, or only the
     * first one if there are two or fewer, and the domain (PROF-1).
     *
     * @param email the stored address
     * @param shown what the profile gives
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource({"asha.test@example.com, as***@example.com", "abc@example.com, ab***@example.com",
            "ab@example.com, a***@example.com", "a@example.com, a***@example.com"})
    void prof1TheProfileShowsTheEmailMasked(String email, String shown) throws Exception {
        UUID user = testData.createUser();
        addLogin(user, email);

        JsonNode profile = profile(accepted(user));

        assertThat(profile.get("email").asString()).isEqualTo(shown);
    }

    /**
     * An account whose login has no address, or that has no login, has no email in its profile (PROF-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void prof1WithoutAnAddressTheEmailIsNull() throws Exception {
        UUID withoutAddress = testData.createUser();
        addLogin(withoutAddress, null);

        assertThat(profile(accepted(withoutAddress)).get("email").isNull()).isTrue();
        assertThat(profile(accepted(testData.createUser())).get("email").isNull()).isTrue();
    }

    /**
     * The profile counts the user's own expenses of every date, and no one else's. It also gives the
     * name, the masked address and the notice versions, before the notice is accepted too (PROF-1,
     * PROF-2).
     *
     * @throws Exception if a request fails
     */
    @Test
    void prof2TheProfileCountsTheOwnExpensesOfAllDates() throws Exception {
        UUID user = testData.createUser();
        UUID other = testData.createUser();
        addLogin(user, "asha.test@example.com");
        addLogin(other, "other@example.org");
        testData.createExpense(user);
        UUID old = testData.createExpense(user);
        userTransaction.execute(user,
                () -> jdbcTemplate.update("UPDATE expense SET expense_date = '1950-01-01' WHERE id = ?", old));
        testData.createExpense(other);
        testData.createExpense(other);
        testData.createExpense(other);

        HttpResponse<String> response = LocalHttp.get(port, ME, "Bearer " + testData.createSession(user));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("{\"displayName\":\"Test user\",\"email\":\"as***@example.com\","
                + "\"expenseCount\":2,\"noticeVersion\":" + LocalHttp.noticeVersion(port)
                + ",\"acceptedNoticeVersion\":null}");
    }

    /**
     * A name of 1 to 50 characters is stored without the spaces around it, and the answer is the profile.
     * Characters are counted as code points, so an emoji is one (PROF-1).
     *
     * @param sent the name as it is sent, as the key, and as it is stored, as the value
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @MethodSource("takenNames")
    void prof1ANameOf1To50CharactersIsStored(Map.Entry<String, String> sent) throws Exception {
        UUID user = testData.createUser();
        String authorization = accepted(user);

        HttpResponse<String> response = change(objectMapper.writeValueAsString(
                Map.of("displayName", sent.getKey())), authorization);

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(objectMapper.readTree(response.body()).get("displayName").asString()).isEqualTo(sent.getValue());
        assertThat(response.body()).isEqualTo(LocalHttp.get(port, ME, authorization).body());
        assertThat(storedName(user)).isEqualTo(sent.getValue());
    }

    /**
     * A name that is missing, empty, too long, not a string, or has a character that is a control
     * character or cannot be stored is refused with a message for the field, and the stored name stays
     * (PROF-1). The bodies are raw JSON, because Java would change half of a surrogate pair.
     *
     * @param body    the request body
     * @param message the message of the field
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @MethodSource("refusedNames")
    void prof1AnotherNameIsRefused(String body, String message) throws Exception {
        UUID user = testData.createUser();
        String authorization = accepted(user);

        HttpResponse<String> response = change(body, authorization);

        assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
        JsonNode problem = objectMapper.readTree(response.body());
        assertThat(problem.get("code").asString()).isEqualTo("INVALID_REQUEST");
        assertThat(problem.get("errors").get("displayName").asString()).isEqualTo(message);
        assertThat(storedName(user)).isEqualTo("Test user");
    }

    /**
     * Changing the name needs the accepted privacy notice, unlike reading the profile (PROF-1,
     * design 5.3).
     *
     * @throws Exception if a request fails
     */
    @Test
    void prof1ChangingTheNameNeedsTheNotice() throws Exception {
        UUID user = testData.createUser();

        HttpResponse<String> response = change("{\"displayName\": \"Asha\"}",
                "Bearer " + testData.createSession(user));

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.body()).contains("\"NOTICE_REQUIRED\"");
        assertThat(storedName(user)).isEqualTo("Test user");
    }

    /**
     * Gives names that are taken, each with what is stored.
     *
     * @return the pairs
     *
     * Throws no exceptions.
     */
    private static Stream<Map.Entry<String, String>> takenNames() {
        String emoji = "\uD83D\uDE00";
        return Stream.of(
                Map.entry("A", "A"),
                Map.entry("n".repeat(50), "n".repeat(50)),
                Map.entry(emoji.repeat(50), emoji.repeat(50)),
                Map.entry("  Asha Test\t\n", "Asha Test"),
                Map.entry(" " + "n".repeat(50) + " ", "n".repeat(50)));
    }

    /**
     * Gives bodies whose name is refused, each with the message.
     *
     * @return the arguments
     *
     * Throws no exceptions.
     */
    private static Stream<Arguments> refusedNames() {
        String tooLong = "Must be at most 50 characters.";
        String bad = "Has a character that cannot be stored.";
        return Stream.of(
                        new String[] {"{}", "Required."},
                        new String[] {"{\"displayName\": null}", "Required."},
                        new String[] {"{\"displayName\": \"\"}", "Required."},
                        new String[] {"{\"displayName\": \"   \"}", "Required."},
                        new String[] {"{\"displayName\": 7}", "Must be text."},
                        new String[] {"{\"displayName\": true}", "Must be text."},
                        new String[] {"{\"displayName\": [\"Asha\"]}", "Must be text."},
                        new String[] {"{\"displayName\": {\"first\": \"Asha\"}}", "Must be text."},
                        new String[] {"{\"displayName\": \"" + "n".repeat(51) + "\"}", tooLong},
                        new String[] {"{\"displayName\": \"A\\u0000\"}", bad},
                        new String[] {"{\"displayName\": \"A\\nB\"}", bad},
                        new String[] {"{\"displayName\": \"A\\u007fB\"}", bad},
                        new String[] {"{\"displayName\": \"A\\u0085B\"}", bad},
                        new String[] {"{\"displayName\": \"A\\ud83d\"}", bad})
                .map(pair -> Arguments.of((Object[]) pair));
    }

    /**
     * Gives a user a Google login.
     *
     * @param user  the account
     * @param email the address of the login, or null
     * @throws org.springframework.dao.DataAccessException if the row cannot be added
     */
    private void addLogin(UUID user, String email) {
        jdbcTemplate.update("INSERT INTO user_identity (provider, subject, user_id, email) VALUES ('GOOGLE', ?, ?, ?)",
                "profile-test-" + user, user, email);
    }

    /**
     * Starts a session of a user and accepts the privacy notice for them.
     *
     * @param user the account
     * @return the {@code Authorization} header of the session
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
     * Reads the profile.
     *
     * @param authorization the {@code Authorization} header
     * @return the answer's body
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private JsonNode profile(String authorization) throws IOException, InterruptedException {
        HttpResponse<String> response = LocalHttp.get(port, ME, authorization);
        assertThat(response.statusCode()).isEqualTo(200);
        return objectMapper.readTree(response.body());
    }

    /**
     * Sends a change of the profile.
     *
     * @param body          the request body
     * @param authorization the {@code Authorization} header
     * @return the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private HttpResponse<String> change(String body, String authorization)
            throws IOException, InterruptedException {
        return LocalHttp.patch(port, ME, body, authorization);
    }

    /**
     * Reads the stored name of an account.
     *
     * @param user the account
     * @return the name
     * @throws org.springframework.dao.DataAccessException if there is no such account
     */
    private String storedName(UUID user) {
        return jdbcTemplate.queryForObject("SELECT display_name FROM app_user WHERE id = ?", String.class, user);
    }
}
