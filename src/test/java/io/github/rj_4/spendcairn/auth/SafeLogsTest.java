package io.github.rj_4.spendcairn.auth;

import static io.github.rj_4.spendcairn.auth.FakeGoogle.claims;
import static io.github.rj_4.spendcairn.auth.FakeGoogle.newSubject;
import static io.github.rj_4.spendcairn.auth.FakeGoogle.sign;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;

import com.nimbusds.jose.JWSAlgorithm;
import io.github.rj_4.spendcairn.LocalHttp;
import io.github.rj_4.spendcairn.SpendCairnApplication;
import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.user.entity.UserIdentity;
import io.github.rj_4.spendcairn.user.entity.UserIdentityKey;
import io.github.rj_4.spendcairn.user.repository.UserIdentityRepository;
import io.github.rj_4.spendcairn.user.service.AccountService;
import java.io.IOException;
import java.net.Socket;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.stubbing.Answer;
import org.slf4j.bridge.SLF4JBridgeHandler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * No personal data in the logs (SEC-6). Values are planted in everything a caller controls and in
 * stored data, requests succeed and fail with them, and none may appear in anything that is written
 * to the console, at the levels that production uses. Each planted value starts with
 * {@code planted}, and they are compared without regard to case.
 */
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spendcairn.auth.allowed-emails=plantedallowed@example.com")
class SafeLogsTest {

    private static final String ALLOWED = "plantedallowed@example.com";
    private static final String NONCE = "/api/v1/auth/nonce";
    private static final String GOOGLE = "/api/v1/auth/google";
    private static final String ME = "/api/v1/me";
    private static final String ACCEPT = "/api/v1/me/notice-acceptance";
    private static final String EXPENSES = "/api/v1/expenses";

    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Every value that must not be logged. */
    private final List<String> planted = new ArrayList<>();

    @MockitoSpyBean
    private AccountService accountService;

    @Autowired
    private UserIdentityRepository userIdentityRepository;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    private TestData testData;

    /**
     * Points the login at the keys of the fake Google.
     *
     * @param registry the test's settings
     *
     * Throws no exceptions.
     */
    @DynamicPropertySource
    static void googleKeys(DynamicPropertyRegistry registry) {
        registry.add("spendcairn.auth.google-keys-url", FakeGoogle::keysUrl);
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
     * Removes the users that a test created, and the accounts that its logins made.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    @AfterEach
    void cleanUp() {
        testData.deleteUsers();
        jdbcTemplate.update("DELETE FROM app_user WHERE id IN (SELECT user_id FROM user_identity WHERE subject LIKE ?)",
                FakeGoogle.SUBJECT_PREFIX + "%");
    }

    /**
     * Checks the path, the query, the headers and the body of requests that succeed and that are
     * refused, and that each is logged by its method, route and status.
     *
     * @param output what is written to the console
     * @throws Exception if a request fails
     */
    @Test
    void sec6NothingACallerSendsIsLogged(CapturedOutput output) throws Exception {
        String token = testData.createSession(testData.createUser());
        secret(token);
        String authorization = "Bearer " + token;

        // The acceptance of the notice, refused and accepted. After it, an unknown path is found unknown.
        int version = LocalHttp.noticeVersion(port);
        assertStatus(400, LocalHttp.post(port, ACCEPT,
                "{\"version\": \"" + plant("NoticeVersion") + "\", \"adult\": true}", authorization));
        assertStatus(400, LocalHttp.post(port, ACCEPT,
                "{\"version\": " + version + ", \"adult\": \"" + plant("Adult") + "\"}", authorization));
        assertStatus(204, LocalHttp.post(port, ACCEPT, "{\"version\": " + version + ", \"adult\": true, \""
                + plant("AcceptanceField") + "\": \"" + plant("AcceptanceValue") + "\"}", authorization));

        assertStatus(401, LocalHttp.get(port, "/api/v1/" + plant("Path")));
        assertStatus(404, LocalHttp.get(port, "/api/v1/" + plant("Path2"), authorization));
        assertStatus(200, LocalHttp.get(port, ME + "?name=" + plant("Query") + "&" + plant("Name") + "=1",
                authorization));
        assertStatus(400, LocalHttp.get(port, ME + ";" + plant("Semicolon"), authorization));

        assertStatus(426, send("GET", ME, "X-App-Version", plant("Version")));
        assertStatus(200, send("GET", ME, "X-App-Version", "0.1.0-" + plant("Suffix"),
                "Authorization", authorization, "User-Agent", plant("Agent"), "X-Forwarded-For", plant("Address"),
                "Cookie", "a=\"" + plant("Cookie"), "X-" + plant("HeaderName"), plant("HeaderValue")));
        assertStatus(401, LocalHttp.get(port, ME, "Bearer " + plant("Token")));
        assertStatus(401, LocalHttp.get(port, ME, "Basic " + plant("Basic")));
        assertStatus(406, send("GET", ME, "X-App-Version", "0.1.0", "Authorization", authorization,
                "Accept", "text/" + plant("Accept")));
        assertStatus(415, send("POST", GOOGLE, "X-App-Version", "0.1.0",
                "Content-Type", "text/" + plant("ContentType")));
        assertStatus(415, send("POST", GOOGLE, "X-App-Version", "0.1.0",
                "Content-Type", plant("NotAContentType")));

        assertStatus(400, LocalHttp.post(port, GOOGLE, "{\"idToken\": \"" + plant("BadJson")));
        assertStatus(400, LocalHttp.post(port, GOOGLE, plant("NotJson")));
        assertStatus(400, LocalHttp.post(port, GOOGLE, "{\"idToken\": {\"" + plant("WrongType") + "\": 1}}"));
        assertStatus(400, LocalHttp.post(port, GOOGLE, "[\"" + plant("Array") + "\"]"));
        assertStatus(400, LocalHttp.post(port, GOOGLE, "{\"" + plant("Field") + "\": \"" + plant("Value") + "\"}"));
        assertStatus(401, LocalHttp.post(port, GOOGLE, "{\"idToken\": \"" + plant("NotAToken") + "\"}"));
        assertStatus(413, LocalHttp.post(port, GOOGLE,
                "{\"idToken\": \"" + plant("Huge").repeat(64 * 1024 / 4) + "\"}"));
        assertStatus(411, LocalHttp.exchange(port, "POST", GOOGLE,
                BodyPublishers.fromPublisher(BodyPublishers.ofString(plant("Chunked"))),
                "X-App-Version", "0.1.0", "Content-Type", "application/json"));

        assertNothingPlanted(output);
        assertThat(output.getAll())
                .contains("method=GET route=/api/v1/me status=200 durationMs=")
                .contains("method=POST route=/api/v1/me/notice-acceptance status=204")
                .contains("method=GET route=none status=401")
                .contains("method=POST route=/api/v1/auth/google status=400")
                .contains("method=POST route=none status=413");
    }

    /**
     * Checks logins: what a token says about its user, tokens that are refused, a login that works, and
     * one that the database refuses. Neither the one-time value nor the session token is logged.
     *
     * @param output what is written to the console
     * @throws Exception if a request fails
     */
    @Test
    void sec6NothingAboutAGoogleLoginIsLogged(CapturedOutput output) throws Exception {
        assertStatus(403, logIn(sign(claims(subject("NotOpen"), plant("Stranger") + "@example.com", nonce())
                .claim("name", plant("StrangerName")))));
        assertStatus(401, logIn(sign(claims(subject("Nonce"), ALLOWED, plant("UnknownNonce")))));
        assertStatus(401, logIn(sign(claims(subject("Expired"), plant("Late") + "@example.com", nonce())
                .expirationTime(Date.from(Instant.now().minusSeconds(3600))))));
        assertStatus(401, logIn(sign(claims(subject("Audience"), ALLOWED, nonce()).audience(plant("Audience")))));
        assertStatus(401, logIn(sign(claims(subject("Forged"), plant("Forger") + "@example.com", nonce()),
                FakeGoogle.newKey(plant("KeyId")), JWSAlgorithm.RS256)));
        assertStatus(401, logIn(sign(claims(subject("Algorithm"), ALLOWED, nonce()), FakeGoogle.KEY,
                JWSAlgorithm.RS512)));
        // PostgreSQL cannot store the character 0, so these two fail in the database.
        assertStatus(500, logIn(sign(claims(subject("Nul") + "\u0000", ALLOWED, nonce()))));
        assertStatus(500, logIn(sign(claims(subject("NulName"), ALLOWED, nonce())
                .claim("name", plant("Name") + "\u0000"))));

        HttpResponse<String> login = logIn(sign(claims(subject("Person"), ALLOWED, nonce())
                .claim("name", plant("PersonName"))));
        assertStatus(200, login);
        String token = objectMapper.readTree(login.body()).get("token").asString();
        secret(token);
        assertStatus(200, LocalHttp.get(port, ME, "Bearer " + token));
        assertStatus(204, LocalHttp.post(port, "/api/v1/auth/logout", "", "Bearer " + token));

        assertNothingPlanted(output);
        assertThat(output.getAll())
                .contains("A request failed", "(SQLSTATE 22021)")
                .contains("method=POST route=/api/v1/auth/logout status=204");
    }

    /**
     * Checks the name and the email address of a profile: read with a stored address, whole and masked,
     * and the name changed, refused and in a body that cannot be read (PROF-1).
     *
     * @param output what is written to the console
     * @throws Exception if a request fails
     */
    @Test
    void sec6Prof1NothingAboutTheProfileIsLogged(CapturedOutput output) throws Exception {
        UUID userId = testData.createUser();
        jdbcTemplate.update("INSERT INTO user_identity (provider, subject, user_id, email) VALUES ('GOOGLE', ?, ?, ?)",
                subject("Profile"), userId, plant("Mailbox") + "@" + plant("Domain") + ".example");
        // What the masked address shows of the mailbox.
        secret("pl***@");
        String token = testData.createSession(userId);
        secret(token);
        String authorization = "Bearer " + token;
        assertStatus(204, LocalHttp.post(port, ACCEPT,
                "{\"version\": " + LocalHttp.noticeVersion(port) + ", \"adult\": true}", authorization));

        HttpResponse<String> profile = LocalHttp.get(port, ME, authorization);
        assertStatus(200, profile);
        assertThat(profile.body()).contains("pl***@plantedDomain.example").doesNotContain("plantedMailbox");
        assertStatus(200, LocalHttp.patch(port, ME, "{\"displayName\": \"" + plant("NewName") + "\"}", authorization));
        for (String body : List.of("{\"displayName\": \"" + plant("LongName").repeat(5) + "\"}",
                "{\"displayName\": \"" + plant("ControlName") + "\\u0000\"}",
                "{\"displayName\": [\"" + plant("ListName") + "\"]}", "{\"displayName\": \"" + plant("BadName"))) {
            assertStatus(400, LocalHttp.patch(port, ME, body, authorization));
        }

        assertNothingPlanted(output);
        assertThat(output.getAll())
                .contains("method=PATCH route=/api/v1/me status=200")
                .contains("method=PATCH route=/api/v1/me status=400");
    }

    /**
     * Checks the values of expenses: added, sent again, refused because the ID is taken, also by another
     * user, refused field by field, and in a body that cannot be read.
     *
     * @param output what is written to the console
     * @throws Exception if a request fails
     */
    @Test
    void sec6NothingAboutAnExpenseIsLogged(CapturedOutput output) throws Exception {
        String authorization = acceptedUser();
        String other = acceptedUser();
        String id = UUID.randomUUID().toString();
        secret(id);
        // Amounts and a date that nothing else would write. The last amount is the own expense.
        secret("1987-06-05");
        for (String amount : List.of("7654321.09", "6543210.98", "5432109.87", "1111101.11")) {
            secret(amount);
        }
        String expense = objectMapper.writeValueAsString(Map.of("id", id, "date", "1987-06-05",
                "description", plant("Description"), "notes", plant("Notes"), "paymentMode", "UPI",
                "billAmount", "7654321.09", "paidAmount", "6543210.98", "expectedBackAmount", "5432109.87",
                "category", "HEALTH"));

        assertStatus(201, LocalHttp.post(port, EXPENSES, expense, authorization));
        assertStatus(200, LocalHttp.post(port, EXPENSES, expense, authorization));
        assertStatus(409, LocalHttp.post(port, EXPENSES, expense, other));
        assertStatus(409, LocalHttp.post(port, EXPENSES,
                expense.replace("plantedNotes", plant("OtherNotes")), authorization));

        Map<String, String> refused = new LinkedHashMap<>();
        for (String field : List.of("id", "date", "description", "notes", "paymentMode", "billAmount", "paidAmount",
                "expectedBackAmount", "repaymentStatus", "category")) {
            // A description and notes are refused only for what they hold.
            refused.put(field, plant("Refused" + field)
                    + (field.equals("description") || field.equals("notes") ? "\u0000" : ""));
        }
        assertStatus(400, LocalHttp.post(port, EXPENSES, objectMapper.writeValueAsString(refused), authorization));
        assertStatus(400, LocalHttp.post(port, EXPENSES, "{\"notes\": \"" + plant("BadExpense"), authorization));
        assertStatus(400, LocalHttp.post(port, EXPENSES,
                "{\"billAmount\": " + plant("NotANumber") + "}", authorization));

        assertNothingPlanted(output);
        assertThat(output.getAll())
                .contains("method=POST route=/api/v1/expenses status=201")
                .contains("method=POST route=/api/v1/expenses status=200")
                .contains("method=POST route=/api/v1/expenses status=409")
                .contains("method=POST route=/api/v1/expenses status=400");
    }

    /**
     * Checks the values of expenses that are viewed, edited and deleted: stored and new ones, an edit that
     * is taken and ones that are refused, another user's requests, and text in place of an ID or a version.
     *
     * @param output what is written to the console
     * @throws Exception if a request fails
     */
    @Test
    void sec6NothingAboutViewingEditingAndDeletingIsLogged(CapturedOutput output) throws Exception {
        String authorization = acceptedUser();
        String other = acceptedUser();
        String id = UUID.randomUUID().toString();
        secret(id);
        // Amounts and dates that nothing else would write.
        for (String value : List.of("1976-05-04", "1965-04-03", "8765432.19", "7654320.18", "6543219.87")) {
            secret(value);
        }
        assertStatus(201, LocalHttp.post(port, EXPENSES, objectMapper.writeValueAsString(Map.of("id", id,
                "date", "1976-05-04", "description", plant("Stored"), "notes", plant("StoredNotes"),
                "paymentMode", "UPI", "billAmount", "8765432.19")), authorization));
        String expense = EXPENSES + "/" + id;
        String edit = objectMapper.writeValueAsString(Map.of("version", 0, "date", "1965-04-03",
                "description", plant("Edited"), "notes", plant("EditedNotes"), "billAmount", "7654320.18",
                "paidAmount", "6543219.87", "category", "INSURANCE"));

        assertStatus(200, LocalHttp.get(port, expense, authorization));
        // A search that finds the stored expense, one that finds nothing and two that are refused.
        assertStatus(200, LocalHttp.get(port, EXPENSES + "?period=ALL_TIME&search=plantedStored", authorization));
        assertStatus(200, LocalHttp.get(port, EXPENSES + "?search=" + plant("Search"), authorization));
        assertStatus(400, LocalHttp.get(port, EXPENSES + "?search=" + plant("NulSearch") + "%00", authorization));
        assertStatus(400, LocalHttp.get(port, EXPENSES + "?search=" + plant("Twice") + "&search=a", authorization));
        assertStatus(404, LocalHttp.get(port, expense, other));
        assertStatus(404, LocalHttp.patch(port, expense, edit, other));
        assertStatus(404, LocalHttp.send(port, "DELETE", expense, other));
        assertStatus(200, LocalHttp.patch(port, expense, edit, authorization));
        // The same edit again is now outdated.
        assertStatus(409, LocalHttp.patch(port, expense, edit, authorization));

        Map<String, String> refused = new LinkedHashMap<>();
        for (String field : List.of("date", "description", "notes", "paymentMode", "billAmount", "paidAmount",
                "expectedBackAmount", "repaymentStatus", "category")) {
            refused.put(field, plant("Edit" + field)
                    + (field.equals("description") || field.equals("notes") ? "\u0000" : ""));
        }
        String refusedFields = objectMapper.writeValueAsString(refused);
        assertStatus(400, LocalHttp.patch(port, expense,
                "{\"version\": 1, " + refusedFields.substring(1), authorization));
        assertStatus(400, LocalHttp.patch(port, expense,
                "{\"version\": \"" + plant("EditVersion") + "\"}", authorization));
        assertStatus(400, LocalHttp.patch(port, expense, "{\"notes\": \"" + plant("BadEdit"), authorization));
        assertStatus(404, LocalHttp.get(port, EXPENSES + "/" + plant("Id"), authorization));
        assertStatus(404, LocalHttp.send(port, "DELETE", EXPENSES + "/" + plant("DeletedId"), authorization));
        assertStatus(204, LocalHttp.send(port, "DELETE", expense, authorization));
        assertStatus(404, LocalHttp.get(port, expense, authorization));

        assertNothingPlanted(output);
        assertThat(output.getAll())
                .contains("method=GET route=/api/v1/expenses/{id} status=200")
                .contains("method=PATCH route=/api/v1/expenses/{id} status=200")
                .contains("method=PATCH route=/api/v1/expenses/{id} status=409")
                .contains("method=PATCH route=/api/v1/expenses/{id} status=400")
                .contains("method=DELETE route=/api/v1/expenses/{id} status=204")
                .contains("method=GET route=/api/v1/expenses/{id} status=404");
    }

    /**
     * Checks the parameters of the list and what it shows: a list that succeeds, with its cursor, and
     * each parameter refused.
     *
     * @param output what is written to the console
     * @throws Exception if a request fails
     */
    @Test
    void sec6NothingAboutTheExpenseListIsLogged(CapturedOutput output) throws Exception {
        String authorization = acceptedUser();
        // Dates and amounts that nothing else would write.
        // The last amount is the total of the day of the 31 expenses.
        for (String value : List.of("1954-03-02", "1954-03-01", "1954-03-03", "9876543.21", "306172839.51")) {
            secret(value);
        }
        for (int number = 0; number < 31; number++) {
            assertStatus(201, LocalHttp.post(port, EXPENSES, objectMapper.writeValueAsString(Map.of(
                    "id", UUID.randomUUID().toString(), "date", "1954-03-02", "description", plant("Listed" + number),
                    "paymentMode", "UPI", "billAmount", "9876543.21", "category", "TAX_PAYMENTS")), authorization));
        }
        String period = EXPENSES + "?period=CUSTOM&from=1954-03-01&to=1954-03-03&category=TAX_PAYMENTS";

        HttpResponse<String> first = LocalHttp.get(port, period, authorization);
        assertStatus(200, first);
        String cursor = objectMapper.readTree(first.body()).get("nextCursor").asString();
        secret(cursor);
        assertStatus(200, LocalHttp.get(port, period + "&cursor=" + cursor, authorization));
        // The cursor of an order by amount also holds an amount.
        HttpResponse<String> byAmount = LocalHttp.get(port, period + "&sort=AMOUNT_HIGH", authorization);
        assertStatus(200, byAmount);
        String amountCursor = objectMapper.readTree(byAmount.body()).get("nextCursor").asString();
        secret(amountCursor);
        assertStatus(200,
                LocalHttp.get(port, period + "&sort=AMOUNT_HIGH&cursor=" + amountCursor, authorization));
        assertStatus(400, LocalHttp.get(port, period + "&cursor=" + amountCursor, authorization));

        for (String query : List.of("period=" + plant("Period"), "sort=" + plant("Sort"),
                "period=CUSTOM&from=" + plant("From") + "&to="
                + plant("To"), "from=" + plant("FromAlone"), "category=" + plant("Category"),
                "cursor=" + plant("Cursor"), "period=WEEK&period=" + plant("Repeated"),
                plant("ParameterName") + "=" + plant("ParameterValue") + "&period=" + plant("Beside"))) {
            assertStatus(400, LocalHttp.get(port, EXPENSES + "?" + query, authorization));
        }
        // Java's client sends no broken percent-code, so this one is written by hand.
        refusedByTomcat("GET " + EXPENSES + "?cursor=" + plant("Broken") + "%zz HTTP/1.1\r\nHost: localhost\r\n"
                + "X-App-Version: 0.1.0\r\nAuthorization: " + authorization + "\r\n");

        assertNothingPlanted(output);
        assertThat(output.getAll())
                .contains("method=GET route=/api/v1/expenses status=200")
                .contains("method=GET route=/api/v1/expenses status=400");
    }

    /**
     * Checks the parameters of the home summary and what it shows: a summary that succeeds, and each
     * parameter refused.
     *
     * @param output what is written to the console
     * @throws Exception if a request fails
     */
    @Test
    void sec6NothingAboutTheHomeSummaryIsLogged(CapturedOutput output) throws Exception {
        String authorization = acceptedUser();
        // A date and amounts that nothing else would write. The last amount is the own expense.
        for (String value : List.of("1943-02-01", "8642097.53", "7531086.42", "1111011.11")) {
            secret(value);
        }
        assertStatus(201, LocalHttp.post(port, EXPENSES, objectMapper.writeValueAsString(Map.of(
                "id", UUID.randomUUID().toString(), "date", "1943-02-01", "description", plant("Summed"),
                "paymentMode", "UPI", "billAmount", "8642097.53", "expectedBackAmount", "7531086.42")),
                authorization));
        String summary = "/api/v1/reports/summary";

        HttpResponse<String> found = LocalHttp.get(port,
                summary + "?period=CUSTOM&from=1943-02-01&to=1943-02-01", authorization);
        assertStatus(200, found);
        assertThat(found.body()).contains("1111011.11");

        for (String query : List.of("period=" + plant("SummaryPeriod"), "period=CUSTOM&from="
                + plant("SummaryFrom") + "&to=" + plant("SummaryTo"), "back=" + plant("Back"),
                "back=1&back=" + plant("RepeatedBack"), "period=LAST_YEAR&back=" + plant("BackOfLastYear"))) {
            assertStatus(400, LocalHttp.get(port, summary + "?" + query, authorization));
        }

        assertNothingPlanted(output);
        assertThat(output.getAll())
                .contains("method=GET route=/api/v1/reports/summary status=200")
                .contains("method=GET route=/api/v1/reports/summary status=400");
    }

    /**
     * Checks the parameters of the breakdown and what it shows: one that succeeds, and each parameter
     * refused.
     *
     * @param output what is written to the console
     * @throws Exception if a request fails
     */
    @Test
    void sec6NothingAboutTheBreakdownIsLogged(CapturedOutput output) throws Exception {
        String authorization = acceptedUser();
        // A date and an amount that nothing else would write.
        for (String value : List.of("1944-02-01", "7531902.46")) {
            secret(value);
        }
        assertStatus(201, LocalHttp.post(port, EXPENSES, objectMapper.writeValueAsString(Map.of(
                "id", UUID.randomUUID().toString(), "date", "1944-02-01", "description", plant("Broken"),
                "paymentMode", "UPI", "billAmount", "7531902.46")),
                authorization));
        String breakdown = "/api/v1/reports/breakdown";

        HttpResponse<String> found = LocalHttp.get(port,
                breakdown + "?period=CUSTOM&from=1944-02-01&to=1944-02-01", authorization);
        assertStatus(200, found);
        assertThat(found.body()).contains("7531902.46");

        for (String query : List.of("period=" + plant("BreakdownPeriod"), "period=CUSTOM&from="
                + plant("BreakdownFrom") + "&to=" + plant("BreakdownTo"))) {
            assertStatus(400, LocalHttp.get(port, breakdown + "?" + query, authorization));
        }

        assertNothingPlanted(output);
        assertThat(output.getAll())
                .contains("method=GET route=/api/v1/reports/breakdown status=200")
                .contains("method=GET route=/api/v1/reports/breakdown status=400");
    }

    /**
     * Checks the parameters of the comparison and what it shows: one that succeeds, and each parameter
     * refused.
     *
     * @param output what is written to the console
     * @throws Exception if a request fails
     */
    @Test
    void sec6NothingAboutTheComparisonIsLogged(CapturedOutput output) throws Exception {
        String authorization = acceptedUser();
        // Months and an amount that nothing else would write.
        for (String value : List.of("1945-03-01", "1945-02", "1945-03", "6420975.31")) {
            secret(value);
        }
        assertStatus(201, LocalHttp.post(port, EXPENSES, objectMapper.writeValueAsString(Map.of(
                "id", UUID.randomUUID().toString(), "date", "1945-03-01", "description", plant("Compared"),
                "paymentMode", "UPI", "billAmount", "6420975.31")),
                authorization));
        String comparison = "/api/v1/reports/comparison";

        HttpResponse<String> found = LocalHttp.get(port, comparison + "?month=1945-03&with=1945-02", authorization);
        assertStatus(200, found);
        assertThat(found.body()).contains("6420975.31");

        for (String query : List.of("month=" + plant("ComparisonMonth"), "with=" + plant("ComparisonWith"))) {
            assertStatus(400, LocalHttp.get(port, comparison + "?" + query, authorization));
        }

        assertNothingPlanted(output);
        assertThat(output.getAll())
                .contains("method=GET route=/api/v1/reports/comparison status=200")
                .contains("method=GET route=/api/v1/reports/comparison status=400");
    }

    /**
     * Checks the parameter of the trend and what it shows: a month that succeeds, and one refused.
     *
     * @param output what is written to the console
     * @throws Exception if a request fails
     */
    @Test
    void sec6NothingAboutTheTrendIsLogged(CapturedOutput output) throws Exception {
        String authorization = acceptedUser();
        // A month and an amount that nothing else would write.
        for (String value : List.of("1943-02", "8642013.57")) {
            secret(value);
        }
        assertStatus(201, LocalHttp.post(port, EXPENSES, objectMapper.writeValueAsString(Map.of(
                "id", UUID.randomUUID().toString(), "date", "1943-02-01", "description", plant("Broken"),
                "paymentMode", "UPI", "billAmount", "8642013.57")),
                authorization));
        String trend = "/api/v1/reports/trend";

        HttpResponse<String> found = LocalHttp.get(port, trend + "?month=1943-02", authorization);
        assertStatus(200, found);
        assertThat(found.body()).contains("8642013.57");
        assertStatus(400, LocalHttp.get(port, trend + "?month=" + plant("TrendMonth"), authorization));

        assertNothingPlanted(output);
        assertThat(output.getAll())
                .contains("method=GET route=/api/v1/reports/trend status=200")
                .contains("method=GET route=/api/v1/reports/trend status=400");
    }

    /**
     * Checks the deletion of an account that holds a name, a login and an expense, and the request with
     * the ended session that follows (PROF-3).
     *
     * @param output what is written to the console
     * @throws Exception if a request fails
     */
    @Test
    void sec6Prof3NothingAboutADeletedAccountIsLogged(CapturedOutput output) throws Exception {
        UUID userId = testData.createUser();
        secret(userId.toString());
        jdbcTemplate.update("UPDATE app_user SET display_name = ? WHERE id = ?", plant("DeletedName"), userId);
        jdbcTemplate.update("INSERT INTO user_identity (provider, subject, user_id, email) VALUES ('GOOGLE', ?, ?, ?)",
                subject(plant("DeletedSubject")), userId, plant("DeletedMail") + "@example.com");
        UUID expenseId = testData.createExpense(userId);
        String description = plant("DeletedExpense");
        userTransaction.execute(userId,
                () -> jdbcTemplate.update("UPDATE expense SET description = ? WHERE id = ?", description, expenseId));
        String token = testData.createSession(userId);
        secret(token);

        assertStatus(204, LocalHttp.send(port, "DELETE", ME, "Bearer " + token));
        assertStatus(401, LocalHttp.send(port, "DELETE", ME, "Bearer " + token));

        assertNothingPlanted(output);
        assertThat(output.getAll())
                .contains("method=DELETE route=/api/v1/me status=204")
                .contains("method=DELETE route=none status=401");
    }

    /**
     * Neither a collection's name nor its ID is logged, whether it is added, refused, read, renamed or
     * deleted, by its owner or by another user (SEC-6, COL-1).
     *
     * @param output what the application wrote
     * @throws Exception if a request fails
     */
    @Test
    void sec6Col1NothingAboutACollectionIsLogged(CapturedOutput output) throws Exception {
        String authorization = acceptedUser();
        String other = acceptedUser();
        String id = UUID.randomUUID().toString();
        secret(id);
        String collections = "/api/v1/collections";
        String added = "{\"id\": \"" + id + "\", \"name\": \"" + plant("Collection") + "\"}";

        assertStatus(201, LocalHttp.post(port, collections, added, authorization));
        assertStatus(200, LocalHttp.post(port, collections, added, authorization));
        assertStatus(409, LocalHttp.post(port, collections, added, other));
        assertStatus(409, LocalHttp.post(port, collections,
                added.replace(id, UUID.randomUUID().toString()), authorization));
        assertStatus(400, LocalHttp.post(port, collections, "{\"id\": \"" + plant("CollectionId")
                + "\", \"name\": \"" + plant("NulName") + "\\u0000\"}", authorization));
        assertStatus(400, LocalHttp.post(port, collections, "{\"name\": \"" + plant("BadCollection"), authorization));
        String address = collections + "/" + id;
        assertStatus(200, LocalHttp.get(port, address, authorization));
        assertStatus(404, LocalHttp.get(port, address, other));
        assertStatus(200, LocalHttp.patch(port, address, "{\"name\": \"" + plant("Renamed") + "\"}", authorization));
        assertStatus(404, LocalHttp.patch(port, address, "{\"name\": \"" + plant("OthersName") + "\"}", other));
        assertStatus(404, LocalHttp.get(port, collections + "/" + plant("AskedId"), authorization));
        String expenseId = UUID.randomUUID().toString();
        secret(expenseId);
        assertStatus(201, LocalHttp.post(port, EXPENSES, objectMapper.writeValueAsString(Map.of("id", expenseId,
                "date", "1933-02-01", "description", plant("Grouped"), "paymentMode", "UPI", "billAmount", "5",
                "collectionIds", List.of(id))), authorization));
        String membership = address + "/expenses/" + expenseId;
        assertStatus(200, LocalHttp.send(port, "PUT", membership, authorization));
        assertStatus(200, LocalHttp.send(port, "DELETE", membership, authorization));
        assertStatus(404, LocalHttp.send(port, "PUT", membership, other));
        assertStatus(200, LocalHttp.get(port, EXPENSES + "?period=ALL_TIME&collection=" + id, authorization));
        assertStatus(404, LocalHttp.get(port, EXPENSES + "?collection=" + plant("Filter"), authorization));
        assertStatus(400, LocalHttp.patch(port, EXPENSES + "/" + expenseId,
                "{\"version\": 0, \"collectionIds\": [\"" + plant("BadId") + "\"]}", authorization));
        assertStatus(200, LocalHttp.get(port, "/api/v1/collections?search=" + plant("Sought"), authorization));
        assertStatus(400, LocalHttp.get(port, "/api/v1/collections?sort=" + plant("Order"), authorization));
        assertStatus(204, LocalHttp.send(port, "DELETE", address, authorization));

        assertNothingPlanted(output);
        assertThat(output.getAll())
                .contains("method=POST route=/api/v1/collections status=201")
                .contains("method=PATCH route=/api/v1/collections/{id} status=200")
                .contains("method=DELETE route=/api/v1/collections/{id} status=204")
                .contains("method=PUT route=/api/v1/collections/{id}/expenses/{expenseId} status=200");
    }

    /**
     * Checks database errors whose messages quote data: a stored name, a value of the statement and
     * the stored description of an expense. The log still names the exceptions, the database's code and the
     * place in our code.
     *
     * @param output what is written to the console
     * @throws Exception if a request fails
     */
    @Test
    void sec6ADatabaseErrorLogsNoData(CapturedOutput output) throws Exception {
        UUID userId = testData.createUser();
        jdbcTemplate.update("UPDATE app_user SET display_name = ? WHERE id = ?", plant("StoredName"), userId);
        String authorization = "Bearer " + testData.createSession(userId);
        String description = plant("Expense");
        String value = plant("SqlValue");
        UUID expenseId = testData.createExpense(userId);
        userTransaction.execute(userId,
                () -> jdbcTemplate.update("UPDATE expense SET description = ? WHERE id = ?", description, expenseId));

        String subject = subject("Stored");
        jdbcTemplate.update("INSERT INTO user_identity (provider, subject, user_id) VALUES ('GOOGLE', ?, ?)",
                subject, userId);

        // The check of every logged-in request reads the database, and here fails in it.
        List<Answer<Boolean>> failures = List.of(
                // "Failing row contains (...)", with the stored name and the new value.
                call -> jdbcTemplate.update("UPDATE app_user SET status = ? WHERE id = ?", value, userId) > 0,
                // "invalid input syntax for type integer: ...", with the value itself.
                call -> jdbcTemplate.queryForObject("SELECT ?::int", Integer.class, value) > 0,
                // "invalid input syntax for type integer: ...", with the description of the expense. A
                // refused row would not show it: with row-level security, PostgreSQL leaves the row out.
                call -> userTransaction.execute(userId, () -> jdbcTemplate.queryForObject(
                        "SELECT description::int FROM expense WHERE id = ?", Integer.class, expenseId)) > 0,
                // Hibernate logs a failed statement itself: "Key (provider, subject)=(...) already exists".
                call -> userIdentityRepository.save(new UserIdentity(
                        new UserIdentityKey("GOOGLE", subject), userId, value)) != null);

        for (Answer<Boolean> failure : failures) {
            doAnswer(failure).when(accountService).isBlocked(userId);
            assertStatus(500, LocalHttp.get(port, ME, authorization));
        }

        assertNothingPlanted(output);
        assertThat(output.getAll())
                .contains("org.springframework.dao.DataIntegrityViolationException",
                        "Caused by: org.postgresql.util.PSQLException (SQLSTATE 23514)", "(SQLSTATE 22P02)",
                        "(SQLSTATE 23505)", "org.hibernate",
                        "\tat " + SafeLogsTest.class.getName())
                .contains("status=500");
    }

    /**
     * Checks requests that Tomcat refuses before the application sees them. Tomcat logs them itself, with
     * what was sent.
     *
     * @param output what is written to the console
     * @throws IOException if a request cannot be sent
     */
    @Test
    void sec6WhatTomcatRefusesIsNotLogged(CapturedOutput output) throws IOException {
        refusedByTomcat(plant("Method") + "{ / HTTP/1.1\r\nHost: localhost\r\n");
        refusedByTomcat("GET /api/<" + plant("Target") + "> HTTP/1.1\r\nHost: localhost\r\n");
        refusedByTomcat("GET /api HTTP/" + plant("Protocol") + "\r\nHost: localhost\r\n");
        refusedByTomcat("GET /api HTTP/1.1\r\nHost: " + plant("Host") + "_{}\r\n");
        refusedByTomcat("GET /api HTTP/1.1\r\nHost: localhost\r\nX-Large: " + plant("Large").repeat(2000) + "\r\n");

        assertNothingPlanted(output);
        // Tomcat did log, so there was something to leave out.
        assertThat(output.getAll()).contains("INFO [", "] org.apache.coyote.http11.Http11Processor at ");
    }

    /**
     * Checks that a startup that fails, and an error that nothing catches on a thread of its own, name
     * their exceptions without the messages. The application is started as the server starts it, with a
     * port that is not a number, which Spring Boot's report of the failure would quote.
     *
     * @param output what is written to the console
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    @Test
    void sec6AStartupOrBackgroundErrorLogsNoMessages(CapturedOutput output) throws InterruptedException {
        Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        try {
            String port = plant("Port");
            String emails = plant("Setting") + "@example.com";
            assertThatThrownBy(() -> SpendCairnApplication.main(new String[] {
                    "--server.port=" + port, "--spendcairn.auth.allowed-emails=" + emails}))
                    .hasStackTraceContaining(port);

            IllegalStateException failure = new IllegalStateException(plant("Background"),
                    new IllegalArgumentException(plant("Cause")));
            failure.addSuppressed(new RuntimeException(plant("Suppressed")));
            Thread background = new Thread(() -> {
                throw failure;
            });
            background.start();
            background.join();

            assertNothingPlanted(output);
            assertThat(output.getAll())
                    .contains("The application could not start", "java.lang.NumberFormatException", "A thread failed",
                            "java.lang.IllegalStateException", "Suppressed: java.lang.RuntimeException",
                            "Caused by: java.lang.IllegalArgumentException");
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before);
            // Spring Boot's clean-up after the failed start stops passing Java's own logging, which
            // Tomcat uses, on to Logback. The other tests need it.
            SLF4JBridgeHandler.removeHandlersForRootLogger();
            SLF4JBridgeHandler.install();
        }
    }

    /**
     * Creates a user with a session who has accepted the privacy notice. The token must not be logged.
     *
     * @return the {@code Authorization} header of the session
     * @throws IOException          if a request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private String acceptedUser() throws IOException, InterruptedException {
        String token = testData.createSession(testData.createUser());
        secret(token);
        assertStatus(204, LocalHttp.post(port, ACCEPT,
                "{\"version\": " + LocalHttp.noticeVersion(port) + ", \"adult\": true}", "Bearer " + token));
        return "Bearer " + token;
    }

    /**
     * Makes a value that must not be logged.
     *
     * @param what where it is planted
     * @return the value, of letters and digits only
     *
     * Throws no exceptions.
     */
    private String plant(String what) {
        String value = "planted" + what;
        secret(value);
        return value;
    }

    /**
     * Notes a value that must not be logged.
     *
     * @param value the value
     *
     * Throws no exceptions.
     */
    private void secret(String value) {
        planted.add(value);
    }

    /**
     * Makes a subject of Google that holds a planted value, and that {@link #cleanUp()} finds.
     *
     * @param what which login it is for
     * @return the subject
     *
     * Throws no exceptions.
     */
    private String subject(String what) {
        return newSubject() + plant("Subject" + what);
    }

    /**
     * Gets a one-time value, which must not be logged either.
     *
     * @return the value
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private String nonce() throws IOException, InterruptedException {
        JsonNode answer = objectMapper.readTree(LocalHttp.post(port, NONCE, "").body());
        String nonce = answer.get("nonce").asString();
        secret(nonce);
        return nonce;
    }

    /**
     * Sends an ID token to the login. The token, and its middle part with the claims, must not be logged.
     *
     * @param idToken the token
     * @return the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private HttpResponse<String> logIn(String idToken) throws IOException, InterruptedException {
        secret(idToken);
        secret(idToken.split("\\.")[1]);
        return LocalHttp.post(port, GOOGLE,
                objectMapper.writeValueAsString(Map.of("idToken", idToken)));
    }

    /**
     * Sends a request with exactly these headers and no body.
     *
     * @param method  the HTTP method
     * @param path    the path
     * @param headers the name and value of each header, one after the other
     * @return the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private HttpResponse<String> send(String method, String path, String... headers)
            throws IOException, InterruptedException {
        return LocalHttp.exchange(port, method, path, BodyPublishers.noBody(), headers);
    }

    /**
     * Sends bytes that are not a good request, and checks that the answer is a refusal.
     *
     * @param head the request line and headers, without the empty line that ends them
     * @throws IOException    if the request cannot be sent or no answer arrives in 5 seconds
     * @throws AssertionError if the answer is not 400
     */
    private void refusedByTomcat(String head) throws IOException {
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(5000);
            socket.getOutputStream().write((head + "\r\n").getBytes(StandardCharsets.ISO_8859_1));
            socket.getOutputStream().flush();
            byte[] start = socket.getInputStream().readNBytes(12);
            assertThat(new String(start, StandardCharsets.ISO_8859_1)).isIn("HTTP/1.1 400", "HTTP/1.1 505");
        }
    }

    /**
     * Checks the status of an answer, so that a test cannot pass because a request did not get as far
     * as it should.
     *
     * @param status   the expected status
     * @param response the answer
     * @throws AssertionError if the status is different
     */
    private static void assertStatus(int status, HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    }

    /**
     * Checks that no planted value is in anything written to the console.
     *
     * @param output what was written
     * @throws AssertionError if one is, naming those that are
     */
    private void assertNothingPlanted(CapturedOutput output) {
        String logged = output.getAll().toLowerCase(Locale.ROOT);
        assertThat(planted.stream().filter(value -> logged.contains(value.toLowerCase(Locale.ROOT))).toList())
                .as("planted values that were logged")
                .isEmpty();
    }
}
