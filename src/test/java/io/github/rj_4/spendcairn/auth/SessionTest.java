package io.github.rj_4.spendcairn.auth;

import static io.github.rj_4.spendcairn.auth.FakeGoogle.claims;
import static io.github.rj_4.spendcairn.auth.FakeGoogle.newSubject;
import static io.github.rj_4.spendcairn.auth.FakeGoogle.sign;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.LocalHttp;
import jakarta.servlet.Filter;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import tools.jackson.databind.ObjectMapper;

/**
 * Sessions and logout, through the API of the running application, against the real PostgreSQL. The
 * application takes the time from a clock that each test moves.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SessionTest {

    private static final MovableClock CLOCK = new MovableClock();
    private static final String ALLOWED = "allowed.one@example.com";
    private static final Duration SECOND = Duration.ofSeconds(1);
    private static final Duration THIRTY_DAYS = Duration.ofDays(30);

    private final ObjectMapper objectMapper = new ObjectMapper();

    @TestBean
    private Clock clock;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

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
     * Makes the application take Google's keys from this PC.
     *
     * @param registry the settings of the test
     *
     * Throws no exceptions.
     */
    @DynamicPropertySource
    static void useFakeGoogle(DynamicPropertyRegistry registry) {
        registry.add("spendcairn.auth.google-keys-url", FakeGoogle::keysUrl);
    }

    /**
     * Removes the accounts that a test created, with their sessions, and puts the clock back.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("DELETE FROM app_user WHERE id IN (SELECT user_id FROM user_identity WHERE subject LIKE ?)",
                FakeGoogle.SUBJECT_PREFIX + "%");
        CLOCK.reset();
    }

    /**
     * Checks that a login gives a token of 256 bits that opens the user's own profile.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth6ALoginGivesATokenThatWorks() throws Exception {
        String token = logIn(newSubject(), "First Person");

        assertThat(Base64.getUrlDecoder().decode(token)).hasSize(32);
        HttpResponse<String> response = me(token);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(
                "{\"displayName\":\"First Person\",\"email\":\"al***@example.com\",\"expenseCount\":0,"
                        + "\"noticeVersion\":" + LocalHttp.noticeVersion(port)
                        + ",\"acceptedNoticeVersion\":null}");
    }

    /**
     * Checks that the database holds the SHA-256 of a token and nothing from which the token could be
     * read: not the text, not its bytes.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth6TheDatabaseHoldsOnlyTheHashOfTheToken() throws Exception {
        String subject = newSubject();
        String token = logIn(subject, "Test Person");
        UUID userId = accountOf(subject);

        assertThat(jdbcTemplate.queryForList("SELECT token_hash FROM login_session WHERE user_id = ?", byte[].class,
                userId))
                .containsExactly(sha256(token));
        List<String> rows = jdbcTemplate.queryForList("""
                SELECT row_to_json(u)::text FROM app_user u WHERE id = ?
                UNION ALL SELECT row_to_json(i)::text FROM user_identity i WHERE user_id = ?
                UNION ALL SELECT row_to_json(s)::text FROM login_session s WHERE user_id = ?""",
                String.class, userId, userId, userId);
        assertThat(rows).hasSize(3).allSatisfy(row -> assertThat(row).doesNotContain(
                token,
                HexFormat.of().formatHex(token.getBytes(StandardCharsets.UTF_8)),
                HexFormat.of().formatHex(Base64.getUrlDecoder().decode(token))));
    }

    /**
     * Checks that what the database holds cannot be used as a token.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth6TheStoredHashIsNotAToken() throws Exception {
        byte[] stored = sha256(logIn(newSubject(), "Test Person"));

        assertUnauthenticated(me(HexFormat.of().formatHex(stored)));
        assertUnauthenticated(me(Base64.getUrlEncoder().withoutPadding().encodeToString(stored)));
    }

    /**
     * Checks the idle limit from both sides: a session not used for a second less than 30 days works,
     * and one not used for a second more does not.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth6ASessionWorksJustBeforeTheIdleLimitAndFailsJustAfterIt() throws Exception {
        String subject = newSubject();
        String early = logIn(subject, "Test Person");
        String late = logIn(subject, "Test Person");

        CLOCK.move(THIRTY_DAYS.minus(SECOND));
        assertThat(me(early).statusCode()).isEqualTo(200);

        CLOCK.move(SECOND.multipliedBy(2));
        assertUnauthenticated(me(late));
    }

    /**
     * Checks that the 30 days count from the last use, not from the login.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth6EachUseStartsThe30DaysAgain() throws Exception {
        String token = logIn(newSubject(), "Test Person");

        for (int use = 0; use < 3; use++) {
            CLOCK.move(Duration.ofDays(29));
            assertThat(me(token).statusCode()).isEqualTo(200);
        }
        CLOCK.move(THIRTY_DAYS.plus(SECOND));
        assertUnauthenticated(me(token));
    }

    /**
     * Checks that the last use is written only when the stored one is 5 minutes old.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth6TheLastUseIsWrittenAtMostEveryFiveMinutes() throws Exception {
        String token = logIn(newSubject(), "Test Person");
        assertThat(lastUsed(token)).isEqualTo(MovableClock.START);

        CLOCK.move(Duration.ofMinutes(5).minus(SECOND));
        me(token);
        assertThat(lastUsed(token)).isEqualTo(MovableClock.START);

        CLOCK.move(SECOND);
        me(token);
        assertThat(lastUsed(token)).isEqualTo(MovableClock.START.plus(Duration.ofMinutes(5)));
    }

    /**
     * Checks that a login removes the sessions that have ended, and no other.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth6EndedSessionsAreRemovedAtTheNextLogin() throws Exception {
        String ended = logIn(newSubject(), "Test Person");
        CLOCK.move(SECOND.multipliedBy(2));
        String stillGood = logIn(newSubject(), "Test Person");
        CLOCK.move(THIRTY_DAYS.minus(SECOND));

        String fresh = logIn(newSubject(), "Test Person");

        assertThat(isStored(ended)).isFalse();
        assertThat(isStored(stillGood)).isTrue();
        assertThat(isStored(fresh)).isTrue();
    }

    /**
     * Checks that a logout ends the session at once, without the clock moving.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth6ALoggedOutTokenFailsAtOnce() throws Exception {
        String token = logIn(newSubject(), "Test Person");

        HttpResponse<String> response = logOut(token);

        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(response.body()).isEmpty();
        assertThat(isStored(token)).isFalse();
        assertUnauthenticated(me(token));
        assertUnauthenticated(logOut(token));
    }

    /**
     * Checks that a logout on one phone leaves the same user's other session.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth6ALogoutEndsOnlyItsOwnSession() throws Exception {
        String subject = newSubject();
        String onePhone = logIn(subject, "Test Person");
        String otherPhone = logIn(subject, "Test Person");

        logOut(onePhone);

        assertUnauthenticated(me(onePhone));
        assertThat(me(otherPhone).statusCode()).isEqualTo(200);
    }

    /**
     * Checks that a token acts only for its own user: it reads that user's profile, also when the
     * request names another, and its logout leaves the other's session.
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1OneUsersTokenCannotActForAnother() throws Exception {
        String firstSubject = newSubject();
        String secondSubject = newSubject();
        String first = logIn(firstSubject, "First Person");
        String second = logIn(secondSubject, "Second Person");
        UUID secondUser = accountOf(secondSubject);

        assertThat(me(first).body()).contains("First Person");
        assertThat(LocalHttp.get(port, "/api/v1/me?userId=" + secondUser, "Bearer " + first).body())
                .contains("First Person");
        assertThat(me(second).body()).contains("Second Person");

        logOut(first);

        assertThat(me(second).statusCode()).isEqualTo(200);
    }

    /**
     * Checks that every path but the open ones needs a good token, also one that does not exist, so
     * that a new endpoint is protected from the start.
     *
     * @param authorization the header that is sent, or null for none
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @MethodSource("noGoodToken")
    void auth6WithoutAGoodTokenEveryOtherPathIsUnauthenticated(String authorization) throws Exception {
        assertUnauthenticated(LocalHttp.get(port, "/api/v1/me", authorization));
        assertUnauthenticated(LocalHttp.post(port, "/api/v1/auth/logout", "", authorization));
        assertUnauthenticated(LocalHttp.get(port, "/api/v1/nothing", authorization));
        assertUnauthenticated(LocalHttp.get(port, "/api/v1/auth/nothing", authorization));
        assertUnauthenticated(LocalHttp.get(port, "/actuator", authorization));
        assertUnauthenticated(LocalHttp.get(port, "/error", authorization));
    }

    /**
     * Gives headers that hold no session: none, other kinds of login, and tokens that are not stored.
     *
     * @return the headers
     *
     * Throws no exceptions.
     */
    static Stream<String> noGoodToken() {
        return Stream.of(null, "", "Bearer", "Bearer ", "Bearer made-up-token", "Bearer two words",
                "Basic dXNlcjpwYXNzd29yZA==", "made-up-token");
    }

    /**
     * Checks that a token that is changed, or sent without {@code Bearer}, does not work.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth6AChangedTokenDoesNotWork() throws Exception {
        String token = logIn(newSubject(), "Test Person");
        String changed = (token.startsWith("A") ? "B" : "A") + token.substring(1);

        assertUnauthenticated(me(changed));
        assertUnauthenticated(me(token + "A"));
        assertUnauthenticated(LocalHttp.get(port, "/api/v1/me", token));
    }

    /**
     * Checks that the login endpoints work for a phone that still sends an ended token.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth6TheLoginIgnoresAnEndedToken() throws Exception {
        assertThat(LocalHttp.post(port, "/api/v1/auth/nonce", "", "Bearer made-up-token").statusCode())
                .isEqualTo(200);
    }

    /**
     * Checks that a request that Spring Security refuses as malformed is a bad request in the API's
     * error format, also with a good token. A 401 would make the app forget its token.
     *
     * @param method the HTTP method of the request
     * @param path   an address, or a good one for a method that is not known
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource({"GET, /api/v1/me;x=1", "GET, /api/v1//me", "MADEUP, /api/v1/me"})
    void auth6ARefusedRequestIsNotAnEndedSession(String method, String path) throws Exception {
        String token = logIn(newSubject(), "Test Person");

        HttpResponse<String> response = LocalHttp.send(port, method, path, "Bearer " + token);

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        assertThat(objectMapper.readTree(response.body()).get("code").asString()).isEqualTo("INVALID_REQUEST");
    }

    /**
     * Checks that a request with a good token that fails outside the endpoints is a server error. It
     * must not be a 401, which would make the app forget its token.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth6AFailureAfterTheSessionCheckDoesNotEndTheSession() throws Exception {
        String token = logIn(newSubject(), "Test Person");

        HttpResponse<String> response = LocalHttp.get(port, "/api/v1/me?failAfterTheCheck", "Bearer " + token);

        assertThat(response.statusCode()).isEqualTo(500);
        assertThat(me(token).statusCode()).isEqualTo(200);
    }

    /**
     * Checks that no token reaches the log, through a login, a use, a logout and a use after it.
     *
     * @param output everything the application printed during the test
     * @throws Exception if a request fails
     */
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void sec6TokensAreNotLogged(CapturedOutput output) throws Exception {
        String token = logIn(newSubject(), "Test Person");
        me(token);
        logOut(token);
        me(token);
        me("planted-made-up-token");

        assertThat(output.getAll()).doesNotContain(token, "planted-made-up-token");
    }

    /**
     * Logs in as a Google user, through the API.
     *
     * @param subject Google's ID of the user
     * @param name    the name at Google
     * @return the token of the new session
     * @throws IOException          if a request fails
     * @throws InterruptedException if the thread is interrupted
     */
    private String logIn(String subject, String name) throws IOException, InterruptedException {
        String nonce = objectMapper.readTree(LocalHttp.post(port, "/api/v1/auth/nonce", "").body())
                .get("nonce").asString();
        String idToken = sign(claims(subject, ALLOWED, nonce).claim("name", name));
        HttpResponse<String> response = LocalHttp.post(port, "/api/v1/auth/google",
                objectMapper.writeValueAsString(Map.of("idToken", idToken)));
        assertThat(response.statusCode()).isEqualTo(200);
        return objectMapper.readTree(response.body()).get("token").asString();
    }

    /**
     * Asks for the profile with a token.
     *
     * @param token the token
     * @return the answer
     * @throws IOException          if the request fails
     * @throws InterruptedException if the thread is interrupted
     */
    private HttpResponse<String> me(String token) throws IOException, InterruptedException {
        return LocalHttp.get(port, "/api/v1/me", "Bearer " + token);
    }

    /**
     * Logs out with a token.
     *
     * @param token the token
     * @return the answer
     * @throws IOException          if the request fails
     * @throws InterruptedException if the thread is interrupted
     */
    private HttpResponse<String> logOut(String token) throws IOException, InterruptedException {
        return LocalHttp.post(port, "/api/v1/auth/logout", "", "Bearer " + token);
    }

    /**
     * Checks that an answer says that the request has no session, in the API's error format.
     *
     * @param response the answer
     * @throws AssertionError if the answer is something else
     */
    private void assertUnauthenticated(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        assertThat(objectMapper.readTree(response.body()).get("code").asString()).isEqualTo("UNAUTHENTICATED");
        assertThat(objectMapper.readTree(response.body()).get("status").asInt()).isEqualTo(401);
        assertThat(objectMapper.readTree(response.body()).has("title")).isTrue();
        assertThat(objectMapper.readTree(response.body()).has("detail")).isTrue();
    }

    /**
     * Tells whether the session of a token is in the database.
     *
     * @param token the token
     * @return true if it is
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    private boolean isStored(String token) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM login_session WHERE token_hash = ?", Integer.class,
                (Object) sha256(token)) == 1;
    }

    /**
     * Reads when a session was last noted as used.
     *
     * @param token the token of the session
     * @return the stored time
     * @throws org.springframework.dao.DataAccessException if there is no such session
     */
    private Instant lastUsed(String token) {
        return jdbcTemplate.queryForObject("SELECT last_used_at FROM login_session WHERE token_hash = ?",
                Timestamp.class,
                (Object) sha256(token)).toInstant();
    }

    /**
     * Gives the account of a Google user.
     *
     * @param subject Google's ID of the user
     * @return the ID of the account
     * @throws org.springframework.dao.DataAccessException if there is none
     */
    private UUID accountOf(String subject) {
        return jdbcTemplate.queryForObject("SELECT user_id FROM user_identity WHERE subject = ?", UUID.class, subject);
    }

    /**
     * Hashes a token as the server must store it.
     *
     * @param token the token
     * @return the SHA-256 of its text
     * @throws IllegalStateException if Java has no SHA-256
     */
    private static byte[] sha256(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Adds a filter after the session check that fails when a test asks for it. */
    @TestConfiguration
    static class FailureAfterTheSessionCheck {

        /**
         * Gives a filter that fails a request with the parameter {@code failAfterTheCheck}. Spring
         * Boot runs a filter bean after Spring Security.
         *
         * @return the filter
         *
         * Throws no exceptions.
         */
        @Bean
        Filter failOnRequest() {
            return (request, response, chain) -> {
                if (request.getParameter("failAfterTheCheck") != null) {
                    throw new IllegalStateException("A failure that the test asked for");
                }
                chain.doFilter(request, response);
            };
        }
    }
}
