package io.github.rj_4.spendcairn.user.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

import io.github.rj_4.spendcairn.LocalHttp;
import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.user.model.PrivacyNotice;
import io.github.rj_4.spendcairn.user.service.AccountService;
import java.io.IOException;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The privacy notice and its acceptance, through the API of the running application, against the real
 * PostgreSQL. There is no expense endpoint yet, so {@link StandInExpenses} stands for every endpoint
 * that is not exempt: nothing about it says that it needs the acceptance.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(NoticeTest.StandInExpenses.class)
class NoticeTest {

    private static final Instant NOW = Instant.parse("2026-01-15T10:00:00Z");
    private static final String NOTICE = "/api/v1/notice";
    private static final String ME = "/api/v1/me";
    private static final String ACCEPT = "/api/v1/me/notice-acceptance";
    private static final String EXPENSES = "/api/v1/stand-in-expenses";

    /** The version of the notice as it is written now. The tests never write the number itself. */
    private static final int CURRENT = new PrivacyNoticeConfig().privacyNotice().version();

    private final ObjectMapper objectMapper = new ObjectMapper();

    @TestBean
    private Clock clock;

    @MockitoSpyBean
    private PrivacyNotice privacyNotice;

    @MockitoSpyBean
    private AccountService accountService;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    private TestData testData;

    /**
     * Gives the application a clock that stands still, in place of its own.
     *
     * @return the clock
     *
     * Throws no exceptions.
     */
    static Clock clock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }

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
     * Removes the users that a test created, with their sessions.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    @AfterEach
    void cleanUp() {
        testData.deleteUsers();
    }

    /**
     * Checks that the login screen, which has no session, can read the notice, and so can a user who has
     * not accepted it.
     *
     * @throws Exception if a request fails
     */
    @Test
    void priv1TheNoticeCanBeReadWithoutLogin() throws Exception {
        HttpResponse<String> response = LocalHttp.get(port, NOTICE);

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = read(response);
        assertThat(body.propertyNames()).containsExactlyInAnyOrder("version", "title", "paragraphs");
        assertThat(body.get("version").asInt()).isEqualTo(CURRENT);
        assertThat(body.get("title").asString()).isEqualTo("Privacy notice");
        assertThat(body.get("paragraphs").valueStream().map(JsonNode::asString).toList())
                .isEqualTo(new PrivacyNoticeConfig().privacyNotice().paragraphs());
        assertThat(LocalHttp.get(port, NOTICE, bearer(testData.createUser())).statusCode()).isEqualTo(200);
    }

    /**
     * Checks that reading the notice needs no session but still passes the checks of every request: the
     * app's version and the size of the body.
     *
     * @throws Exception if a request fails
     */
    @Test
    void app2TheNoticeStillNeedsTheAppVersionAndASmallBody() throws Exception {
        assertProblem(LocalHttp.exchange(port, "GET", NOTICE, BodyPublishers.noBody()), 426, "UPDATE_REQUIRED");
        assertProblem(LocalHttp.exchange(port, "GET", NOTICE, BodyPublishers.ofByteArray(new byte[64 * 1024 + 1]),
                "X-App-Version", "0.1.0", "X-Forwarded-For", LocalHttp.newAddress()), 413, "REQUEST_TOO_LARGE");
    }

    /**
     * Checks that only reading the notice is open: another method on its address needs a session, and
     * then the acceptance.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth6OnlyReadingTheNoticeIsOpen() throws Exception {
        assertProblem(LocalHttp.post(port, NOTICE, "{}"), 401, "UNAUTHENTICATED");
        assertProblem(LocalHttp.post(port, NOTICE, "{}", bearer(testData.createUser())), 403, "NOTICE_REQUIRED");
    }

    /**
     * Checks that expenses cannot be read or written before the notice is accepted, and can afterwards.
     * An address that does not exist is refused in the same way.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth5ExpensesCannotBeUsedBeforeAccepting() throws Exception {
        String token = bearer(testData.createUser());

        assertProblem(LocalHttp.get(port, EXPENSES, token), 403, "NOTICE_REQUIRED");
        assertProblem(LocalHttp.post(port, EXPENSES, "{}", token), 403, "NOTICE_REQUIRED");
        assertProblem(LocalHttp.send(port, "DELETE", EXPENSES, token), 403, "NOTICE_REQUIRED");
        assertProblem(LocalHttp.get(port, "/api/v1/nothing", token), 403, "NOTICE_REQUIRED");
        assertProblem(LocalHttp.send(port, "PATCH", ME, token), 403, "NOTICE_REQUIRED");

        assertThat(accept(token, CURRENT).statusCode()).isEqualTo(204);

        assertThat(LocalHttp.get(port, EXPENSES, token).statusCode()).isEqualTo(200);
        assertThat(LocalHttp.post(port, EXPENSES, "{}", token).statusCode()).isEqualTo(200);
    }

    /**
     * Checks that without a session the answer is still that there is none, not that the notice is
     * missing.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth6WithoutASessionExpensesAreUnauthenticated() throws Exception {
        assertProblem(LocalHttp.get(port, EXPENSES), 401, "UNAUTHENTICATED");
        assertProblem(LocalHttp.get(port, EXPENSES, "Bearer made-up-token"), 401, "UNAUTHENTICATED");
    }

    /**
     * Checks the endpoints that need no acceptance: the profile, which says that nothing is accepted,
     * account deletion, the login endpoints for a phone that still sends its token, and logout. Deleting
     * an account is not built yet, so its answer is that the method is not known, and not that the
     * notice is missing.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth5TheExemptEndpointsWorkBeforeAccepting() throws Exception {
        String token = bearer(testData.createUser());

        HttpResponse<String> profile = LocalHttp.get(port, ME, token);
        assertThat(profile.statusCode()).isEqualTo(200);
        assertThat(profile.body())
                .isEqualTo("{\"displayName\":\"Test user\",\"email\":null,\"expenseCount\":0,\"noticeVersion\":" + CURRENT
                        + ",\"acceptedNoticeVersion\":null}");
        assertProblem(LocalHttp.send(port, "DELETE", ME, token), 405, "METHOD_NOT_ALLOWED");
        assertThat(LocalHttp.post(port, "/api/v1/auth/nonce", "", token).statusCode()).isEqualTo(200);
        assertProblem(LocalHttp.post(port, "/api/v1/auth/google", "{}", token), 400, "INVALID_REQUEST");
        assertThat(LocalHttp.post(port, "/api/v1/auth/logout", "", token).statusCode()).isEqualTo(204);
    }

    /**
     * Checks that an acceptance stores the version and the time, and that the profile then shows it.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth5AnAcceptanceStoresTheVersionAndTheTime() throws Exception {
        UUID userId = testData.createUser();
        String token = bearer(userId);

        HttpResponse<String> response = accept(token, CURRENT);

        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(response.body()).isEmpty();
        assertThat(stored(userId))
                .containsEntry("notice_version", CURRENT)
                .containsEntry("notice_accepted_at", Timestamp.from(NOW));
        assertThat(read(LocalHttp.get(port, ME, token)).get("acceptedNoticeVersion").asInt()).isEqualTo(CURRENT);
    }

    /**
     * Checks that nothing is stored without a version and a true confirmation to be 18 or older.
     *
     * @param body what is sent, with {@code %1$d} for the current version and {@code %2$d} for the next
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"{\"version\":%1$d,\"adult\":false}", "{\"version\":%1$d}",
            "{\"version\":%1$d,\"adult\":null}", "{\"adult\":true}", "{\"version\":null,\"adult\":true}",
            "{\"version\":%2$d,\"adult\":false}", "{\"version\":%1$d,\"adult\":\"perhaps\"}", "{}", "not json", ""})
    void auth5WithoutTheConfirmationNothingIsAccepted(String body) throws Exception {
        UUID userId = testData.createUser();

        assertProblem(LocalHttp.post(port, ACCEPT, body.formatted(CURRENT, CURRENT + 1), bearer(userId)),
                400, "INVALID_REQUEST");

        assertThat(stored(userId)).containsEntry("notice_version", null).containsEntry("notice_accepted_at", null);
    }

    /**
     * Checks that only the current version can be accepted.
     *
     * @param version a version that is not the current one
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @MethodSource("otherVersions")
    void priv2AnotherVersionIsOutdated(int version) throws Exception {
        UUID userId = testData.createUser();

        assertProblem(accept(bearer(userId), version), 409, "NOTICE_OUTDATED");

        assertThat(stored(userId)).containsEntry("notice_version", null).containsEntry("notice_accepted_at", null);
    }

    /**
     * Gives versions that are not the current one: the one before, the one after and a negative one.
     *
     * @return the versions
     *
     * Throws no exceptions.
     */
    static IntStream otherVersions() {
        return IntStream.of(CURRENT - 1, CURRENT + 1, -1);
    }

    /**
     * Checks that a new version of the notice stops a user who accepted the one before, until the new
     * one is accepted.
     *
     * @throws Exception if a request fails
     */
    @Test
    void priv2RaisingTheVersionAsksAgain() throws Exception {
        String token = bearer(testData.createUser());
        accept(token, CURRENT);
        assertThat(LocalHttp.get(port, EXPENSES, token).statusCode()).isEqualTo(200);

        int raised = CURRENT + 1;
        doReturn(raised).when(privacyNotice).version();

        assertProblem(LocalHttp.get(port, EXPENSES, token), 403, "NOTICE_REQUIRED");
        JsonNode profile = read(LocalHttp.get(port, ME, token));
        assertThat(profile.get("noticeVersion").asInt()).isEqualTo(raised);
        assertThat(profile.get("acceptedNoticeVersion").asInt()).isEqualTo(CURRENT);
        assertThat(read(LocalHttp.get(port, NOTICE)).get("version").asInt()).isEqualTo(raised);
        assertProblem(accept(token, CURRENT), 409, "NOTICE_OUTDATED");

        assertThat(accept(token, raised).statusCode()).isEqualTo(204);

        assertThat(LocalHttp.get(port, EXPENSES, token).statusCode()).isEqualTo(200);
    }

    /**
     * Checks that an acceptance counts for the user of the session only, also when the request names
     * another one.
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1AUserAcceptsForNobodyElse() throws Exception {
        UUID first = testData.createUser();
        UUID second = testData.createUser();
        String secondToken = bearer(second);

        HttpResponse<String> response = LocalHttp.post(port, ACCEPT + "?userId=" + second,
                "{\"version\":" + CURRENT + ",\"adult\":true,\"userId\":\"" + second + "\"}", bearer(first));

        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(stored(first)).containsEntry("notice_version", CURRENT);
        assertThat(stored(second)).containsEntry("notice_version", null).containsEntry("notice_accepted_at", null);
        assertProblem(LocalHttp.get(port, EXPENSES, secondToken), 403, "NOTICE_REQUIRED");
    }

    /**
     * Checks that a blocked user is told that, and not to accept the notice.
     *
     * @throws Exception if a request fails
     */
    @Test
    void adm4TheBlockIsCheckedBeforeTheNotice() throws Exception {
        UUID userId = testData.createUser();
        String token = bearer(userId);
        jdbcTemplate.update("UPDATE app_user SET status = 'BLOCKED' WHERE id = ?", userId);

        assertProblem(LocalHttp.get(port, EXPENSES, token), 403, "BLOCKED");
        assertProblem(accept(token, CURRENT), 403, "BLOCKED");
    }

    /**
     * Checks that a failure while looking up the acceptance is a server error: it neither lets the
     * request through nor asks the user to accept again.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth5AFailureOfTheNoticeCheckIsAServerError() throws Exception {
        String token = bearer(testData.createUser());
        doThrow(new IllegalStateException("A failure that the test asked for"))
                .when(accountService).hasAcceptedNotice(any());

        assertProblem(LocalHttp.get(port, EXPENSES, token), 500, "INTERNAL_SERVER_ERROR");
    }

    /**
     * Starts a session of a user and writes it as the header that a request sends.
     *
     * @param userId the user
     * @return the value of the {@code Authorization} header
     * @throws org.springframework.dao.DataAccessException if the row cannot be added
     */
    private String bearer(UUID userId) {
        return "Bearer " + testData.createSession(userId);
    }

    /**
     * Accepts a version of the notice and confirms to be 18 or older.
     *
     * @param authorization the session
     * @param version       the version that is accepted
     * @return the answer
     * @throws IOException          if the request fails
     * @throws InterruptedException if the thread is interrupted
     */
    private HttpResponse<String> accept(String authorization, int version) throws IOException, InterruptedException {
        return LocalHttp.post(port, ACCEPT, "{\"version\":" + version + ",\"adult\":true}", authorization);
    }

    /**
     * Reads what is stored about a user's acceptance.
     *
     * @param userId the user
     * @return the columns {@code notice_version} and {@code notice_accepted_at}
     * @throws org.springframework.dao.DataAccessException if there is no such user
     */
    private Map<String, Object> stored(UUID userId) {
        return jdbcTemplate.queryForMap("SELECT notice_version, notice_accepted_at FROM app_user WHERE id = ?", userId);
    }

    /**
     * Reads the body of an answer.
     *
     * @param response the answer
     * @return the JSON
     * @throws tools.jackson.core.JacksonException if the body is not JSON
     */
    private JsonNode read(HttpResponse<String> response) {
        return objectMapper.readTree(response.body());
    }

    /**
     * Checks that an answer is a refusal in the API's error format.
     *
     * @param response the answer
     * @param status   the status it must have
     * @param code     the code it must have
     * @throws AssertionError if the answer is something else
     */
    private void assertProblem(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        assertThat(read(response).get("code").asString()).isEqualTo(code);
    }

    /** An endpoint as a later step adds one: nothing in it speaks of the notice. */
    @RestController
    static class StandInExpenses {

        /**
         * Answers any request to the stand-in address.
         *
         * @return a fixed text
         *
         * Throws no exceptions.
         */
        @RequestMapping(path = EXPENSES,
                method = {RequestMethod.GET, RequestMethod.POST, RequestMethod.DELETE})
        String use() {
            return "used";
        }
    }
}
