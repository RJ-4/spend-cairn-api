package io.github.rj_4.spendcairn.reporting;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.LocalHttp;
import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.auth.MovableClock;
import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.expense.enums.Category;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.convention.TestBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The home summary through the API (MON-10, HOME-1 to HOME-4, HOME-6). Today in India is Friday 15
 * March 2024, a leap year, unless a test moves the clock. It is in the past, so that the sessions that
 * {@link TestData} creates now have not ended. Expenses are written straight to the database.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReportSummaryTest {

    private static final String SUMMARY = "/api/v1/reports/summary";
    private static final String EXPENSES = "/api/v1/expenses";

    /** Midnight in India at the start of 15 March 2024, which in UTC is still the 14th. */
    private static final Instant NOW = Instant.parse("2024-03-14T18:30:00Z");

    /** Where the random expenses start from, so that a failure can be repeated. */
    private static final long SEED = 147L;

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
     * @return a clock that stands still until a test moves it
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
        moveTo(NOW);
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
     * For random expenses, the home summary and the list both give what a simple calculation here gives:
     * the totals and each category, in the views "My expenses" and "Total paid", for every period and for
     * earlier weeks, months and years. The list of a category is what a tap on its widget opens (HOME-5).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon10Home1Home4HomeAndListMatchASimpleCalculationForEveryPeriod() throws Exception {
        List<Case> cases = List.of(
                current("", "2024-03-01", "2024-03-15"),
                current("period=CURRENT_MONTH", "2024-03-01", "2024-03-15"),
                new Case("period=CURRENT_MONTH&back=0", "period=CURRENT_MONTH", "2024-03-01", "2024-03-15"),
                earlier("back=1", "2024-02-01", "2024-02-29"),
                earlier("period=CURRENT_MONTH&back=3", "2023-12-01", "2023-12-31"),
                earlier("period=CURRENT_MONTH&back=14", "2023-01-01", "2023-01-31"),
                current("period=WEEK", "2024-03-11", "2024-03-17"),
                new Case("period=WEEK&back=0", "period=WEEK", "2024-03-11", "2024-03-17"),
                earlier("period=WEEK&back=1", "2024-03-04", "2024-03-10"),
                earlier("period=WEEK&back=2", "2024-02-26", "2024-03-03"),
                earlier("period=WEEK&back=11", "2023-12-25", "2023-12-31"),
                current("period=CURRENT_YEAR", "2024-01-01", "2024-03-15"),
                new Case("period=CURRENT_YEAR&back=0", "period=CURRENT_YEAR", "2024-01-01", "2024-03-15"),
                earlier("period=CURRENT_YEAR&back=1", "2023-01-01", "2023-12-31"),
                earlier("period=CURRENT_YEAR&back=2", "2022-01-01", "2022-12-31"),
                current("period=PREVIOUS_MONTH", "2024-02-01", "2024-02-29"),
                current("period=LAST_YEAR", "2023-01-01", "2023-12-31"),
                current("period=CUSTOM&from=2024-01-31&to=2024-03-01", "2024-01-31", "2024-03-01"),
                current("period=CUSTOM&from=2024-02-29&to=2024-02-29", "2024-02-29", "2024-02-29"),
                // Long before the first expense.
                earlier("period=CURRENT_YEAR&back=30", "1994-01-01", "1994-12-31"));

        Random random = new Random(SEED);
        List<Row> rows = new ArrayList<>();
        LocalDate first = LocalDate.of(2022, 1, 1);
        int days = (int) (LocalDate.of(2024, 4, 1).toEpochDay() - first.toEpochDay());
        for (int number = 0; number < 900; number++) {
            rows.add(randomRow(random, first.plusDays(random.nextInt(days))));
        }
        // One on the first and last day of each period, and one on the days around it.
        for (Case period : cases) {
            if (period.from().getYear() >= 2022) {
                for (LocalDate date : List.of(period.from().minusDays(1), period.from(), period.to(),
                        period.to().plusDays(1))) {
                    rows.add(randomRow(random, date));
                }
            }
        }
        insert(userId, rows);
        // Another user's expenses on the same days, which count nowhere.
        insert(testData.createUser(), rows.subList(0, 200));

        for (Case period : cases) {
            // Every request counts towards 100 in a minute.
            ((MovableClock) clock).move(Duration.ofSeconds(61));
            String at = "seed " + SEED + ", " + period.query();
            List<Row> inPeriod = rows.stream()
                    .filter(row -> !row.date().isBefore(period.from()) && !row.date().isAfter(period.to()))
                    .toList();
            assertThat(inPeriod.isEmpty()).as(at).isEqualTo(period.from().getYear() < 2022);

            assertThat(summary(period.query())).as(at).isEqualTo(expectedSummary(period, inPeriod));

            JsonNode list = body(200, LocalHttp.get(port, EXPENSES + "?" + period.listQuery(), authorization));
            assertThat(list.get("from").asString()).as(at).isEqualTo(period.from().toString());
            assertThat(list.get("to").asString()).as(at).isEqualTo(period.to().toString());
            assertThat(list.get("totals")).as(at).isEqualTo(objectMapper.valueToTree(totals(inPeriod)));
            for (Category category : Category.values()) {
                JsonNode filtered = body(200, LocalHttp.get(port,
                        EXPENSES + "?" + period.listQuery() + "&category=" + category, authorization));
                assertThat(filtered.get("totals")).as(at + " " + category).isEqualTo(objectMapper.valueToTree(
                        totals(inPeriod.stream().filter(row -> row.category().equals(category.name())).toList())));
            }
        }
    }

    /**
     * All time takes an expense on the earliest day an expense can have and one of today, and Home, the
     * list and a tap on a category give the same totals (LIST-1, HOME-1).
     *
     * @throws Exception if a request fails
     */
    @Test
    void list1Home1AllTimeHasTheFirstPossibleDayAndToday() throws Exception {
        insert(userId, List.of(
                row("1900-01-01", "TRAVEL", "200", "200", "50", "PENDING"),
                row("2024-03-15", "DINING", "100.50", "100.50", "0", null)));
        insert(testData.createUser(), List.of(row("2024-03-15", "DINING", "999", "999", "0", null)));

        String totals = """
                {"myExpenseAmount": "250.50", "totalPaidAmount": "300.50", "pendingBackAmount": "50.00"}""";

        assertThat(summary("period=ALL_TIME")).isEqualTo(objectMapper.readTree("""
                {"from": "1900-01-01", "to": "2024-03-15", "hasExpenses": true, "totals": %s,
                 "myExpenseCategories": [{"category": "TRAVEL", "amount": "150.00"},
                                         {"category": "DINING", "amount": "100.50"}],
                 "totalPaidCategories": [{"category": "TRAVEL", "amount": "200.00"},
                                         {"category": "DINING", "amount": "100.50"}]}
                """.formatted(totals)));

        JsonNode list = body(200, LocalHttp.get(port, EXPENSES + "?period=ALL_TIME", authorization));
        assertThat(list.get("from").asString()).isEqualTo("1900-01-01");
        assertThat(list.get("to").asString()).isEqualTo("2024-03-15");
        assertThat(list.get("totals")).isEqualTo(objectMapper.readTree(totals));
        assertThat(list.get("expenses").size()).isEqualTo(2);

        JsonNode travel = body(200,
                LocalHttp.get(port, EXPENSES + "?period=ALL_TIME&category=TRAVEL", authorization));
        assertThat(travel.get("totals").get("myExpenseAmount").asString()).isEqualTo("150.00");
        assertThat(travel.get("expenses").size()).isEqualTo(1);
    }

    /**
     * The categories of each view come largest first, equal amounts by their code from A to Z, and one
     * with an amount of 0 is left out: a gift card that cost nothing in both views, and a cost that all
     * comes back in "My expenses" only (HOME-3, HOME-4).
     *
     * @throws Exception if a request fails
     */
    @Test
    void home3Home4CategoriesAreLargestFirstAndZeroOnesHidden() throws Exception {
        insert(userId, List.of(
                row("2024-03-05", "TRAVEL", "300", "300", "0", null),
                row("2024-03-05", "HEALTH", "100.50", "100.50", "0", null),
                row("2024-03-06", "DINING", "100.50", "100.50", "0", null),
                row("2024-03-07", "BILLS_RECHARGES", "100.50", "100.50", "0", null),
                row("2024-03-07", "OTHER_HOUSEHOLD", "2000", "2000", "2000", "PENDING"),
                row("2024-03-07", "SHOPPING", "600", "0", "0", null)));

        assertThat(summary("")).isEqualTo(objectMapper.readTree("""
                {"from": "2024-03-01", "to": "2024-03-15", "hasExpenses": true,
                 "totals": {"myExpenseAmount": "601.50", "totalPaidAmount": "2601.50",
                            "pendingBackAmount": "2000.00"},
                 "myExpenseCategories": [{"category": "TRAVEL", "amount": "300.00"},
                                         {"category": "BILLS_RECHARGES", "amount": "100.50"},
                                         {"category": "DINING", "amount": "100.50"},
                                         {"category": "HEALTH", "amount": "100.50"}],
                 "totalPaidCategories": [{"category": "OTHER_HOUSEHOLD", "amount": "2000.00"},
                                         {"category": "TRAVEL", "amount": "300.00"},
                                         {"category": "BILLS_RECHARGES", "amount": "100.50"},
                                         {"category": "DINING", "amount": "100.50"},
                                         {"category": "HEALTH", "amount": "100.50"}]}
                """));
    }

    /**
     * A period without an expense says so, and one whose only expense cost nothing does not, although
     * every amount is 0 (HOME-6).
     *
     * @throws Exception if a request fails
     */
    @Test
    void home6OnlyAPeriodWithoutExpensesHasNone() throws Exception {
        String zeros = """
                "totals": {"myExpenseAmount": "0.00", "totalPaidAmount": "0.00", "pendingBackAmount": "0.00"},
                "myExpenseCategories": [], "totalPaidCategories": []}
                """;
        assertThat(summary("")).isEqualTo(objectMapper.readTree(
                "{\"from\": \"2024-03-01\", \"to\": \"2024-03-15\", \"hasExpenses\": false, " + zeros));

        insert(userId, List.of(row("2024-03-05", "SHOPPING", "600", "0", "0", null)));

        assertThat(summary("")).isEqualTo(objectMapper.readTree(
                "{\"from\": \"2024-03-01\", \"to\": \"2024-03-15\", \"hasExpenses\": true, " + zeros));
    }

    /**
     * A period far back is answered without expenses, and parameters that the endpoint does not know are
     * ignored.
     *
     * @throws Exception if a request fails
     */
    @Test
    void home1FarBackPeriodsAndUnknownParametersAreTaken() throws Exception {
        insert(userId, List.of(row("2024-03-05", "DINING", "100", "100", "0", null)));

        for (String query : List.of("period=WEEK&back=9999", "period=CURRENT_MONTH&back=9999",
                "period=CURRENT_YEAR&back=2024")) {
            assertThat(summary(query).get("hasExpenses").asBoolean()).as(query).isFalse();
        }
        assertThat(summary("category=HEALTH&cursor=x&back.x=1")).isEqualTo(summary(""));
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
        "period=CUSTOM", "period=CUSTOM&from=2024-01-02&to=2024-01-01",
        "period=CUSTOM&from=2024-01-01&to=2024-01-31&to=2024-01-31",
        "back=", "back", "back=-1", "back=%2B1", "back=1.0", "back=sentvalue", "back=10000", "back=%D9%A1",
        "back=1&back=1", "back=1,1", "period=PREVIOUS_MONTH&back=0", "period=LAST_YEAR&back=1",
        "period=PREVIOUS_MONTH&back=1", "period=CUSTOM&from=2024-01-01&to=2024-01-31&back=0",
        "period=CURRENT_YEAR&back=2025", "period=CURRENT_YEAR&back=9999"
    })
    void home1ABadParameterIsRefused(String query) throws Exception {
        JsonNode refusal = body(400, LocalHttp.get(port, SUMMARY + "?" + query, authorization));

        assertThat(refusal.get("code").asString()).isEqualTo("INVALID_REQUEST");
        assertThat(refusal.get("detail").asString()).doesNotContain("sentvalue", "2024", "9999");
    }

    /**
     * The home summary needs a session and the accepted privacy notice.
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1TheHomeSummaryNeedsASessionAndTheNotice() throws Exception {
        assertThat(body(401, LocalHttp.get(port, SUMMARY)).get("code").asString()).isEqualTo("UNAUTHENTICATED");
        assertThat(body(403, LocalHttp.get(port, SUMMARY,
                "Bearer " + testData.createSession(testData.createUser()))).get("code").asString())
                .isEqualTo("NOTICE_REQUIRED");
    }

    /**
     * Sets the time of the application.
     *
     * @param time the time
     *
     * Throws no exceptions.
     */
    private void moveTo(Instant time) {
        ((MovableClock) clock).moveTo(time);
    }

    /**
     * Asks for the home summary of the test's user and checks that it is given.
     *
     * @param query the parameters without their {@code ?}, or an empty string
     * @return the answer's body
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private JsonNode summary(String query) throws IOException, InterruptedException {
        return body(200, LocalHttp.get(port, SUMMARY + "?" + query, authorization));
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
     * Works out what the home summary of a period must be, from its expenses alone.
     *
     * @param period the period
     * @param rows   the user's expenses in it
     * @return the whole answer
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    private JsonNode expectedSummary(Case period, List<Row> rows) {
        return objectMapper.valueToTree(Map.of(
                "from", period.from().toString(),
                "to", period.to().toString(),
                "hasExpenses", !rows.isEmpty(),
                "totals", totals(rows),
                "myExpenseCategories", categories(rows, Row::myExpense),
                "totalPaidCategories", categories(rows, Row::paid)));
    }

    /**
     * Works out the totals of a set of expenses.
     *
     * @param rows the expenses
     * @return the three totals by their names in the API
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    private static Map<String, String> totals(List<Row> rows) {
        BigDecimal myExpense = BigDecimal.ZERO;
        BigDecimal paid = BigDecimal.ZERO;
        BigDecimal pendingBack = BigDecimal.ZERO;
        for (Row row : rows) {
            myExpense = myExpense.add(row.myExpense());
            paid = paid.add(row.paid());
            pendingBack = pendingBack.add(row.pendingBack());
        }
        return Map.of("myExpenseAmount", text(myExpense), "totalPaidAmount", text(paid),
                "pendingBackAmount", text(pendingBack));
    }

    /**
     * Works out the category list of one view.
     *
     * @param rows   the expenses
     * @param amount which amount of an expense the view shows
     * @return each category with its sum, largest first, equal ones from A to Z, without sums of 0
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    private static List<Map<String, String>> categories(List<Row> rows, Function<Row, BigDecimal> amount) {
        // A tree map gives the codes from A to Z, and the sort below keeps that order of equal sums.
        Map<String, BigDecimal> sums = new TreeMap<>();
        for (Row row : rows) {
            sums.merge(row.category(), amount.apply(row), BigDecimal::add);
        }
        return sums.entrySet().stream()
                .filter(sum -> sum.getValue().compareTo(BigDecimal.ZERO) != 0)
                .sorted((one, other) -> other.getValue().compareTo(one.getValue()))
                .map(sum -> Map.of("category", sum.getKey(), "amount", text(sum.getValue())))
                .toList();
    }

    /**
     * Writes an amount as the API does.
     *
     * @param amount the amount
     * @return the text with 2 decimals
     * @throws ArithmeticException if the amount has more than 2 decimals
     */
    private static String text(BigDecimal amount) {
        return amount.setScale(2).toPlainString();
    }

    /**
     * Makes an expense with random amounts, category and repayment status, among them gift cards that
     * cost nothing, costs that all come back, and now and then an amount in crores.
     *
     * @param random the source of chance
     * @param date   the expense date
     * @return the expense
     *
     * Throws no exceptions.
     */
    private static Row randomRow(Random random, LocalDate date) {
        String category = Category.values()[random.nextInt(Category.values().length)].name();
        long bill = 1 + random.nextLong(random.nextInt(20) == 0 ? 10_000_000_000L : 500_000);
        long paid = switch (random.nextInt(10)) {
            case 0 -> 0;
            case 1, 2 -> random.nextLong(bill + 1);
            default -> bill;
        };
        long expectedBack = switch (random.nextInt(10)) {
            case 0, 1 -> paid;
            case 2, 3, 4 -> random.nextLong(paid + 1);
            default -> 0;
        };
        String status = expectedBack == 0 ? null
                : List.of("PENDING", "RECEIVED", "NOT_COMING_BACK").get(random.nextInt(3));
        return new Row(date, category, BigDecimal.valueOf(bill, 2), BigDecimal.valueOf(paid, 2),
                BigDecimal.valueOf(expectedBack, 2), status);
    }

    /**
     * Makes an expense with the given values.
     *
     * @param date         the expense date
     * @param category     the code of the category
     * @param bill         the amount of the bill
     * @param paid         the amount paid
     * @param expectedBack the amount expected back
     * @param status       the code of the repayment status, or null
     * @return the expense
     * @throws java.time.format.DateTimeParseException if the text is no date
     * @throws NumberFormatException                   if an amount is no number
     */
    private static Row row(String date, String category, String bill, String paid, String expectedBack,
            String status) {
        return new Row(LocalDate.parse(date), category, new BigDecimal(bill), new BigDecimal(paid),
                new BigDecimal(expectedBack), status);
    }

    /**
     * Adds expenses straight to the database.
     *
     * @param user the user who owns them
     * @param rows the expenses
     * @throws org.springframework.dao.DataAccessException if the database refuses a row
     */
    private void insert(UUID user, List<Row> rows) {
        userTransaction.execute(user, () -> {
            for (Row row : rows) {
                jdbcTemplate.update("""
                        INSERT INTO expense (id, user_id, expense_date, description, payment_mode, bill_amount,
                                             paid_amount, expected_back_amount, repayment_status, category,
                                             category_source)
                        VALUES (?, ?, ?, 'Test expense', 'UPI', ?, ?, ?, ?, ?, 'USER')
                        """, UUID.randomUUID(), user, row.date(), row.bill(), row.paid(), row.expectedBack(),
                        row.status(), row.category());
            }
            return null;
        });
    }

    /**
     * Makes a case whose list takes the same parameters as the summary.
     *
     * @param query the parameters
     * @param from  the first day of the period
     * @param to    its last day
     * @return the case
     * @throws java.time.format.DateTimeParseException if a text is no date
     */
    private static Case current(String query, String from, String to) {
        return new Case(query, query, from, to);
    }

    /**
     * Makes a case of an earlier week, month or year. The list cannot move back, so it takes the days.
     *
     * @param query the parameters of the summary
     * @param from  the first day of the period
     * @param to    its last day
     * @return the case
     * @throws java.time.format.DateTimeParseException if a text is no date
     */
    private static Case earlier(String query, String from, String to) {
        return new Case(query, "period=CUSTOM&from=" + from + "&to=" + to, from, to);
    }

    /**
     * A period to check.
     *
     * @param query     the parameters of the summary
     * @param listQuery the parameters that give the list the same days
     * @param from      the first day
     * @param to        the last day
     */
    private record Case(String query, String listQuery, LocalDate from, LocalDate to) {

        /**
         * Makes a case from days written as text.
         *
         * @param query     the parameters of the summary
         * @param listQuery the parameters of the list
         * @param from      the first day
         * @param to        the last day
         * @throws java.time.format.DateTimeParseException if a text is no date
         */
        Case(String query, String listQuery, String from, String to) {
            this(query, listQuery, LocalDate.parse(from), LocalDate.parse(to));
        }
    }

    /**
     * An expense, with what the calculation of this test says it adds (MON-5, MON-6).
     *
     * @param date         the expense date
     * @param category     the code of the category
     * @param bill         the amount of the bill
     * @param paid         the amount paid
     * @param expectedBack the amount expected back
     * @param status       the code of the repayment status, or null
     */
    private record Row(LocalDate date, String category, BigDecimal bill, BigDecimal paid, BigDecimal expectedBack,
            String status) {

        /**
         * Works out the user's own expense.
         *
         * @return the amount paid, less what is expected back unless that is not coming back
         *
         * Throws no exceptions.
         */
        BigDecimal myExpense() {
            return "NOT_COMING_BACK".equals(status) ? paid : paid.subtract(expectedBack);
        }

        /**
         * Works out what is still to come back.
         *
         * @return the amount expected back while it is pending, otherwise 0
         *
         * Throws no exceptions.
         */
        BigDecimal pendingBack() {
            return "PENDING".equals(status) ? expectedBack : BigDecimal.ZERO;
        }
    }
}
