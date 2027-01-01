package io.github.rj_4.spendcairn.reporting;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.LocalHttp;
import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.auth.MovableClock;
import io.github.rj_4.spendcairn.common.UserTransaction;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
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
import org.springframework.test.context.bean.override.convention.TestBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The breakdown through the API (ANA-1, ANA-6). Today in India is 15 March 2024. Expenses are written
 * straight to the database.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReportBreakdownTest {

    private static final String BREAKDOWN = "/api/v1/reports/breakdown";

    /** Midnight in India at the start of 15 March 2024, which in UTC is still the 14th. */
    private static final Instant NOW = Instant.parse("2024-03-14T18:30:00Z");

    private final ObjectMapper objectMapper = new ObjectMapper();

    @TestBean
    private Clock clock;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

    private TestData testData;

    /** A user with a session who has accepted the privacy notice. */
    private UUID userId;

    /** The {@code Authorization} header of that user. */
    private String authorization;

    /**
     * Gives the clock that replaces the one of the application.
     *
     * @return a clock that stands still
     *
     * Throws no exceptions.
     */
    static Clock clock() {
        return new MovableClock();
    }

    /**
     * Puts the clock to the day of the tests and creates their user.
     *
     * @throws IOException          if the notice cannot be accepted
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    @BeforeEach
    void createUser() throws IOException, InterruptedException {
        ((MovableClock) clock).moveTo(NOW);
        testData = new TestData(jdbcTemplate, userTransaction);
        userId = testData.createUser();
        authorization = "Bearer " + testData.createSession(userId);
        String acceptance = "{\"version\": " + LocalHttp.noticeVersion(port) + ", \"adult\": true}";
        assertThat(LocalHttp.post(port, "/api/v1/me/notice-acceptance", acceptance, authorization).statusCode())
                .isEqualTo(204);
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
     * Each view has its own total and percentages of it, largest amount first and equal ones by code,
     * without categories of 0. The three equal shares of "My expenses" add up to 99.9, not 100, and
     * another user's expense counts nowhere (ANA-1, ANA-6, SEC-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void ana1Ana6EachViewHasItsTotalAndPercentages() throws Exception {
        insert(userId, "2024-03-01", "TRAVEL", "100", "100", "0", null);
        insert(userId, "2024-03-02", "DINING", "100", "100", "0", null);
        insert(userId, "2024-03-15", "HEALTH", "100", "100", "0", null);
        // All of it comes back, so it is only in "Total paid".
        insert(userId, "2024-03-03", "SHOPPING", "300", "300", "300", "PENDING");
        insert(testData.createUser(), "2024-03-01", "TRAVEL", "999", "999", "0", null);

        assertThat(breakdown("")).isEqualTo(objectMapper.readTree("""
                {"from": "2024-03-01", "to": "2024-03-15", "hasExpenses": true,
                 "myExpenses": {"total": "300.00", "categories": [
                     {"category": "DINING", "amount": "100.00", "percentage": "33.3"},
                     {"category": "HEALTH", "amount": "100.00", "percentage": "33.3"},
                     {"category": "TRAVEL", "amount": "100.00", "percentage": "33.3"}]},
                 "totalPaid": {"total": "600.00", "categories": [
                     {"category": "SHOPPING", "amount": "300.00", "percentage": "50.0"},
                     {"category": "DINING", "amount": "100.00", "percentage": "16.7"},
                     {"category": "HEALTH", "amount": "100.00", "percentage": "16.7"},
                     {"category": "TRAVEL", "amount": "100.00", "percentage": "16.7"}]}}
                """));
    }

    /**
     * A percentage has 1 decimal and is rounded half up, also down to 0.0 for a very small share, and one
     * category alone has 100.0 (ANA-1).
     *
     * @param smaller    the amount of one category
     * @param larger     the amount of the other
     * @param ofSmaller  the expected percentage of the first
     * @param ofLarger   the expected percentage of the second
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource({
        "1, 1999, 0.1, 100.0",
        "0.99, 1999.01, 0.0, 100.0",
        "373, 627, 37.3, 62.7",
        "245, 1755, 12.3, 87.8",
        "0.01, 99999999.99, 0.0, 100.0"
    })
    void ana1PercentagesAreRoundedHalfUpToOneDecimal(String smaller, String larger, String ofSmaller,
            String ofLarger) throws Exception {
        insert(userId, "2024-03-05", "DINING", smaller, smaller, "0", null);
        insert(userId, "2024-03-05", "TRAVEL", larger, larger, "0", null);

        JsonNode categories = breakdown("").get("myExpenses").get("categories");

        assertThat(categories.get(0).get("percentage").asString()).isEqualTo(ofLarger);
        assertThat(categories.get(1).get("percentage").asString()).isEqualTo(ofSmaller);
    }

    /**
     * A period without an expense, and one whose expenses add up to 0, have a total of 0 and no
     * category. A view can be 0 while the other is not (ANA-1, ANA-6).
     *
     * @throws Exception if a request fails
     */
    @Test
    void ana1ATotalOfZeroHasNoCategories() throws Exception {
        String zero = "{\"total\": \"0.00\", \"categories\": []}";
        String dates = "{\"from\": \"2024-03-01\", \"to\": \"2024-03-15\", ";
        assertThat(breakdown("")).isEqualTo(objectMapper.readTree(
                dates + "\"hasExpenses\": false, \"myExpenses\": " + zero + ", \"totalPaid\": " + zero + "}"));

        // A gift card paid it all.
        insert(userId, "2024-03-05", "SHOPPING", "600", "0", "0", null);

        assertThat(breakdown("")).isEqualTo(objectMapper.readTree(
                dates + "\"hasExpenses\": true, \"myExpenses\": " + zero + ", \"totalPaid\": " + zero + "}"));

        insert(userId, "2024-03-05", "SHOPPING", "600", "600", "600", "PENDING");

        assertThat(breakdown("").get("myExpenses")).isEqualTo(objectMapper.readTree(zero));
        assertThat(breakdown("").get("totalPaid").get("categories").get(0).get("percentage").asString())
                .isEqualTo("100.0");
    }

    /**
     * Each period has the days of the list of expenses, and its first and last day count, but not the days
     * around them (ANA-1).
     *
     * @param query the parameters
     * @param from  the first day of the period
     * @param to    its last day
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource({
        "'', 2024-03-01, 2024-03-15",
        "period=CURRENT_MONTH, 2024-03-01, 2024-03-15",
        "period=PREVIOUS_MONTH, 2024-02-01, 2024-02-29",
        "period=CURRENT_YEAR, 2024-01-01, 2024-03-15",
        "period=LAST_YEAR, 2023-01-01, 2023-12-31",
        "period=WEEK, 2024-03-11, 2024-03-17",
        "period=ALL_TIME, 1900-01-01, 2024-03-15",
        "period=CUSTOM&from=2024-01-31&to=2024-03-01, 2024-01-31, 2024-03-01"
    })
    void ana1ThePeriodsAreThoseOfTheList(String query, LocalDate from, LocalDate to) throws Exception {
        insert(userId, from.toString(), "DINING", "1", "1", "0", null);
        insert(userId, to.toString(), "DINING", "2", "2", "0", null);
        // No expense can be before 1900.
        if (from.getYear() > 1900) {
            insert(userId, from.minusDays(1).toString(), "DINING", "4", "4", "0", null);
        }
        insert(userId, to.plusDays(1).toString(), "DINING", "8", "8", "0", null);

        JsonNode breakdown = breakdown(query);

        assertThat(breakdown.get("from").asString()).isEqualTo(from.toString());
        assertThat(breakdown.get("to").asString()).isEqualTo(to.toString());
        assertThat(breakdown.get("totalPaid").get("total").asString()).isEqualTo("3.00");
    }

    /**
     * A wrong value, a wrong combination and a parameter sent twice are refused with a fixed text.
     *
     * @param query the parameters
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "period=", "period=sentvalue", "period=WEEK&period=WEEK", "period=%00", "from=2024-01-01",
        "period=CUSTOM", "period=CUSTOM&from=2024-01-02&to=2024-01-01", "period=CUSTOM&from=2024-01-01",
        "period=CUSTOM&from=2024-02-30&to=2024-03-01",
        "period=CUSTOM&from=2024-01-01&to=2024-01-31&to=2024-01-31"
    })
    void ana1ABadParameterIsRefused(String query) throws Exception {
        JsonNode refusal = body(400, LocalHttp.get(port, BREAKDOWN + "?" + query, authorization));

        assertThat(refusal.get("code").asString()).isEqualTo("INVALID_REQUEST");
        assertThat(refusal.get("detail").asString()).doesNotContain("sentvalue", "2024");
    }

    /**
     * Parameters that the breakdown does not know, such as the {@code back} of the home summary, are
     * ignored.
     *
     * @throws Exception if a request fails
     */
    @Test
    void ana1UnknownParametersAreIgnored() throws Exception {
        insert(userId, "2024-03-05", "DINING", "100", "100", "0", null);

        assertThat(breakdown("back=1&category=HEALTH")).isEqualTo(breakdown(""));
    }

    /**
     * The breakdown needs a session and the accepted privacy notice.
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1TheBreakdownNeedsASessionAndTheNotice() throws Exception {
        assertThat(body(401, LocalHttp.get(port, BREAKDOWN)).get("code").asString()).isEqualTo("UNAUTHENTICATED");
        assertThat(body(403, LocalHttp.get(port, BREAKDOWN,
                "Bearer " + testData.createSession(testData.createUser()))).get("code").asString())
                .isEqualTo("NOTICE_REQUIRED");
    }

    /**
     * Asks for the breakdown of the test's user and checks that it is given.
     *
     * @param query the parameters without their {@code ?}, or an empty string
     * @return the answer's body
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private JsonNode breakdown(String query) throws IOException, InterruptedException {
        return body(200, LocalHttp.get(port, BREAKDOWN + "?" + query, authorization));
    }

    /**
     * Reads the body of an answer after checking its status.
     *
     * @param status   the expected status
     * @param response the answer
     * @return the body
     * @throws AssertionError if the status is different
     */
    private JsonNode body(int status, HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return objectMapper.readTree(response.body());
    }

    /**
     * Adds an expense straight to the database.
     *
     * @param user         the user who owns it
     * @param date         the expense date
     * @param category     the code of the category
     * @param bill         the amount of the bill
     * @param paid         the amount paid
     * @param expectedBack the amount expected back
     * @param status       the code of the repayment status, or null
     * @throws org.springframework.dao.DataAccessException if the database refuses the row
     */
    private void insert(UUID user, String date, String category, String bill, String paid, String expectedBack,
            String status) {
        userTransaction.execute(user, () -> jdbcTemplate.update("""
                INSERT INTO expense (id, user_id, expense_date, description, payment_mode, bill_amount,
                                     paid_amount, expected_back_amount, repayment_status, category,
                                     category_source)
                VALUES (?, ?, ?::date, 'Test expense', 'UPI', ?::numeric, ?::numeric, ?::numeric, ?, ?, 'USER')
                """, UUID.randomUUID(), user, date, bill, paid, expectedBack, status, category));
    }
}
