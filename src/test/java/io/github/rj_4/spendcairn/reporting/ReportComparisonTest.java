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
 * The comparison through the API (ANA-3 to ANA-6). Today in India is 23 December 2025. Expenses are written
 * straight to the database. {@code ComparisonResolverTest} has the other dates.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReportComparisonTest {

    private static final String COMPARISON = "/api/v1/reports/comparison";

    /** Midnight in India at the start of 23 December 2025, which in UTC is still the 22nd. */
    private static final Instant NOW = Instant.parse("2025-12-22T18:30:00Z");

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
     * On 23 December, 1 to 23 December is compared with 1 to 23 November, overall and per category in both
     * views. A category on one side only is listed, one without an earlier amount has no percentage, and
     * another user's expenses count nowhere (ANA-3, ANA-4, ANA-6, SEC-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void ana3Ana4Ana6On23DecemberTheFirst23DaysAreCompared() throws Exception {
        insert(userId, "2025-12-01", "DINING", "100", "100", "0", null);
        insert(userId, "2025-12-23", "TRAVEL", "300", "300", "0", null);
        insert(userId, "2025-12-24", "TRAVEL", "5000", "5000", "0", null);
        insert(userId, "2025-11-01", "DINING", "200", "200", "0", null);
        // All of it comes back, so it is only in "Total paid".
        insert(userId, "2025-11-23", "SHOPPING", "50", "50", "50", "PENDING");
        insert(userId, "2025-11-23", "HEALTH", "100", "100", "0", null);
        insert(userId, "2025-11-24", "HEALTH", "7000", "7000", "0", null);
        insert(testData.createUser(), "2025-11-05", "DINING", "999", "999", "0", null);

        assertThat(comparison("")).isEqualTo(objectMapper.readTree("""
                {"month": "2025-12", "with": "2025-11", "from": "2025-12-01", "to": "2025-12-23",
                 "withFrom": "2025-11-01", "withTo": "2025-11-23", "hasEarlierData": true, "otherYears": [],
                 "myExpenses": {"total": "400.00", "withTotal": "300.00", "change": "100.00", "percentage": "33.3",
                     "categories": [
                     {"category": "TRAVEL", "amount": "300.00", "withAmount": "0.00", "change": "300.00",
                      "percentage": null},
                     {"category": "DINING", "amount": "100.00", "withAmount": "200.00", "change": "-100.00",
                      "percentage": "-50.0"},
                     {"category": "HEALTH", "amount": "0.00", "withAmount": "100.00", "change": "-100.00",
                      "percentage": "-100.0"}]},
                 "totalPaid": {"total": "400.00", "withTotal": "350.00", "change": "50.00", "percentage": "14.3",
                     "categories": [
                     {"category": "TRAVEL", "amount": "300.00", "withAmount": "0.00", "change": "300.00",
                      "percentage": null},
                     {"category": "DINING", "amount": "100.00", "withAmount": "200.00", "change": "-100.00",
                      "percentage": "-50.0"},
                     {"category": "HEALTH", "amount": "0.00", "withAmount": "100.00", "change": "-100.00",
                      "percentage": "-100.0"},
                     {"category": "SHOPPING", "amount": "0.00", "withAmount": "50.00", "change": "-50.00",
                      "percentage": "-100.0"}]}}
                """));
    }

    /**
     * Categories are ordered by amount, then by the other month's amount, both largest first, then by code
     * (ANA-3).
     *
     * @throws Exception if a request fails
     */
    @Test
    void ana3CategoriesAreOrderedByAmountThenEarlierAmountThenCode() throws Exception {
        insert(userId, "2025-12-02", "TRAVEL", "100", "100", "0", null);
        insert(userId, "2025-12-02", "HEALTH", "100", "100", "0", null);
        insert(userId, "2025-12-02", "DINING", "100", "100", "0", null);
        insert(userId, "2025-11-02", "TRAVEL", "5", "5", "0", null);
        insert(userId, "2025-11-02", "SHOPPING", "900", "900", "0", null);

        assertThat(comparison("").get("myExpenses").get("categories").valueStream()
                .map(category -> category.get("category").asString()))
                .containsExactly("TRAVEL", "DINING", "HEALTH", "SHOPPING");
    }

    /**
     * The change is the shown amount less the other one. The percentage is of the other one, with 1 decimal,
     * rounded half up, and there is none if that is 0 (ANA-3, ANA-5).
     *
     * @param amount     the amount in December
     * @param withAmount the amount in November
     * @param change     the expected change
     * @param percentage the expected percentage, or nothing for none
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource({
        "137.30, 100, 37.30, 37.3",
        "91.60, 100, -8.40, -8.4",
        "200, 100, 100.00, 100.0",
        "100.05, 100, 0.05, 0.1",
        "99.95, 100, -0.05, -0.1",
        "100.04, 100, 0.04, 0.0",
        "100, 100, 0.00, 0.0",
        "300, 900, -600.00, -66.7",
        "100, , 100.00, "
    })
    void ana3Ana5TheChangeAndItsPercentage(String amount, String withAmount, String change, String percentage)
            throws Exception {
        insert(userId, "2025-12-05", "DINING", amount, amount, "0", null);
        if (withAmount != null) {
            insert(userId, "2025-11-05", "DINING", withAmount, withAmount, "0", null);
        }

        JsonNode view = comparison("").get("myExpenses");

        for (JsonNode entry : new JsonNode[] {view, view.get("categories").get(0)}) {
            assertThat(entry.get("change").asString()).isEqualTo(change);
            if (percentage == null) {
                assertThat(entry.get("percentage").isNull()).isTrue();
            } else {
                assertThat(entry.get("percentage").asString()).isEqualTo(percentage);
            }
        }
    }

    /**
     * Without an expense in the other days there is no earlier data, but the month's total is still given.
     * Earlier expenses that add up to 0 are data, with no percentage (ANA-5).
     *
     * @throws Exception if a request fails
     */
    @Test
    void ana5NoEarlierDataAndAnEarlierTotalOfZeroDiffer() throws Exception {
        insert(userId, "2025-12-05", "DINING", "100", "100", "0", null);
        // Outside 1 to 23 November.
        insert(userId, "2025-11-24", "DINING", "100", "100", "0", null);

        JsonNode none = comparison("");

        assertThat(none.get("hasEarlierData").asBoolean()).isFalse();
        assertThat(none.get("myExpenses").get("total").asString()).isEqualTo("100.00");
        assertThat(none.get("myExpenses").get("withTotal").asString()).isEqualTo("0.00");
        assertThat(none.get("myExpenses").get("percentage").isNull()).isTrue();

        // A gift card paid it all.
        insert(userId, "2025-11-05", "SHOPPING", "600", "0", "0", null);

        JsonNode zero = comparison("");

        assertThat(zero.get("hasEarlierData").asBoolean()).isTrue();
        for (String viewName : new String[] {"myExpenses", "totalPaid"}) {
            JsonNode view = zero.get(viewName);
            assertThat(view.get("withTotal").asString()).isEqualTo("0.00");
            assertThat(view.get("percentage").isNull()).isTrue();
            assertThat(view.get("categories").valueStream().map(category -> category.get("category").asString()))
                    .containsExactly("DINING");
        }
    }

    /**
     * The other years are those earlier ones with an expense on any day of the same month, newest first, and
     * one of them can be compared with (ANA-3, ANA-4).
     *
     * @throws Exception if a request fails
     */
    @Test
    void ana3TheSameMonthOfEarlierYearsWithDataCanBeComparedWith() throws Exception {
        // After the 23rd, so in the month but not in the days that are compared.
        insert(userId, "2022-12-31", "DINING", "1", "1", "0", null);
        insert(userId, "2024-12-01", "DINING", "40", "40", "0", null);
        insert(userId, "2024-12-23", "DINING", "40", "40", "0", null);
        insert(userId, "2023-11-10", "DINING", "1", "1", "0", null);
        insert(userId, "2025-12-10", "DINING", "100", "100", "0", null);
        insert(testData.createUser(), "2021-12-10", "DINING", "1", "1", "0", null);

        JsonNode comparison = comparison("with=2024-12");

        assertThat(comparison.get("otherYears")).isEqualTo(objectMapper.readTree("[\"2024-12\", \"2022-12\"]"));
        assertThat(comparison.get("with").asString()).isEqualTo("2024-12");
        assertThat(comparison.get("withTo").asString()).isEqualTo("2024-12-23");
        assertThat(comparison.get("myExpenses").get("withTotal").asString()).isEqualTo("80.00");
        assertThat(comparison.get("myExpenses").get("percentage").asString()).isEqualTo("25.0");
        assertThat(comparison("month=2024-12").get("otherYears"))
                .isEqualTo(objectMapper.readTree("[\"2022-12\"]"));
    }

    /**
     * A past month counts in full against the other month in full (ANA-4).
     *
     * @throws Exception if a request fails
     */
    @Test
    void ana4APastMonthIsComparedInFull() throws Exception {
        insert(userId, "2025-09-30", "DINING", "10", "10", "0", null);
        insert(userId, "2025-08-31", "DINING", "20", "20", "0", null);

        JsonNode view = comparison("month=2025-09").get("myExpenses");

        assertThat(view.get("total").asString()).isEqualTo("10.00");
        assertThat(view.get("withTotal").asString()).isEqualTo("20.00");
    }

    /**
     * For January 1900, the first month that can be asked for, there is no earlier data (ANA-5).
     *
     * @throws Exception if a request fails
     */
    @Test
    void ana5TheFirstMonthHasNoEarlierData() throws Exception {
        insert(userId, "1900-01-01", "DINING", "10", "10", "0", null);

        JsonNode comparison = comparison("month=1900-01");

        assertThat(comparison.get("with").asString()).isEqualTo("1899-12");
        assertThat(comparison.get("hasEarlierData").asBoolean()).isFalse();
        assertThat(comparison.get("myExpenses").get("total").asString()).isEqualTo("10.00");
    }

    /**
     * A wrong month, a wrong other month and a parameter sent twice are refused with a fixed text.
     *
     * @param query the parameters
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "month=", "month=sentvalue", "month=2025-13", "month=2025-00", "month=2025-1", "month=2025-12-01",
        "month=%2B2025-12", "month=1899-12", "month=2026-01", "month=2025-11&month=2025-11", "with=",
        "with=sentvalue", "with=2025-12", "with=2025-10", "with=2026-01", "with=2026-12", "with=2024-11",
        "with=1899-12", "month=1900-01&with=1899-12", "with=2025-11&with=2025-11"
    })
    void ana3ABadMonthIsRefused(String query) throws Exception {
        JsonNode refusal = body(400, LocalHttp.get(port, COMPARISON + "?" + query, authorization));

        assertThat(refusal.get("code").asString()).isEqualTo("INVALID_REQUEST");
        assertThat(refusal.get("detail").asString()).doesNotContain("sentvalue", "2025");
    }

    /**
     * The comparison needs a session and the accepted privacy notice, and ignores parameters that it does
     * not know.
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1TheComparisonNeedsASessionAndTheNotice() throws Exception {
        assertThat(body(401, LocalHttp.get(port, COMPARISON)).get("code").asString()).isEqualTo("UNAUTHENTICATED");
        assertThat(body(403, LocalHttp.get(port, COMPARISON,
                "Bearer " + testData.createSession(testData.createUser()))).get("code").asString())
                .isEqualTo("NOTICE_REQUIRED");
        assertThat(comparison("period=WEEK&userId=x")).isEqualTo(comparison(""));
    }

    /**
     * Asks for the comparison of the test's user and checks that it is given.
     *
     * @param query the parameters without their {@code ?}, or an empty string
     * @return the answer's body
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private JsonNode comparison(String query) throws IOException, InterruptedException {
        return body(200, LocalHttp.get(port, COMPARISON + "?" + query, authorization));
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
