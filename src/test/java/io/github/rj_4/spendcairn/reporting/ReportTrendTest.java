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
import java.util.ArrayList;
import java.util.List;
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
 * The trend through the API (ANA-2, ANA-6). Today in India is 15 March 2024. Expenses are written
 * straight to the database.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReportTrendTest {

    private static final String TREND = "/api/v1/reports/trend";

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
     * Without a month, the current one is given up to today, with every day and every month of the year so
     * far, zeros included. Both views have their own amounts, and what is outside a period or of another user
     * counts nowhere (ANA-2, ANA-6, SEC-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void ana2Ana6TheCurrentMonthEndsTodayWithZerosAndBothViews() throws Exception {
        insert(userId, "2023-12-31", "DINING", "64", "64", "0", null);
        insert(userId, "2024-01-01", "DINING", "100", "100", "0", null);
        insert(userId, "2024-03-01", "DINING", "0.10", "0.10", "0", null);
        insert(userId, "2024-03-01", "TRAVEL", "0.20", "0.20", "0", null);
        // All of it comes back, so it is only in "Total paid".
        insert(userId, "2024-03-15", "SHOPPING", "300", "300", "300", "PENDING");
        insert(userId, "2024-03-16", "SHOPPING", "32", "32", "0", null);
        insert(testData.createUser(), "2024-03-02", "TRAVEL", "999", "999", "0", null);

        JsonNode trend = trend("");

        assertThat(trend.get("month").asString()).isEqualTo("2024-03");
        assertThat(trend.get("from").asString()).isEqualTo("2024-03-01");
        assertThat(trend.get("to").asString()).isEqualTo("2024-03-15");
        assertThat(trend.get("days")).hasSize(15);
        assertThat(trend.get("days").get(0)).isEqualTo(objectMapper.readTree(
                "{\"date\": \"2024-03-01\", \"myExpenseAmount\": \"0.30\", \"totalPaidAmount\": \"0.30\"}"));
        assertThat(trend.get("days").get(1)).isEqualTo(objectMapper.readTree(
                "{\"date\": \"2024-03-02\", \"myExpenseAmount\": \"0.00\", \"totalPaidAmount\": \"0.00\"}"));
        assertThat(trend.get("days").get(14)).isEqualTo(objectMapper.readTree(
                "{\"date\": \"2024-03-15\", \"myExpenseAmount\": \"0.00\", \"totalPaidAmount\": \"300.00\"}"));
        assertThat(trend.get("dayTotals")).isEqualTo(amounts("0.30", "300.30"));
        assertThat(trend.get("months")).isEqualTo(objectMapper.readTree("""
                [{"month": "2024-01", "myExpenseAmount": "100.00", "totalPaidAmount": "100.00"},
                 {"month": "2024-02", "myExpenseAmount": "0.00", "totalPaidAmount": "0.00"},
                 {"month": "2024-03", "myExpenseAmount": "0.30", "totalPaidAmount": "300.30"}]
                """));
        assertThat(trend.get("yearTotals")).isEqualTo(amounts("100.30", "400.30"));
        assertThat(trend("month=2024-03")).isEqualTo(trend);
    }

    /**
     * A past month has all its days, and February has 29 of them in a leap year and 28 otherwise, also in
     * 1900, which is none. A past year has its 12 months, and the current one stops at the current month
     * (ANA-2).
     *
     * @param month  the chosen month
     * @param days   how many days it gives
     * @param months how many months its year gives
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource({
        "2024-02, 29, 3",
        "2024-01, 31, 3",
        "2023-02, 28, 12",
        "2000-02, 29, 12",
        "1900-02, 28, 12",
        "1900-01, 31, 12",
        "2023-12, 31, 12"
    })
    void ana2APastMonthHasAllItsDays(String month, int days, int months) throws Exception {
        JsonNode trend = trend("month=" + month);

        List<String> expected = new ArrayList<>();
        for (int day = 1; day <= days; day++) {
            expected.add(month + "-" + (day < 10 ? "0" : "") + day);
        }
        assertThat(trend.get("days").valueStream().map(day -> day.get("date").asString()))
                .containsExactlyElementsOf(expected);
        assertThat(trend.get("to").asString()).isEqualTo(expected.getLast());
        assertThat(trend.get("months")).hasSize(months);
        assertThat(trend.get("dayTotals")).isEqualTo(amounts("0.00", "0.00"));
        assertThat(trend.get("yearTotals")).isEqualTo(amounts("0.00", "0.00"));
    }

    /**
     * A past year counts from its first to its last day, and no day of the years around it, also after the
     * chosen month (ANA-2, MON-7).
     *
     * @throws Exception if a request fails
     */
    @Test
    void ana2APastYearHasItsWholeTotal() throws Exception {
        insert(userId, "2022-12-31", "DINING", "64", "64", "0", null);
        insert(userId, "2023-01-01", "DINING", "1", "1", "0", null);
        insert(userId, "2023-02-28", "DINING", "2", "2", "0", null);
        insert(userId, "2023-12-31", "DINING", "4", "4", "0", null);
        insert(userId, "2024-01-01", "DINING", "32", "32", "0", null);

        JsonNode trend = trend("month=2023-02");

        assertThat(trend.get("dayTotals")).isEqualTo(amounts("2.00", "2.00"));
        assertThat(trend.get("yearTotals")).isEqualTo(amounts("7.00", "7.00"));
        assertThat(trend.get("months").get(11).get("totalPaidAmount").asString()).isEqualTo("4.00");
    }

    /**
     * A month that is no month, is before 1900-01 or after the current one, or is sent twice is refused
     * with a fixed text (ANA-2).
     *
     * @param query the parameters
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "month=", "month=sentvalue", "month=2024-13", "month=2024-00", "month=2024-3", "month=2024-03-01",
        "month=2024-04", "month=2025-01", "month=1899-12", "month=-2024-01", "month=%00",
        "month=2024-01&month=2024-01"
    })
    void ana2ABadMonthIsRefused(String query) throws Exception {
        JsonNode refusal = body(400, LocalHttp.get(port, TREND + "?" + query, authorization));

        assertThat(refusal.get("code").asString()).isEqualTo("INVALID_REQUEST");
        assertThat(refusal.get("detail").asString()).doesNotContain("sentvalue", "2024");
    }

    /**
     * The trend needs a session and the accepted privacy notice.
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1TheTrendNeedsASessionAndTheNotice() throws Exception {
        assertThat(body(401, LocalHttp.get(port, TREND)).get("code").asString()).isEqualTo("UNAUTHENTICATED");
        assertThat(body(403, LocalHttp.get(port, TREND,
                "Bearer " + testData.createSession(testData.createUser()))).get("code").asString())
                .isEqualTo("NOTICE_REQUIRED");
    }

    /**
     * Asks for the trend of the test's user and checks that it is given.
     *
     * @param query the parameters without their {@code ?}, or an empty string
     * @return the answer's body
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private JsonNode trend(String query) throws IOException, InterruptedException {
        return body(200, LocalHttp.get(port, TREND + "?" + query, authorization));
    }

    /**
     * Writes a total of both views as the API does.
     *
     * @param myExpense the amount of "My expenses"
     * @param totalPaid the amount of "Total paid"
     * @return the total
     *
     * Throws no exceptions.
     */
    private JsonNode amounts(String myExpense, String totalPaid) {
        return objectMapper.readTree(
                "{\"myExpenseAmount\": \"" + myExpense + "\", \"totalPaidAmount\": \"" + totalPaid + "\"}");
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
