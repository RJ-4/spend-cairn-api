package io.github.rj_4.spendcairn.auth.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import io.github.rj_4.spendcairn.LocalHttp;
import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.auth.MovableClock;
import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.user.service.AccountService;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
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
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.web.filter.FormContentFilter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The checks on every request (design section 5.3), through the API of the running application, against
 * the real PostgreSQL. The application takes the time from a clock that the tests move. A request with
 * {@code X-Forwarded-For} stands for one that Caddy passed on.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RequestChecksTest {

    private static final MovableClock CLOCK = new MovableClock();
    private static final String NONCE = "/api/v1/auth/nonce";
    private static final String ME = "/api/v1/me";
    private static final String CURRENT = "0.1.0";

    private final ObjectMapper objectMapper = new ObjectMapper();

    @TestBean
    private Clock clock;

    @MockitoSpyBean
    private AccountService accountService;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    @Autowired
    private ApplicationContext applicationContext;

    private TestData testData;

    /**
     * Gives the application the clock of the tests, in place of its own.
     *
     * @return the clock
     *
     * Throws no exceptions.
     */
    static Clock clock() {
        return CLOCK;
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
     * Removes the users that a test created, with their sessions. The clock only moves forward, and
     * each test uses its own addresses and users, so that no count reaches another test.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    @AfterEach
    void cleanUp() {
        testData.deleteUsers();
    }

    /**
     * Checks that an app without a version, with one that cannot be read, or with an old one is told to
     * update, and which version it needs.
     *
     * @param version the header that is sent
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "latest", "1", "0.1", "0.1.0.1", "v0.1.0", "-debug", "0.0.9", "0.0.9-debug"})
    void app2AnOldOrUnreadableVersionIsToldToUpdate(String version) throws Exception {
        assertUpdateRequired(withVersion(NONCE, version));
    }

    /**
     * Checks that a request without the header is told to update, on every path under {@code /api}.
     *
     * @throws Exception if a request fails
     */
    @Test
    void app2ARequestWithoutAVersionIsToldToUpdate() throws Exception {
        for (String path : List.of(NONCE, "/api/v1/auth/google", ME, "/api/v1/nothing", "/api")) {
            assertUpdateRequired(LocalHttp.exchange(port, "POST", path, BodyPublishers.noBody()));
        }
    }

    /**
     * Checks that the minimum version and newer ones pass.
     *
     * @param version the header that is sent
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {CURRENT, "0.1.0-debug", "0.1.1", "0.2.0", "0.10.0", "1.0.0"})
    void app2TheMinimumAndNewerVersionsPass(String version) throws Exception {
        assertThat(withVersion(NONCE, version).statusCode()).isEqualTo(200);
    }

    /**
     * Checks that writing the address differently does not pass by the check: it is read as the
     * endpoint that it reaches.
     *
     * @throws Exception if a request fails
     */
    @Test
    void app2AnEncodedAddressIsChecked() throws Exception {
        assertUpdateRequired(LocalHttp.exchange(port, "POST", "/%61pi/v1/auth/nonce", BodyPublishers.noBody()));
        assertThat(LocalHttp.exchange(port, "POST", "/%61pi/v1/auth/nonce", BodyPublishers.noBody(),
                "X-App-Version", CURRENT).statusCode()).isEqualTo(200);
    }

    /**
     * Checks that the health check, which is not under {@code /api}, needs no version and has no limit.
     *
     * @throws Exception if a request fails
     */
    @Test
    void app2TheHealthCheckIsNotChecked() throws Exception {
        String address = LocalHttp.newAddress();
        for (int request = 0; request <= RateLimiter.LIMIT; request++) {
            assertThat(LocalHttp.exchange(port, "GET", "/actuator/health", BodyPublishers.noBody(),
                    "X-Forwarded-For", address).statusCode()).isEqualTo(200);
        }
    }

    /**
     * Checks that request 101 within a minute is refused with a clear message and the seconds to wait,
     * and that the caller gets in again when the minute is over.
     *
     * @throws Exception if a request fails
     */
    @Test
    void lim1RequestNumber101WithinAMinuteIsRefused() throws Exception {
        String address = LocalHttp.newAddress();
        send(RateLimiter.LIMIT, address, null);

        HttpResponse<String> refused = from(address);

        assertProblem(refused, 429, "RATE_LIMITED");
        assertThat(refused.headers().firstValue("Retry-After")).hasValue("60");
        assertThat(read(refused).get("detail").asString())
                .isEqualTo("Too many requests. Wait 60 seconds and try again.");

        CLOCK.move(Duration.ofMillis(59_500));
        assertThat(from(address).headers().firstValue("Retry-After")).hasValue("1");

        CLOCK.move(Duration.ofMillis(500));
        assertThat(from(address).statusCode()).isEqualTo(200);
    }

    /**
     * Checks that a caller cannot get a new count by writing an address into
     * {@code X-Forwarded-For}. Caddy puts the real address there; also if a faked one stayed in front
     * of it, only the last one, which Caddy wrote, counts.
     *
     * @throws Exception if a request fails
     */
    @Test
    void lim1AFakedAddressDoesNotAvoidTheLimit() throws Exception {
        String real = LocalHttp.newAddress();
        for (int request = 0; request < RateLimiter.LIMIT; request++) {
            assertThat(from(LocalHttp.newAddress() + ", " + real).statusCode()).isEqualTo(200);
        }

        assertProblem(from(LocalHttp.newAddress() + ", " + real), 429, "RATE_LIMITED");
        assertProblem(from("127.0.0.1, " + real), 429, "RATE_LIMITED");
        assertProblem(from(real), 429, "RATE_LIMITED");
    }

    /**
     * Checks that two phones behind the same proxy have limits of their own.
     *
     * @throws Exception if a request fails
     */
    @Test
    void lim1TwoAddressesBehindTheProxyHaveTheirOwnLimits() throws Exception {
        String first = LocalHttp.newAddress();
        send(RateLimiter.LIMIT, first, null);

        assertThat(from(LocalHttp.newAddress()).statusCode()).isEqualTo(200);
        assertProblem(from(first), 429, "RATE_LIMITED");
    }

    /**
     * Checks that requests with a good session count for the user, from whichever address they come,
     * and not for the address.
     *
     * @throws Exception if a request fails
     */
    @Test
    void lim1WithASessionTheLimitIsPerUser() throws Exception {
        String first = bearer(testData.createUser());
        String second = bearer(testData.createUser());
        String shared = LocalHttp.newAddress();
        send(50, shared, first);
        send(50, LocalHttp.newAddress(), first);

        assertProblem(me(LocalHttp.newAddress(), first), 429, "RATE_LIMITED");
        assertThat(me(shared, second).statusCode()).isEqualTo(200);
        assertThat(from(shared).statusCode()).isEqualTo(200);
    }

    /**
     * Checks that made-up tokens do not give a new count: they count for the address.
     *
     * @throws Exception if a request fails
     */
    @Test
    void lim1MadeUpTokensCountForTheAddress() throws Exception {
        String address = LocalHttp.newAddress();
        for (int request = 0; request < RateLimiter.LIMIT; request++) {
            assertProblem(me(address, "Bearer made-up-token-" + request), 401, "UNAUTHENTICATED");
        }

        assertProblem(me(address, "Bearer one-more-made-up-token"), 429, "RATE_LIMITED");
    }

    /**
     * Checks that the version is checked before everything else: an old app is told to update, also
     * when it is over the limit, has no session, sends too much or is blocked.
     *
     * @throws Exception if a request fails
     */
    @Test
    void app2TheVersionIsCheckedFirst() throws Exception {
        String address = LocalHttp.newAddress();
        send(RateLimiter.LIMIT, address, null);
        UUID blocked = testData.createUser();
        String token = bearer(blocked);
        block(blocked);

        assertUpdateRequired(LocalHttp.exchange(port, "POST", ME, body(BodyLimitFilter.MAX_BYTES + 1),
                "X-App-Version", "0.0.1", "X-Forwarded-For", address));
        assertUpdateRequired(LocalHttp.exchange(port, "GET", ME, BodyPublishers.noBody(),
                "X-App-Version", "0.0.1", "Authorization", token));
    }

    /**
     * Checks that requests of an old app are not counted.
     *
     * @throws Exception if a request fails
     */
    @Test
    void app2AnOldAppsRequestsDoNotCount() throws Exception {
        String address = LocalHttp.newAddress();
        for (int request = 0; request <= RateLimiter.LIMIT; request++) {
            assertUpdateRequired(LocalHttp.exchange(port, "POST", NONCE, BodyPublishers.noBody(),
                    "X-App-Version", "0.0.1", "X-Forwarded-For", address));
        }

        assertThat(from(address).statusCode()).isEqualTo(200);
    }

    /**
     * Checks that the limit comes before the session, the size of the body and the block.
     *
     * @throws Exception if a request fails
     */
    @Test
    void lim1TheLimitIsCheckedBeforeTheSessionTheSizeAndTheBlock() throws Exception {
        String address = LocalHttp.newAddress();
        send(RateLimiter.LIMIT, address, null);
        UUID blocked = testData.createUser();
        String token = bearer(blocked);
        send(RateLimiter.LIMIT, address, token);
        block(blocked);

        assertProblem(me(address, null), 429, "RATE_LIMITED");
        assertProblem(post(NONCE, body(BodyLimitFilter.MAX_BYTES + 1), address), 429, "RATE_LIMITED");
        assertProblem(me(address, token), 429, "RATE_LIMITED");
    }

    /**
     * Checks that a body of 64 KB passes and a larger one is refused, also without a session.
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec2ABodyOverTheLimitIsRefused() throws Exception {
        assertThat(post(NONCE, body(BodyLimitFilter.MAX_BYTES), LocalHttp.newAddress()).statusCode()).isEqualTo(200);

        for (String path : List.of(NONCE, "/api/v1/auth/google", ME)) {
            assertProblem(post(path, body(BodyLimitFilter.MAX_BYTES + 1), LocalHttp.newAddress()),
                    413, "REQUEST_TOO_LARGE");
        }
    }

    /**
     * Checks that a body sent without its length is refused, whatever its size.
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec2ABodyWithoutItsLengthIsRefused() throws Exception {
        BodyPublisher pieces = BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(new byte[10]));

        assertProblem(post(NONCE, pieces, LocalHttp.newAddress()), 411, "LENGTH_REQUIRED");
    }

    /**
     * Checks that Spring does not read forms before the checks, which it would do at any size.
     *
     * @throws AssertionError if its filter for forms exists
     */
    @Test
    void sec2NoFormIsReadBeforeTheChecks() {
        assertThat(applicationContext.getBeansOfType(FormContentFilter.class)).isEmpty();
    }

    /**
     * Checks that a blocked user is refused on every endpoint, also with the login ones, and that others
     * are not.
     *
     * @throws Exception if a request fails
     */
    @Test
    void adm4ABlockedUserIsRefused() throws Exception {
        UUID blocked = testData.createUser();
        String token = bearer(blocked);
        String other = bearer(testData.createUser());
        assertThat(me(LocalHttp.newAddress(), token).statusCode()).isEqualTo(200);

        block(blocked);

        assertProblem(me(LocalHttp.newAddress(), token), 403, "BLOCKED");
        assertProblem(LocalHttp.post(port, "/api/v1/auth/logout", "", token), 403, "BLOCKED");
        assertProblem(LocalHttp.post(port, NONCE, "", token), 403, "BLOCKED");
        assertThat(me(LocalHttp.newAddress(), other).statusCode()).isEqualTo(200);
    }

    /**
     * Checks that a failure while looking up the block is a server error. A 401 would make the app
     * forget its token, and letting the request through could let a blocked user in.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth6AFailureOfTheBlockCheckIsAServerError() throws Exception {
        String token = bearer(testData.createUser());
        doThrow(new IllegalStateException("A failure that the test asked for")).when(accountService).isBlocked(any());

        assertProblem(me(LocalHttp.newAddress(), token), 500, "INTERNAL_SERVER_ERROR");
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
     * Blocks a user.
     *
     * @param userId the user
     * @throws org.springframework.dao.DataAccessException if the row cannot be changed
     */
    private void block(UUID userId) {
        jdbcTemplate.update("UPDATE app_user SET status = 'BLOCKED' WHERE id = ?", userId);
    }

    /**
     * Makes requests that must all be counted and not refused by the limit.
     *
     * @param times         how many
     * @param address       the address they come from
     * @param authorization the session, or null for none
     * @throws IOException          if a request fails
     * @throws InterruptedException if the thread is interrupted
     */
    private void send(int times, String address, String authorization) throws IOException, InterruptedException {
        for (int request = 0; request < times; request++) {
            HttpResponse<String> response = authorization == null ? from(address) : me(address, authorization);
            assertThat(response.statusCode()).isEqualTo(200);
        }
    }

    /**
     * Asks for a one-time value without a session, from an address.
     *
     * @param address what Caddy would write into {@code X-Forwarded-For}
     * @return the answer
     * @throws IOException          if the request fails
     * @throws InterruptedException if the thread is interrupted
     */
    private HttpResponse<String> from(String address) throws IOException, InterruptedException {
        return post(NONCE, BodyPublishers.noBody(), address);
    }

    /**
     * Sends a POST request of the current app from an address.
     *
     * @param path    the path
     * @param body    what to send
     * @param address the address
     * @return the answer
     * @throws IOException          if the request fails
     * @throws InterruptedException if the thread is interrupted
     */
    private HttpResponse<String> post(String path, BodyPublisher body, String address)
            throws IOException, InterruptedException {
        return LocalHttp.exchange(port, "POST", path, body, "X-App-Version", CURRENT, "X-Forwarded-For", address);
    }

    /**
     * Asks for the profile from an address.
     *
     * @param address       the address
     * @param authorization the session, or null for none
     * @return the answer
     * @throws IOException          if the request fails
     * @throws InterruptedException if the thread is interrupted
     */
    private HttpResponse<String> me(String address, String authorization) throws IOException, InterruptedException {
        List<String> headers = new ArrayList<>(List.of("X-App-Version", CURRENT, "X-Forwarded-For", address));
        if (authorization != null) {
            headers.addAll(List.of("Authorization", authorization));
        }
        return LocalHttp.exchange(port, "GET", ME, BodyPublishers.noBody(), headers.toArray(String[]::new));
    }

    /**
     * Sends a POST request without a session with a version of the app.
     *
     * @param path    the path
     * @param version the header {@code X-App-Version}
     * @return the answer
     * @throws IOException          if the request fails
     * @throws InterruptedException if the thread is interrupted
     */
    private HttpResponse<String> withVersion(String path, String version) throws IOException, InterruptedException {
        return LocalHttp.exchange(port, "POST", path, BodyPublishers.noBody(),
                "X-App-Version", version, "X-Forwarded-For", LocalHttp.newAddress());
    }

    /**
     * Gives a body of a size.
     *
     * @param bytes the number of bytes
     * @return the body, which states its length
     *
     * Throws no exceptions.
     */
    private static BodyPublisher body(int bytes) {
        return BodyPublishers.ofByteArray(new byte[bytes]);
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
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        assertThat(read(response).get("code").asString()).isEqualTo(code);
        assertThat(read(response).get("status").asInt()).isEqualTo(status);
        assertThat(read(response).has("title")).isTrue();
        assertThat(read(response).has("detail")).isTrue();
    }

    /**
     * Checks that an answer tells the app to update, and to which version.
     *
     * @param response the answer
     * @throws AssertionError if the answer is something else
     */
    private void assertUpdateRequired(HttpResponse<String> response) {
        assertProblem(response, 426, "UPDATE_REQUIRED");
        assertThat(read(response).get("minimumVersion").asString()).isEqualTo(CURRENT);
    }
}
