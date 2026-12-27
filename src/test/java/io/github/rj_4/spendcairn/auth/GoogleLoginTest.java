package io.github.rj_4.spendcairn.auth;

import static io.github.rj_4.spendcairn.auth.FakeGoogle.claims;
import static io.github.rj_4.spendcairn.auth.FakeGoogle.newSubject;
import static io.github.rj_4.spendcairn.auth.FakeGoogle.sign;
import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import io.github.rj_4.spendcairn.LocalHttp;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.ObjectMapper;

/**
 * Logging in with Google, through the API of the running application, against the real PostgreSQL.
 * {@link FakeGoogle} signs the ID tokens. The allowed addresses are those of the test settings.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GoogleLoginTest {

    private static final String ALLOWED = "allowed.one@example.com";
    private static final String LOGIN = "/api/v1/auth/google";

    private final ObjectMapper objectMapper = new ObjectMapper();

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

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
     * Removes the accounts that the tests of this class created.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    @AfterEach
    void deleteAccounts() {
        jdbcTemplate.update("DELETE FROM app_user WHERE id IN (SELECT user_id FROM user_identity WHERE subject LIKE ?)",
                FakeGoogle.SUBJECT_PREFIX + "%");
    }

    /**
     * Checks that a good token of an allowed address creates an account with its login.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth1AGoodTokenLogsInAndCreatesTheAccount() throws Exception {
        String subject = newSubject();

        HttpResponse<String> response = logIn(sign(claims(subject, ALLOWED, newNonce())));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(response.body()).get("token").asString()).hasSize(43);
        assertThat(jdbcTemplate.queryForMap("""
                SELECT u.display_name, u.status, i.provider, i.email FROM app_user u
                JOIN user_identity i ON i.user_id = u.id WHERE i.subject = ?""", subject))
                .containsEntry("display_name", "Test Person")
                .containsEntry("status", "ACTIVE")
                .containsEntry("provider", "GOOGLE")
                .containsEntry("email", ALLOWED);
    }

    /**
     * Checks that Google's issuer is accepted without {@code https://} too.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth1TheShortFormOfTheIssuerIsAccepted() throws Exception {
        String token = sign(claims(newSubject(), ALLOWED, newNonce()).issuer("accounts.google.com"));

        assertThat(logIn(token).statusCode()).isEqualTo(200);
    }

    /**
     * Checks that a changed email address finds the same account: the stored address changes and the
     * display name does not.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth2AChangedEmailFindsTheSameAccountAndIsStored() throws Exception {
        String subject = newSubject();
        logIn(sign(claims(subject, ALLOWED, newNonce())));
        UUID account = accountOf(subject);

        HttpResponse<String> response = logIn(sign(
                claims(subject, "changed.address@example.com", newNonce()).claim("name", "Another Name")));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(accountOf(subject)).isEqualTo(account);
        assertThat(jdbcTemplate.queryForObject("SELECT email FROM user_identity WHERE subject = ?", String.class,
                subject))
                .isEqualTo("changed.address@example.com");
        assertThat(jdbcTemplate.queryForObject("SELECT display_name FROM app_user WHERE id = ?", String.class, account))
                .isEqualTo("Test Person");
    }

    /**
     * Checks that an account is never found by the email address: another Google user with the same
     * address gets another account.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth2TheSameEmailOfAnotherGoogleUserIsAnotherAccount() throws Exception {
        String first = newSubject();
        String second = newSubject();

        logIn(sign(claims(first, ALLOWED, newNonce())));
        logIn(sign(claims(second, ALLOWED, newNonce())));

        assertThat(accountOf(second)).isNotEqualTo(accountOf(first));
    }

    /**
     * Checks that first logins of one person at the same moment all succeed and create one account,
     * without a second one left behind.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth2FirstLoginsAtTheSameMomentCreateOneAccount() throws Exception {
        int together = 8;
        String subject = newSubject();
        String name = "Together " + UUID.randomUUID().toString().substring(0, 8);
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < together; i++) {
            tokens.add(sign(claims(subject, ALLOWED, newNonce()).claim("name", name)));
        }

        CyclicBarrier startBarrier = new CyclicBarrier(together);
        try (ExecutorService executorService = Executors.newFixedThreadPool(together)) {
            List<Future<Integer>> statuses = tokens.stream()
                    .map(token -> executorService.submit(() -> {
                        startBarrier.await();
                        return logIn(token).statusCode();
                    }))
                    .toList();
            for (Future<Integer> status : statuses) {
                assertThat(status.get()).isEqualTo(200);
            }
        }

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM app_user WHERE display_name = ?", Integer.class,
                name))
                .isEqualTo(1);
    }

    /**
     * Checks that the display name of a new account is 1 to 50 characters, whatever Google sends.
     *
     * @param googleName the name in the token
     * @param expected   the display name of the account
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @MethodSource("names")
    void auth2TheDisplayNameStartsAsTheGoogleNameWithin50Characters(String googleName, String expected)
            throws Exception {
        String subject = newSubject();

        assertThat(logIn(sign(claims(subject, ALLOWED, newNonce()).claim("name", googleName))).statusCode())
                .isEqualTo(200);

        assertThat(jdbcTemplate.queryForObject("SELECT display_name FROM app_user WHERE id = ?", String.class,
                accountOf(subject))).isEqualTo(expected);
    }

    /**
     * Gives names at Google with the display name each must become.
     *
     * @return pairs of the two
     *
     * Throws no exceptions.
     */
    static Stream<Arguments> names() {
        // An emoji is one character for the database but two in Java.
        String emoji = "\uD83D\uDE00";
        return Stream.of(
                Arguments.of("  Padded Name  ", "Padded Name"),
                Arguments.of("a".repeat(60), "a".repeat(50)),
                Arguments.of("a".repeat(49) + emoji + "b", "a".repeat(49) + emoji),
                Arguments.of("   ", "User"),
                Arguments.of(null, "User"));
    }

    /**
     * Checks that only listed addresses get in, and that nobody else gets an account.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth3AnEmailThatIsNotOnTheListIsNotOpen() throws Exception {
        String subject = newSubject();

        HttpResponse<String> response = logIn(sign(claims(subject, "stranger@example.com", newNonce())));

        assertProblem(response, 403, "NOT_OPEN");
        assertThat(accounts(subject)).isZero();
    }

    /**
     * Checks that the list is compared without regard to case, in both directions.
     *
     * @param email an address that the list has in another case
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"ALLOWED.ONE@EXAMPLE.COM", "allowed.two@example.com"})
    void auth3TheListIgnoresCase(String email) throws Exception {
        assertThat(logIn(sign(claims(newSubject(), email, newNonce()))).statusCode()).isEqualTo(200);
    }

    /**
     * Checks that every token that is not a good one is refused with the same answer and creates no
     * account. Each token carries a fresh, unused one-time value unless the value itself is the
     * fault, so that only the fault named can be the reason.
     *
     * @param fault makes the bad token from the subject and the one-time value
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @MethodSource("badTokens")
    void auth1ABadTokenIsRefused(Function<Login, String> fault) throws Exception {
        Login login = new Login(newSubject(), newNonce());

        HttpResponse<String> response = logIn(fault.apply(login));

        assertProblem(response, 401, "LOGIN_FAILED");
        assertThat(accounts(login.subject())).isZero();
    }

    /**
     * The subject and one-time value that a bad token is made with.
     *
     * @param subject Google's ID of the user
     * @param nonce   a value that the application is waiting for
     */
    record Login(String subject, String nonce) {

        /**
         * Starts the claims of a good token for this login.
         *
         * @return the claims
         *
         * Throws no exceptions.
         */
        JWTClaimsSet.Builder good() {
            return claims(subject, ALLOWED, nonce);
        }
    }

    /**
     * Gives one bad token of each kind.
     *
     * @return functions that make them
     *
     * Throws no exceptions.
     */
    static Stream<Named<Function<Login, String>>> badTokens() {
        Instant now = Instant.now();
        return Stream.of(
                bad("forged: signed with another key under Google's key name",
                        login -> sign(login.good(), FakeGoogle.newKey("test-key"), JWSAlgorithm.RS256)),
                bad("forged: signed with a key that is not published",
                        login -> sign(login.good(), FakeGoogle.newKey("other-key"), JWSAlgorithm.RS256)),
                bad("forged: content changed after signing", GoogleLoginTest::altered),
                bad("forged: not signed", login -> new PlainJWT(login.good().build()).serialize()),
                bad("forged: signed with the public key as a shared secret", GoogleLoginTest::signedWithPublicKey),
                bad("algorithm other than RS256",
                        login -> sign(login.good(), FakeGoogle.KEY, JWSAlgorithm.RS384)),
                // Issued before it ended, as a real token is, or the token is refused for that instead.
                bad("expired", login -> sign(login.good()
                        .issueTime(Date.from(now.minusSeconds(3720)))
                        .expirationTime(Date.from(now.minusSeconds(120))))),
                bad("without an expiry", login -> sign(login.good().expirationTime(null))),
                bad("not valid yet", login -> sign(login.good().notBeforeTime(Date.from(now.plusSeconds(600))))),
                bad("made for another app", login -> sign(login.good().audience("other-app.apps.example.com"))),
                bad("made for our app and another",
                        login -> sign(login.good().audience(List.of(FakeGoogle.CLIENT_ID, "other-app")))),
                bad("without an audience", login -> sign(login.good().audience((String) null))),
                bad("from another issuer", login -> sign(login.good().issuer("https://accounts.example.com"))),
                bad("without an issuer", login -> sign(login.good().issuer(null))),
                bad("email not verified", login -> sign(login.good().claim("email_verified", false))),
                bad("without email_verified", login -> sign(login.good().claim("email_verified", null))),
                bad("without an email", login -> sign(login.good().claim("email", null))),
                bad("without a subject", login -> sign(login.good().subject(null))),
                bad("a one-time value that we did not make",
                        login -> sign(login.good().claim("nonce", "made-up-nonce"))),
                bad("without a one-time value", login -> sign(login.good().claim("nonce", null))),
                bad("not a token", login -> "not-a-token"));
    }

    /**
     * Checks that a token works once: sent again, it is refused.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth1AReusedTokenIsRefused() throws Exception {
        String token = sign(claims(newSubject(), ALLOWED, newNonce()));

        assertThat(logIn(token).statusCode()).isEqualTo(200);
        assertProblem(logIn(token), 401, "LOGIN_FAILED");
    }

    /**
     * Checks that a request without a readable token is a bad request, not a failed login.
     *
     * @param body what is sent
     * @throws Exception if the request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"idToken\":null}", "{\"idToken\":\"  \"}", "not json", ""})
    void auth1ARequestWithoutATokenIsInvalid(String body) throws Exception {
        assertProblem(LocalHttp.post(port, LOGIN, body), 400, "INVALID_REQUEST");
    }

    /**
     * Checks that each call gives another value.
     *
     * @throws Exception if a request fails
     */
    @Test
    void auth1EveryNonceIsNew() throws Exception {
        assertThat(newNonce()).hasSize(43).isNotEqualTo(newNonce());
    }

    /**
     * Checks that the errors Spring MVC makes itself also carry a code. An unknown path is found to be
     * unknown only with a session whose user has accepted the privacy notice.
     *
     * @throws Exception if a request fails
     */
    @Test
    void errorsOfSpringCarryACodeToo() throws Exception {
        String token = objectMapper.readTree(logIn(sign(claims(newSubject(), ALLOWED, newNonce()))).body())
                .get("token").asString();
        assertThat(LocalHttp.post(port, "/api/v1/me/notice-acceptance",
                "{\"version\":" + LocalHttp.noticeVersion(port) + ",\"adult\":true}",
                "Bearer " + token).statusCode()).isEqualTo(204);

        assertProblem(LocalHttp.get(port, "/api/v1/nothing", "Bearer " + token), 404, "NOT_FOUND");
        assertProblem(LocalHttp.get(port, "/api/v1/auth/nonce"), 405, "METHOD_NOT_ALLOWED");
    }

    /**
     * Checks that neither a token nor an address or a name reaches the log, for logins that succeed
     * and for each kind that fails.
     *
     * @param output everything the application printed during the test
     * @throws Exception if a request fails
     */
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void sec6LoginsLeaveNoTokenEmailOrNameInTheLog(CapturedOutput output) throws Exception {
        String name = "Planted Name";
        String stranger = "planted.stranger@example.com";
        List<String> tokens = List.of(
                sign(claims(newSubject(), ALLOWED, newNonce()).claim("name", name)),
                sign(claims(newSubject(), stranger, newNonce()).claim("name", name)),
                sign(claims(newSubject(), stranger, newNonce()).audience("other-app")),
                sign(claims(newSubject(), stranger, newNonce()), FakeGoogle.newKey("other-key"), JWSAlgorithm.RS256));
        for (String token : tokens) {
            logIn(token);
        }
        LocalHttp.post(port, LOGIN, "{\"idToken\": planted-unquoted-token}");
        LocalHttp.post(port, LOGIN, "{\"idToken\": {\"planted-object-token\": 1}}");

        assertThat(output.getAll())
                .doesNotContain(ALLOWED, stranger, name, "planted-unquoted-token", "planted-object-token")
                .doesNotContain(tokens.stream().map(token -> token.substring(token.lastIndexOf('.') + 1)).toList())
                .doesNotContain(tokens.stream().map(token -> token.split("\\.")[1]).toList());
    }

    /**
     * Asks the application for a one-time value.
     *
     * @return the value
     * @throws IOException          if the request fails
     * @throws InterruptedException if the thread is interrupted
     */
    private String newNonce() throws IOException, InterruptedException {
        HttpResponse<String> response = LocalHttp.post(port, "/api/v1/auth/nonce", "");
        assertThat(response.statusCode()).isEqualTo(200);
        return objectMapper.readTree(response.body()).get("nonce").asString();
    }

    /**
     * Logs in with a token.
     *
     * @param idToken the token
     * @return the answer
     * @throws IOException          if the request fails
     * @throws InterruptedException if the thread is interrupted
     */
    private HttpResponse<String> logIn(String idToken) throws IOException, InterruptedException {
        return LocalHttp.post(port, LOGIN, objectMapper.writeValueAsString(Map.of("idToken", idToken)));
    }

    /**
     * Checks that an answer is an error in the API's format.
     *
     * @param response the answer
     * @param status   the expected HTTP status
     * @param code     the expected code
     * @throws AssertionError if the answer is something else
     */
    private void assertProblem(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        assertThat(objectMapper.readTree(response.body()).get("code").asString()).isEqualTo(code);
        assertThat(objectMapper.readTree(response.body()).get("status").asInt()).isEqualTo(status);
        assertThat(objectMapper.readTree(response.body()).has("title")).isTrue();
        assertThat(objectMapper.readTree(response.body()).has("detail")).isTrue();
    }

    /**
     * Counts the accounts of a Google user.
     *
     * @param subject Google's ID of the user
     * @return the number of logins stored for it
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    private int accounts(String subject) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM user_identity WHERE subject = ?", Integer.class,
                subject);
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
     * Names a way of making a bad token, for the test report.
     *
     * @param name  what is wrong
     * @param fault makes the token
     * @return the two together
     *
     * Throws no exceptions.
     */
    private static Named<Function<Login, String>> bad(String name, Function<Login, String> fault) {
        return Named.of(name, fault);
    }

    /**
     * Makes a good token and then puts another address into it, keeping the signature.
     *
     * @param login the login
     * @return the changed token
     *
     * Throws no exceptions.
     */
    private static String altered(Login login) {
        String[] parts = sign(login.good()).split("\\.");
        String content = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
                .replace(ALLOWED, "changed.address@example.com");
        String changed = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(content.getBytes(StandardCharsets.UTF_8));
        return parts[0] + "." + changed + "." + parts[2];
    }

    /**
     * Signs with HMAC, using the published key as the secret, a known way to fool a verifier that
     * lets the token choose the algorithm.
     *
     * @param login the login
     * @return the token
     * @throws IllegalStateException if signing fails
     */
    private static String signedWithPublicKey(Login login) {
        SignedJWT token = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.HS256).keyID(FakeGoogle.KEY.getKeyID()).build(),
                login.good().build());
        try {
            token.sign(new MACSigner(FakeGoogle.KEY.toRSAPublicKey().getEncoded()));
        } catch (JOSEException failure) {
            throw new IllegalStateException(failure);
        }
        return token.serialize();
    }
}
