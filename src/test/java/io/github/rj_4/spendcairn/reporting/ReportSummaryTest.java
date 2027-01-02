package io.github.rj_4.spendcairn.reporting;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.LocalHttp;
import io.github.rj_4.spendcairn.TestData;
import io.github.rj_4.spendcairn.auth.MovableClock;
import io.github.rj_4.spendcairn.common.UserTransaction;
import io.github.rj_4.spendcairn.expense.enums.Category;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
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
 * The home summary through the API (HOME-1 to HOME-4, HOME-6), and that every report gives the same totals
 * (MON-10): for random expenses, home, the list, the breakdown, the trend and the comparison must each give
 * what the simple calculation of this class gives. Today in India is Friday 15 March 2024, a leap year,
 * unless a test moves the clock. It is in the past, so that the sessions that {@link TestData} creates now
 * have not ended. Expenses are written straight to the database.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReportSummaryTest {

    private static final String SUMMARY = "/api/v1/reports/summary";
    private static final String EXPENSES = "/api/v1/expenses";
    private static final String BREAKDOWN = "/api/v1/reports/breakdown";
    private static final String TREND = "/api/v1/reports/trend";
    private static final String COMPARISON = "/api/v1/reports/comparison";
    private static final String COLLECTIONS = "/api/v1/collections";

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
        List<Row> rows = randomRows(random);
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
            nextMinute();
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
     * For random expenses, the breakdown of each period gives the totals, categories and percentages of the
     * simple calculation, in both views, and home and the list give the same for those days (ANA-1, ANA-6).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon10Ana1Ana6BreakdownMatchesASimpleCalculationAndAgreesWithHomeAndList() throws Exception {
        List<Case> cases = List.of(
                current("", "2024-03-01", "2024-03-15"),
                current("period=CURRENT_MONTH", "2024-03-01", "2024-03-15"),
                current("period=PREVIOUS_MONTH", "2024-02-01", "2024-02-29"),
                current("period=CURRENT_YEAR", "2024-01-01", "2024-03-15"),
                current("period=LAST_YEAR", "2023-01-01", "2023-12-31"),
                current("period=ALL_TIME", "1900-01-01", "2024-03-15"),
                current("period=CUSTOM&from=2022-06-01&to=2022-06-30", "2022-06-01", "2022-06-30"),
                current("period=CUSTOM&from=2024-01-31&to=2024-03-01", "2024-01-31", "2024-03-01"),
                current("period=CUSTOM&from=2024-02-29&to=2024-02-29", "2024-02-29", "2024-02-29"),
                // Before the first expense.
                current("period=CUSTOM&from=2019-01-01&to=2019-12-31", "2019-01-01", "2019-12-31"));
        List<Row> rows = insertRandomExpenses();

        for (Case period : cases) {
            nextMinute();
            String at = "seed " + SEED + ", " + period.query();
            List<Row> inPeriod = between(rows, period.from(), period.to());

            assertThat(report(BREAKDOWN, period.query())).as(at).isEqualTo(tree(Map.of(
                    "from", period.from().toString(),
                    "to", period.to().toString(),
                    "hasExpenses", !inPeriod.isEmpty(),
                    "myExpenses", breakdownView(inPeriod, Row::myExpense),
                    "totalPaid", breakdownView(inPeriod, Row::paid))));
            assertThat(summary(period.query())).as(at).isEqualTo(expectedSummary(period, inPeriod));
            assertThat(report(EXPENSES, period.listQuery()).get("totals")).as(at).isEqualTo(tree(totals(inPeriod)));
        }
    }

    /**
     * For random expenses, the trend of past months and of the current one gives the amounts of the simple
     * calculation for every day and month, in both views, and the list gives the same totals for the month
     * and for the year (ANA-2, ANA-6). Expenses dated after today count in neither.
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon10Ana2Ana6TrendMatchesASimpleCalculationAndAgreesWithTheList() throws Exception {
        LocalDate today = LocalDate.of(2024, 3, 15);
        List<Row> rows = insertRandomExpenses();

        for (String text : List.of("", "2024-03", "2024-02", "2024-01", "2023-12", "2023-02", "2022-01",
                "2021-06")) {
            nextMinute();
            String at = "seed " + SEED + ", month " + text;
            YearMonth month = text.isEmpty() ? YearMonth.from(today) : YearMonth.parse(text);
            LocalDate from = month.atDay(1);
            LocalDate to = earlierOf(month.atEndOfMonth(), today);
            LocalDate yearFrom = LocalDate.of(month.getYear(), 1, 1);
            LocalDate yearTo = earlierOf(LocalDate.of(month.getYear(), 12, 31), today);

            List<Map<String, String>> days = new ArrayList<>();
            for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
                days.add(viewAmounts("date", date.toString(), between(rows, date, date)));
            }
            List<Map<String, String>> months = new ArrayList<>();
            for (YearMonth each = YearMonth.from(yearFrom); !each.isAfter(YearMonth.from(yearTo));
                    each = each.plusMonths(1)) {
                months.add(viewAmounts("month", each.toString(),
                        between(rows, each.atDay(1), earlierOf(each.atEndOfMonth(), today))));
            }
            List<Row> inMonth = between(rows, from, to);
            List<Row> inYear = between(rows, yearFrom, yearTo);

            assertThat(report(TREND, text.isEmpty() ? "" : "month=" + text)).as(at).isEqualTo(tree(Map.of(
                    "month", month.toString(),
                    "from", from.toString(),
                    "to", to.toString(),
                    "days", days,
                    "dayTotals", viewAmounts(null, null, inMonth),
                    "months", months,
                    "yearTotals", viewAmounts(null, null, inYear))));
            assertThat(listTotals(from, to)).as(at).isEqualTo(tree(totals(inMonth)));
            assertThat(listTotals(yearFrom, yearTo)).as(at).isEqualTo(tree(totals(inYear)));
        }
    }

    /**
     * For random expenses, the comparison of past months and of the current one gives the totals, changes,
     * percentages and categories of the simple calculation, in both views, and the list gives the same
     * totals for the days of both months. Today is first 15 March, then 31 March, when February is shorter
     * (ANA-3 to ANA-6).
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon10Ana3Ana4Ana6ComparisonMatchesASimpleCalculationAndAgreesWithTheList() throws Exception {
        List<Row> rows = insertRandomExpenses();

        checkComparisons(rows, List.of(
                compared("", "2024-03-01", "2024-03-15", "2024-02-01", "2024-02-15"),
                compared("month=2024-03&with=2023-03", "2024-03-01", "2024-03-15", "2023-03-01", "2023-03-15"),
                compared("month=2024-03&with=2020-03", "2024-03-01", "2024-03-15", "2020-03-01", "2020-03-15"),
                compared("month=2024-02", "2024-02-01", "2024-02-29", "2024-01-01", "2024-01-31"),
                compared("month=2024-02&with=2023-02", "2024-02-01", "2024-02-29", "2023-02-01", "2023-02-28"),
                compared("month=2024-01", "2024-01-01", "2024-01-31", "2023-12-01", "2023-12-31"),
                compared("month=2023-04", "2023-04-01", "2023-04-30", "2023-03-01", "2023-03-31"),
                compared("month=2023-02&with=2022-02", "2023-02-01", "2023-02-28", "2022-02-01", "2022-02-28"),
                // No expense in December 2021.
                compared("month=2022-01", "2022-01-01", "2022-01-31", "2021-12-01", "2021-12-31")));

        moveTo(Instant.parse("2024-03-30T18:30:00Z"));
        checkComparisons(rows, List.of(
                compared("", "2024-03-01", "2024-03-31", "2024-02-01", "2024-02-29"),
                compared("month=2024-03&with=2023-03", "2024-03-01", "2024-03-31", "2023-03-01", "2023-03-31"),
                compared("month=2024-03&with=2020-03", "2024-03-01", "2024-03-31", "2020-03-01", "2020-03-31")));
    }

    /**
     * The list of collections, each collection and the list of its expenses agree with a simple calculation
     * from random expenses, for every period and order (MON-10, COL-6, COL-8, COL-10). Another user's
     * collections of the same names count nowhere.
     *
     * @throws Exception if a request fails
     */
    @Test
    void mon10Col6Col8Col10CollectionsMatchASimpleCalculation() throws Exception {
        LocalDate today = LocalDate.of(2024, 3, 15);
        Random random = new Random(SEED);
        List<Row> rows = new ArrayList<>(randomRows(random).stream().filter(row -> !row.date().isAfter(today)).toList());
        for (String date : List.of("2022-01-01", "2023-12-31", "2024-01-01", "2024-01-31", "2024-03-01")) {
            rows.add(randomRow(random, LocalDate.parse(date)));
        }
        rows.add(row("2020-03-01", "DINING", "100", "100", "100", "PENDING"));
        // In order of creation. The last one stays empty, and the two before it hold the same expenses.
        List<Predicate<Row>> members = List.of(
                row -> random.nextInt(3) == 0,
                row -> row.date().getYear() == 2022 && random.nextInt(4) == 0,
                row -> row.date().getYear() <= 2023 && random.nextInt(9) == 0,
                row -> row.date().getYear() == 2020,
                row -> row.date().getMonthValue() == 2,
                row -> row.date().getMonthValue() == 2,
                row -> false);
        List<UUID> ids = new ArrayList<>();
        List<List<Row>> held = new ArrayList<>();
        UUID other = testData.createUser();
        insert(userId, rows.stream().filter(row -> row.date().getYear() == 2021).toList());
        for (int number = 0; number < members.size(); number++) {
            ids.add(testData.createCollection(userId, "Test collection " + number));
            held.add(new ArrayList<>());
            testData.createCollection(other, "Test collection " + number);
        }
        List<Row> others = rows.subList(0, 100);
        List<UUID> othersExpenses = insert(other, others);
        UUID othersCollection = testData.createCollection(other, "Another");
        othersExpenses.forEach(expense -> testData.putInCollection(other, othersCollection, expense));
        for (Row row : rows.stream().filter(row -> row.date().getYear() != 2021).toList()) {
            UUID expense = insert(userId, List.of(row)).getFirst();
            for (int number = 0; number < members.size(); number++) {
                if (members.get(number).test(row)) {
                    testData.putInCollection(userId, ids.get(number), expense);
                    held.get(number).add(row);
                }
            }
        }
        List<Integer> years = held.stream().flatMap(List::stream).map(row -> row.date().getYear()).distinct()
                .sorted(Comparator.reverseOrder()).toList();

        for (Case period : List.of(
                current("", "1900-01-01", "2024-03-15"),
                current("period=ALL_TIME", "1900-01-01", "2024-03-15"),
                current("period=CURRENT_YEAR", "2024-01-01", "2024-03-15"),
                current("period=CURRENT_YEAR&back=1", "2023-01-01", "2023-12-31"),
                current("period=CURRENT_YEAR&back=2", "2022-01-01", "2022-12-31"),
                current("period=CURRENT_YEAR&back=9", "2015-01-01", "2015-12-31"),
                current("period=CUSTOM&from=2024-01-31&to=2024-03-01", "2024-01-31", "2024-03-01"),
                current("period=CUSTOM&from=2020-03-01&to=2020-03-01", "2020-03-01", "2020-03-01"))) {
            for (String sort : List.of("NEWEST", "OLDEST", "AMOUNT_HIGH", "AMOUNT_LOW")) {
                nextMinute();
                String query = period.query() + "&sort=" + sort;

                assertThat(report(COLLECTIONS, query)).as("seed " + SEED + ", " + query)
                        .isEqualTo(expectedCollections(period, sort, ids, held, years));
            }
        }
        for (int number = 0; number < ids.size(); number++) {
            nextMinute();
            String at = "seed " + SEED + ", collection " + number;
            List<Row> in = held.get(number);
            Map<String, Object> expected = new HashMap<>();
            expected.put("id", ids.get(number).toString());
            expected.put("name", "Test collection " + number);
            expected.put("expenseCount", in.size());
            expected.put("firstDate", in.stream().map(Row::date).min(Comparator.naturalOrder())
                    .map(LocalDate::toString).orElse(null));
            expected.put("lastDate", in.stream().map(Row::date).max(Comparator.naturalOrder())
                    .map(LocalDate::toString).orElse(null));
            expected.put("totals", totals(in));
            expected.put("categories", categories(in, Row::myExpense));

            assertThat(report(COLLECTIONS + "/" + ids.get(number), "")).as(at)
                    .isEqualTo(objectMapper.readTree(objectMapper.writeValueAsString(expected)));
            assertThat(report(EXPENSES, "period=ALL_TIME&collection=" + ids.get(number)).get("totals")).as(at)
                    .isEqualTo(tree(totals(in)));
        }
    }

    /**
     * Calculates the list of collections in the simplest way.
     *
     * @param period the period
     * @param sort   the code of the order
     * @param ids    the collections, in order of creation
     * @param held   the expenses of each collection
     * @param years  the years of all of them, newest first
     * @return the answer that the list should give
     *
     * Throws no exceptions.
     */
    private JsonNode expectedCollections(Case period, String sort, List<UUID> ids, List<List<Row>> held,
            List<Integer> years) {
        boolean allTime = period.from().getYear() == 1900;
        Function<Integer, LocalDate> last = number ->
                held.get(number).stream().map(Row::date).max(Comparator.naturalOrder()).orElse(null);
        Function<Integer, BigDecimal> amount = number -> sum(held.get(number), Row::myExpense);
        List<Integer> listed = new ArrayList<>();
        for (int number = 0; number < ids.size(); number++) {
            if (allTime || !between(held.get(number), period.from(), period.to()).isEmpty()) {
                listed.add(number);
            }
        }
        listed.sort((one, two) -> {
            if (last.apply(one) == null || last.apply(two) == null) {
                int empty = Boolean.compare(last.apply(one) != null, last.apply(two) != null);
                return empty != 0 ? empty : Integer.compare(two, one);
            }
            int byOrder = switch (sort) {
                case "NEWEST" -> last.apply(two).compareTo(last.apply(one));
                case "OLDEST" -> last.apply(one).compareTo(last.apply(two));
                case "AMOUNT_HIGH" -> amount.apply(two).compareTo(amount.apply(one));
                default -> amount.apply(one).compareTo(amount.apply(two));
            };
            if (byOrder == 0 && sort.startsWith("AMOUNT")) {
                byOrder = last.apply(two).compareTo(last.apply(one));
            }
            return byOrder != 0 ? byOrder : Integer.compare(two, one);
        });

        boolean sectioned = allTime && !sort.startsWith("AMOUNT");
        List<Map<String, Object>> sections = new ArrayList<>();
        for (int number : listed) {
            Integer year = sectioned && last.apply(number) != null ? last.apply(number).getYear() : null;
            if (sections.isEmpty() || !java.util.Objects.equals(sections.getLast().get("year"), year)) {
                Map<String, Object> section = new HashMap<>();
                section.put("year", year);
                section.put("collections", new ArrayList<>());
                sections.add(section);
            }
            List<Row> in = held.get(number);
            List<Row> inPeriod = between(in, period.from(), period.to());
            Map<String, Object> row = new HashMap<>();
            row.put("id", ids.get(number).toString());
            row.put("name", "Test collection " + number);
            row.put("expenseCount", in.size());
            row.put("firstDate", in.stream().map(Row::date).min(Comparator.naturalOrder())
                    .map(LocalDate::toString).orElse(null));
            row.put("lastDate", in.isEmpty() ? null : last.apply(number).toString());
            row.put("myExpenseAmount", text(amount.apply(number)));
            row.put("periodMyExpenseAmount",
                    inPeriod.size() < in.size() ? text(sum(inPeriod, Row::myExpense)) : null);
            @SuppressWarnings("unchecked")
            List<Object> collections = (List<Object>) sections.getLast().get("collections");
            collections.add(row);
        }
        Map<String, Object> expected = new HashMap<>();
        expected.put("from", period.from().toString());
        expected.put("to", period.to().toString());
        expected.put("count", listed.size());
        expected.put("sectioned", sectioned);
        expected.put("expenseYears", years);
        expected.put("sections", sections);
        return objectMapper.readTree(objectMapper.writeValueAsString(expected));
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
     * @return the ID of each, in order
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
     * Makes 900 random expenses on random days from 2022 to March 2024.
     *
     * @param random the source of chance, which the caller may go on to use
     * @return the expenses, in a list that the caller may add to
     *
     * Throws no exceptions.
     */
    private static List<Row> randomRows(Random random) {
        List<Row> rows = new ArrayList<>();
        LocalDate first = LocalDate.of(2022, 1, 1);
        int days = (int) (LocalDate.of(2024, 4, 1).toEpochDay() - first.toEpochDay());
        for (int number = 0; number < 900; number++) {
            rows.add(randomRow(random, first.plusDays(random.nextInt(days))));
        }
        return rows;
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
     * @return the ID of each, in order
     * @throws org.springframework.dao.DataAccessException if the database refuses a row
     */
    private List<UUID> insert(UUID user, List<Row> rows) {
        return userTransaction.execute(user, () -> {
            List<UUID> ids = new ArrayList<>();
            for (Row row : rows) {
                ids.add(UUID.randomUUID());
                jdbcTemplate.update("""
                        INSERT INTO expense (id, user_id, expense_date, description, payment_mode, bill_amount,
                                             paid_amount, expected_back_amount, repayment_status, category,
                                             category_source)
                        VALUES (?, ?, ?, 'Test expense', 'UPI', ?, ?, ?, ?, ?, 'USER')
                        """, ids.getLast(), user, row.date(), row.bill(), row.paid(), row.expectedBack(),
                        row.status(), row.category());
            }
            return ids;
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
     * Gives the test's user random expenses from 2022 to March 2024, and a few of March 2020, so that March
     * has an earlier year with few categories, one of which is only in "Total paid". One is on each day at
     * the start and end of a month that the analysis tests cut at. Another user gets some of the same days,
     * which count nowhere.
     *
     * @return the expenses of the test's user
     * @throws org.springframework.dao.DataAccessException if a row cannot be written
     */
    private List<Row> insertRandomExpenses() {
        Random random = new Random(SEED);
        List<Row> rows = randomRows(random);
        for (String date : List.of("2022-01-01", "2023-02-28", "2023-03-01", "2023-12-31", "2024-01-01",
                "2024-02-15", "2024-02-16", "2024-02-29", "2024-03-01", "2024-03-15", "2024-03-16",
                "2024-03-31")) {
            rows.add(randomRow(random, LocalDate.parse(date)));
        }
        rows.add(row("2020-03-01", "DINING", "100", "100", "0", null));
        rows.add(row("2020-03-31", "TRAVEL", "200", "200", "200", "PENDING"));
        insert(userId, rows);
        insert(testData.createUser(), rows.subList(0, 200));
        return rows;
    }

    /**
     * Checks comparisons against the simple calculation, and the totals of their days against the list.
     *
     * @param rows  all expenses of the test's user
     * @param cases the comparisons, with the days that today's date gives them
     * @throws IOException          if a request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     * @throws AssertionError       if an answer is not the expected one
     */
    private void checkComparisons(List<Row> rows, List<Compared> cases) throws IOException, InterruptedException {
        for (Compared each : cases) {
            nextMinute();
            String at = "seed " + SEED + ", " + each.query() + " to " + each.to();
            YearMonth month = YearMonth.from(each.from());
            List<Row> inMonth = between(rows, each.from(), each.to());
            List<Row> earlier = between(rows, each.withFrom(), each.withTo());
            List<String> otherYears = rows.stream()
                    .map(row -> YearMonth.from(row.date()))
                    .filter(other -> other.getMonth() == month.getMonth() && other.isBefore(month))
                    .distinct()
                    .sorted(Comparator.reverseOrder())
                    .map(YearMonth::toString)
                    .toList();
            Map<String, Object> expected = new HashMap<>();
            expected.put("month", month.toString());
            expected.put("with", YearMonth.from(each.withFrom()).toString());
            expected.put("from", each.from().toString());
            expected.put("to", each.to().toString());
            expected.put("withFrom", each.withFrom().toString());
            expected.put("withTo", each.withTo().toString());
            expected.put("hasEarlierData", !earlier.isEmpty());
            expected.put("otherYears", otherYears);
            expected.put("myExpenses", comparisonView(inMonth, earlier, Row::myExpense));
            expected.put("totalPaid", comparisonView(inMonth, earlier, Row::paid));

            assertThat(report(COMPARISON, each.query())).as(at).isEqualTo(tree(expected));
            assertThat(listTotals(each.from(), each.to())).as(at).isEqualTo(tree(totals(inMonth)));
            assertThat(listTotals(each.withFrom(), each.withTo())).as(at).isEqualTo(tree(totals(earlier)));
        }
    }

    /**
     * Works out one view of the breakdown.
     *
     * @param rows   the expenses of the period
     * @param amount which amount of an expense the view shows
     * @return the total, and each category with its sum and its share of the total
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    private static Map<String, Object> breakdownView(List<Row> rows, Function<Row, BigDecimal> amount) {
        BigDecimal total = sum(rows, amount);
        List<Map<String, String>> categories = categories(rows, amount).stream()
                .map(category -> Map.of("category", category.get("category"), "amount", category.get("amount"),
                        "percentage", percentage(new BigDecimal(category.get("amount")), total)))
                .toList();
        return Map.of("total", text(total), "categories", categories);
    }

    /**
     * Works out one view of a comparison.
     *
     * @param rows    the expenses of the shown days
     * @param earlier those of the other days
     * @param amount  which amount of an expense the view shows
     * @return the totals with their change, and the same for each category that has an amount on a side:
     *         largest amount first, then largest earlier amount, then from A to Z
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    private static Map<String, Object> comparisonView(List<Row> rows, List<Row> earlier,
            Function<Row, BigDecimal> amount) {
        Set<String> codes = new TreeSet<>();
        rows.forEach(row -> codes.add(row.category()));
        earlier.forEach(row -> codes.add(row.category()));
        Function<String, BigDecimal> now = code -> sum(ofCategory(rows, code), amount);
        Function<String, BigDecimal> before = code -> sum(ofCategory(earlier, code), amount);
        List<Map<String, Object>> categories = codes.stream()
                .filter(code -> now.apply(code).signum() != 0 || before.apply(code).signum() != 0)
                // The sort keeps the order from A to Z of categories with equal amounts.
                .sorted((one, other) -> {
                    int byAmount = now.apply(other).compareTo(now.apply(one));
                    return byAmount != 0 ? byAmount : before.apply(other).compareTo(before.apply(one));
                })
                .map(code -> {
                    Map<String, Object> category = change("amount", "withAmount", now.apply(code),
                            before.apply(code));
                    category.put("category", code);
                    return category;
                })
                .toList();
        Map<String, Object> view = change("total", "withTotal", sum(rows, amount), sum(earlier, amount));
        view.put("categories", categories);
        return view;
    }

    /**
     * Works out the change between two amounts.
     *
     * @param name       the name of the later amount in the answer
     * @param withName   the name of the earlier one
     * @param amount     the later amount
     * @param withAmount the earlier one
     * @return both, their difference, and its percentage of the earlier one, null if that is 0 (ANA-5)
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    private static Map<String, Object> change(String name, String withName, BigDecimal amount,
            BigDecimal withAmount) {
        Map<String, Object> change = new HashMap<>();
        change.put(name, text(amount));
        change.put(withName, text(withAmount));
        change.put("change", text(amount.subtract(withAmount)));
        change.put("percentage",
                withAmount.signum() == 0 ? null : percentage(amount.subtract(withAmount), withAmount));
        return change;
    }

    /**
     * Writes a part of a whole as the API writes a percentage.
     *
     * @param part  the part
     * @param whole the whole, not 0
     * @return the percentage, rounded half up to 1 decimal
     * @throws ArithmeticException if the whole is 0
     */
    private static String percentage(BigDecimal part, BigDecimal whole) {
        return part.movePointRight(2).divide(whole, 1, RoundingMode.HALF_UP).toPlainString();
    }

    /**
     * Works out the two amounts of a day, a month or a total of the trend.
     *
     * @param key   the name of the day or month in the answer, or null for a total
     * @param value the day or month, or null for a total
     * @param rows  the expenses that count
     * @return the amounts of both views, with the day or month if one is given
     * @throws ArithmeticException if an amount has more than 2 decimals
     */
    private static Map<String, String> viewAmounts(String key, String value, List<Row> rows) {
        Map<String, String> amounts = new HashMap<>();
        amounts.put("myExpenseAmount", text(sum(rows, Row::myExpense)));
        amounts.put("totalPaidAmount", text(sum(rows, Row::paid)));
        if (key != null) {
            amounts.put(key, value);
        }
        return amounts;
    }

    /**
     * Adds up one amount of expenses.
     *
     * @param rows   the expenses
     * @param amount which amount
     * @return the sum, 0 if there is no expense
     *
     * Throws no exceptions.
     */
    private static BigDecimal sum(List<Row> rows, Function<Row, BigDecimal> amount) {
        return rows.stream().map(amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Picks the expenses of some days.
     *
     * @param rows the expenses
     * @return the ID of each, in order
     * @param from the first day
     * @param to   the last day
     * @return those dated from {@code from} to {@code to}, both included
     *
     * Throws no exceptions.
     */
    private static List<Row> between(List<Row> rows, LocalDate from, LocalDate to) {
        return rows.stream().filter(row -> !row.date().isBefore(from) && !row.date().isAfter(to)).toList();
    }

    /**
     * Picks the expenses of a category.
     *
     * @param rows     the expenses
     * @param category its code
     * @return those of the category
     *
     * Throws no exceptions.
     */
    private static List<Row> ofCategory(List<Row> rows, String category) {
        return rows.stream().filter(row -> row.category().equals(category)).toList();
    }

    /**
     * Gives the earlier of two days.
     *
     * @param one   a day
     * @param other another day
     * @return the earlier one
     *
     * Throws no exceptions.
     */
    private static LocalDate earlierOf(LocalDate one, LocalDate other) {
        return one.isBefore(other) ? one : other;
    }

    /**
     * Moves the clock past a minute, because every request counts towards 100 in a minute.
     *
     * Throws no exceptions.
     */
    private void nextMinute() {
        ((MovableClock) clock).move(Duration.ofSeconds(61));
    }

    /**
     * Turns an expected answer into JSON, to compare it with a real one.
     *
     * @param value the answer as maps and lists
     * @return the JSON
     * @throws IllegalArgumentException if the value cannot be written as JSON
     */
    private JsonNode tree(Object value) {
        return objectMapper.valueToTree(value);
    }

    /**
     * Asks an endpoint for a report of the test's user and checks that it is given.
     *
     * @param path  the endpoint
     * @param query the parameters without their {@code ?}, or an empty string
     * @return the answer's body
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private JsonNode report(String path, String query) throws IOException, InterruptedException {
        return body(200, LocalHttp.get(port, path + "?" + query, authorization));
    }

    /**
     * Asks the list for the totals of some days.
     *
     * @param from the first day
     * @param to   the last day
     * @return the totals
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private JsonNode listTotals(LocalDate from, LocalDate to) throws IOException, InterruptedException {
        return report(EXPENSES, "period=CUSTOM&from=" + from + "&to=" + to).get("totals");
    }

    /**
     * Makes a comparison to check.
     *
     * @param query    its parameters
     * @param from     the first day of the shown month
     * @param to       the last day that counts
     * @param withFrom the first day of the other month
     * @param withTo   the last day of it that counts
     * @return the case
     * @throws java.time.format.DateTimeParseException if a text is no date
     */
    private static Compared compared(String query, String from, String to, String withFrom, String withTo) {
        return new Compared(query, LocalDate.parse(from), LocalDate.parse(to), LocalDate.parse(withFrom),
                LocalDate.parse(withTo));
    }

    /**
     * A comparison to check.
     *
     * @param query    its parameters
     * @param from     the first day of the shown month
     * @param to       the last day that counts
     * @param withFrom the first day of the other month
     * @param withTo   the last day of it that counts
     */
    private record Compared(String query, LocalDate from, LocalDate to, LocalDate withFrom, LocalDate withTo) {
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
