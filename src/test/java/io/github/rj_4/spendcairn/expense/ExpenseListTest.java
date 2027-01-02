package io.github.rj_4.spendcairn.expense;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.LocalHttp;
import io.github.rj_4.spendcairn.auth.MovableClock;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.Socket;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.bean.override.convention.TestBean;
import tools.jackson.databind.JsonNode;

/**
 * The list of expenses through the API: periods, categories, search, totals, day totals, orders and pages (LIST-2
 * to LIST-7). Today in India is 23 December 2026, unless a test moves the clock. Expenses are written straight to the
 * database, so that a test can say when each was added.
 */
class ExpenseListTest extends ExpenseApiTestBase {

    /** Noon in India on 23 December 2026, the day of the examples of spec section 3.3. */
    private static final Instant NOW = Instant.parse("2026-12-23T06:30:00Z");

    /** When the expenses of a test are added, unless it says otherwise. */
    private static final Instant ADDED = Instant.parse("2026-06-01T10:00:00.123456Z");

    private static final String DECEMBER = "?period=CUSTOM&from=2026-12-01&to=2026-12-31";

    @TestBean
    private Clock clock;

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
     * Puts the clock to the day of the tests.
     *
     * Throws no exceptions.
     */
    @BeforeEach
    void setTheDay() {
        moveTo(NOW);
    }

    /**
     * Without parameters the list gives the current month in India, up to today, with every category.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list2TheListStartsWithTheCurrentMonth() throws Exception {
        UUID first = insert("2026-12-01", "DINING", ADDED);
        UUID today = insert("2026-12-23", "HEALTH", ADDED);
        insert("2026-11-30", "DINING", ADDED);
        insert("2026-12-24", "DINING", ADDED);

        JsonNode list = list("");

        assertThat(list.get("from").asString()).isEqualTo("2026-12-01");
        assertThat(list.get("to").asString()).isEqualTo("2026-12-23");
        assertThat(ids(list)).containsExactly(today, first);
        assertThat(list.get("nextCursor").isNull()).isTrue();
    }

    /**
     * Each period lists and adds up the expenses of its first and last day and none of the days around
     * them.
     *
     * @param query the parameters that name the period
     * @param from  its first day
     * @param to    its last day
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource({
        "period=WEEK, 2026-12-21, 2026-12-27",
        "period=CURRENT_MONTH, 2026-12-01, 2026-12-23",
        "period=PREVIOUS_MONTH, 2026-11-01, 2026-11-30",
        "period=CURRENT_YEAR, 2026-01-01, 2026-12-23",
        "period=LAST_YEAR, 2025-01-01, 2025-12-31",
        "period=ALL_TIME, 1900-01-01, 2026-12-23",
        "period=CUSTOM&from=2028-02-29&to=2028-02-29, 2028-02-29, 2028-02-29",
        "period=CUSTOM&from=2026-01-31&to=2026-03-01, 2026-01-31, 2026-03-01"
    })
    void list2APeriodTakesItsFirstAndLastDay(String query, LocalDate from, LocalDate to) throws Exception {
        UUID first = insert(from.toString(), "OTHER", ADDED);
        UUID last = from.equals(to) ? first : insert(to.toString(), "OTHER", ADDED);
        insert(from.minusDays(1).toString(), "OTHER", ADDED);
        insert(to.plusDays(1).toString(), "OTHER", ADDED);

        JsonNode list = list("?" + query);

        assertThat(list.get("from").asString()).isEqualTo(from.toString());
        assertThat(list.get("to").asString()).isEqualTo(to.toString());
        assertThat(new HashSet<>(ids(list))).containsExactlyInAnyOrder(new HashSet<>(List.of(first, last))
                .toArray(UUID[]::new));
        assertThat(totals(list)).containsExactly(from.equals(to) ? "100.00" : "200.00",
                from.equals(to) ? "100.00" : "200.00", "0.00");
    }

    /**
     * {@code back} moves a week, month or year back from the current one, and then gives the whole of it,
     * as in the home summary (LIST-1). The totals are those of the same days.
     *
     * @param query the parameters that name the period
     * @param from  its first day
     * @param to    its last day
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource({
        "period=CURRENT_MONTH&back=0, 2026-12-01, 2026-12-23",
        "period=CURRENT_MONTH&back=1, 2026-11-01, 2026-11-30",
        "back=10, 2026-02-01, 2026-02-28",
        "period=CURRENT_MONTH&back=34, 2024-02-01, 2024-02-29",
        "period=CURRENT_YEAR&back=2, 2024-01-01, 2024-12-31",
        "period=WEEK&back=1, 2026-12-14, 2026-12-20"
    })
    void list1BackTakesTheWholeEarlierPeriod(String query, LocalDate from, LocalDate to) throws Exception {
        UUID first = insert(from.toString(), "OTHER", ADDED);
        UUID last = insert(to.toString(), "OTHER", ADDED);
        insert(from.minusDays(1).toString(), "OTHER", ADDED);
        insert(to.plusDays(1).toString(), "OTHER", ADDED);

        JsonNode list = list("?" + query);

        assertThat(list.get("from").asString()).isEqualTo(from.toString());
        assertThat(list.get("to").asString()).isEqualTo(to.toString());
        assertThat(ids(list)).containsExactlyInAnyOrder(first, last);
        assertThat(totals(list)).containsExactly("200.00", "200.00", "0.00");
    }

    /**
     * The list follows the date in India, which turns at 18:30 in UTC. Here that is also the end of a
     * month.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list2MidnightInIndiaStartsTheNextDay() throws Exception {
        UUID march = insert("2026-03-31", "OTHER", ADDED);
        UUID april = insert("2026-04-01", "OTHER", ADDED);

        moveTo(Instant.parse("2026-03-31T18:29:59Z"));
        assertThat(ids(list(""))).containsExactly(march);
        assertThat(ids(list("?period=PREVIOUS_MONTH"))).isEmpty();

        moveTo(Instant.parse("2026-03-31T18:30:00Z"));
        assertThat(ids(list(""))).containsExactly(april);
        assertThat(ids(list("?period=PREVIOUS_MONTH"))).containsExactly(march);
    }

    /**
     * Several categories mean any of them, and the totals follow the filter. The same one twice counts
     * once.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list2CategoriesCombineAsAnyOfThem() throws Exception {
        UUID dining = insert("2026-12-03", "DINING", ADDED);
        UUID health = insert("2026-12-02", "HEALTH", ADDED);
        UUID travel = insert("2026-12-01", "TRAVEL", ADDED);

        assertThat(ids(list(""))).containsExactly(dining, health, travel);

        JsonNode one = list("?category=HEALTH");
        assertThat(ids(one)).containsExactly(health);
        assertThat(totals(one)).containsExactly("100.00", "100.00", "0.00");

        JsonNode two = list("?category=TRAVEL&category=DINING&category=DINING");
        assertThat(ids(two)).containsExactly(dining, travel);
        assertThat(totals(two)).containsExactly("200.00", "200.00", "0.00");

        JsonNode none = list("?category=GROCERIES");
        assertThat(ids(none)).isEmpty();
        assertThat(totals(none)).containsExactly("0.00", "0.00", "0.00");
    }

    /**
     * The totals are those of all matching expenses, on the first page and on the next one. The older
     * expenses, which are only on the second page, are the cases of spec section 3.2 with a repayment.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list3TotalsCoverAllMatchesNotOnlyThePage() throws Exception {
        for (int number = 0; number < 30; number++) {
            insert(userId, "2026-12-20", "OTHER", "100.10", "100.10", "0", null, ADDED);
        }
        // Shared dinners: pending, received and not coming back, then a cashback and a gift card.
        insert(userId, "2026-12-01", "DINING", "3000", "3000", "2000", "PENDING", ADDED);
        insert(userId, "2026-12-01", "DINING", "3000", "3000", "2000", "RECEIVED", ADDED);
        insert(userId, "2026-12-01", "DINING", "3000", "3000", "2000", "NOT_COMING_BACK", ADDED);
        insert(userId, "2026-12-01", "SHOPPING", "2000", "1800.55", "0", null, ADDED);
        insert(userId, "2026-12-01", "SHOPPING", "600", "0", "0", null, ADDED);

        JsonNode first = list(DECEMBER);
        JsonNode second = list(DECEMBER + "&cursor=" + first.get("nextCursor").asString());

        assertThat(ids(first)).hasSize(30);
        assertThat(ids(second)).hasSize(5);
        // 3003.00 of the small ones, then 1000 + 1000 + 3000 + 1800.55 of mine.
        for (JsonNode page : List.of(first, second)) {
            assertThat(totals(page)).containsExactly("9803.55", "13803.55", "2000.00");
        }
        assertThat(totals(list(DECEMBER + "&category=DINING"))).containsExactly("5000.00", "9000.00", "2000.00");
        assertThat(totals(list(DECEMBER + "&category=SHOPPING"))).containsExactly("1800.55", "1800.55", "0.00");
    }

    /**
     * A day whose expenses fill the end of one page and the start of the next has the total of the whole
     * day on both, and each page names only the days that it shows, the newest first.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list5ADaySplitAcrossTwoPagesShowsTheWholeDayOnBoth() throws Exception {
        for (int number = 0; number < 20; number++) {
            insert("2026-12-20", "OTHER", ADDED);
            insert("2026-12-10", "OTHER", ADDED);
        }
        insert("2026-12-01", "OTHER", ADDED);

        JsonNode first = list(DECEMBER);
        JsonNode second = list(DECEMBER + "&cursor=" + first.get("nextCursor").asString());

        assertThat(ids(first)).hasSize(30);
        assertThat(ids(second)).hasSize(11);
        assertThat(days(first)).containsExactly("2026-12-20 2000.00", "2026-12-10 2000.00");
        assertThat(days(second)).containsExactly("2026-12-10 2000.00", "2026-12-01 100.00");
    }

    /**
     * A day's total counts only the expenses of the filter's categories and period, and a day without any
     * of those has no total.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list5DayTotalsFollowTheCategoriesAndThePeriod() throws Exception {
        insert("2026-12-05", "DINING", ADDED);
        insert("2026-12-05", "DINING", ADDED);
        insert("2026-12-05", "HEALTH", ADDED);
        insert("2026-12-05", "TRAVEL", ADDED);
        insert("2026-12-04", "TRAVEL", ADDED);
        insert("2026-11-30", "DINING", ADDED);

        assertThat(days(list(""))).containsExactly("2026-12-05 400.00", "2026-12-04 100.00");
        assertThat(days(list("?category=DINING"))).containsExactly("2026-12-05 200.00");
        assertThat(days(list("?category=DINING&category=HEALTH"))).containsExactly("2026-12-05 300.00");
        assertThat(days(list("?period=CUSTOM&from=2026-11-30&to=2026-12-04&category=DINING")))
                .containsExactly("2026-11-30 100.00");
    }

    /**
     * Another user's expenses of the same date count in no day total, and their dates get none.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list5Sec1AnotherUsersExpensesNeverCountInADay() throws Exception {
        UUID other = testData.createUser();
        insert("2026-12-05", "OTHER", ADDED);
        insert(other, "2026-12-05", "OTHER", "900", "900", "0", null, ADDED);
        insert(other, "2026-12-06", "OTHER", "900", "900", "0", null, ADDED);

        assertThat(days(list(""))).containsExactly("2026-12-05 100.00");
    }

    /**
     * Without an expense, or without one that matches, there are no days.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list5NoExpensesGiveNoDays() throws Exception {
        assertThat(list("").get("days")).isEqualTo(objectMapper.readTree("[]"));

        insert("2026-12-05", "DINING", ADDED);

        assertThat(list("?category=HEALTH").get("days")).isEqualTo(objectMapper.readTree("[]"));
        assertThat(list("?period=LAST_YEAR").get("days")).isEqualTo(objectMapper.readTree("[]"));
    }

    /**
     * A day's total is the exact sum of "my expense" (MON-5) of its expenses: shared costs that are
     * pending, received and not coming back, paise, and a gift card that cost nothing. A day of which
     * nothing was paid has a total of 0. Each entry holds the date and the amount as text.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list5ADayAddsSharedCostsExactly() throws Exception {
        insert(userId, "2026-12-05", "DINING", "3000", "3000", "2000", "PENDING", ADDED);
        insert(userId, "2026-12-05", "DINING", "3000", "3000", "2000", "RECEIVED", ADDED);
        insert(userId, "2026-12-05", "DINING", "3000", "3000", "2000", "NOT_COMING_BACK", ADDED);
        insert(userId, "2026-12-05", "SHOPPING", "2000", "1800.55", "0", null, ADDED);
        insert(userId, "2026-12-05", "OTHER", "0.10", "0.10", "0", null, ADDED);
        insert(userId, "2026-12-05", "OTHER", "0.20", "0.20", "0", null, ADDED);
        insert(userId, "2026-12-04", "SHOPPING", "600", "0", "0", null, ADDED);

        assertThat(list("").get("days")).isEqualTo(objectMapper.readTree("""
                [{"date": "2026-12-05", "myExpenseAmount": "6800.85"},
                 {"date": "2026-12-04", "myExpenseAmount": "0.00"}]
                """));
    }

    /**
     * Every order shows each expense once, in the order, over pages that end within expenses of one amount, one
     * date and one time. Without {@code sort} the order is the newest first. Amounts that are equal but stored
     * with other decimal places are a tie.
     *
     * @param sort the order, or an empty string to send none
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "NEWEST", "OLDEST", "AMOUNT_HIGH", "AMOUNT_LOW"})
    void list7EveryOrderPagesAcrossTiesWithoutSkippingOrRepeating(String sort) throws Exception {
        List<String> amounts = List.of("0", "10", "10.00", "10.5", "10.50", "99999999.99", "100000000");
        List<Row> rows = new ArrayList<>();
        Map<UUID, BigDecimal> amountOf = new LinkedHashMap<>();
        for (int number = 0; number < 95; number++) {
            // Few dates and times, so that many share an amount, a date and the time they were added.
            String date = "2026-12-" + (10 + number % 3);
            Instant added = ADDED.plusNanos(1000L * (number % 5));
            // Most have one of two amounts, so that a tie of an amount is longer than a page.
            String amount = amounts.get(number < 70 ? 1 + number % 2 : number % amounts.size());
            UUID id = insert(userId, date, "OTHER", "100000000", amount, "0", null, added);
            rows.add(new Row(LocalDate.parse(date), added, id));
            amountOf.put(id, new BigDecimal(amount));
        }
        Comparator<Row> newestFirst = Comparator.comparing(Row::date).thenComparing(Row::added)
                .thenComparing(row -> row.id().toString()).reversed();
        Comparator<Row> byAmount = Comparator.comparing(row -> amountOf.get(row.id()));
        rows.sort(switch (sort) {
            case "OLDEST" -> newestFirst.reversed();
            case "AMOUNT_HIGH" -> byAmount.reversed().thenComparing(newestFirst);
            case "AMOUNT_LOW" -> byAmount.thenComparing(newestFirst);
            default -> newestFirst;
        });
        String query = DECEMBER + (sort.isEmpty() ? "" : "&sort=" + sort);

        List<UUID> shown = new ArrayList<>();
        List<Integer> sizes = new ArrayList<>();
        String cursor = "";
        while (cursor != null) {
            JsonNode page = list(query + cursor);
            shown.addAll(ids(page));
            sizes.add(ids(page).size());
            cursor = page.get("nextCursor").isNull() ? null : "&cursor=" + page.get("nextCursor").asString();
        }

        assertThat(sizes).containsExactly(30, 30, 30, 5);
        assertThat(shown).containsExactlyElementsOf(rows.stream().map(Row::id).toList());
    }

    /**
     * An order by amount goes by the user's own expense and not by the amount paid or the bill: a large shared
     * cost of which little is the user's own comes below a smaller one that is all theirs.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list7AnAmountIsTheOwnExpense() throws Exception {
        UUID shared = insert(userId, "2026-12-05", "DINING", "5000", "5000", "4900", "PENDING", ADDED);
        UUID notComingBack = insert(userId, "2026-12-05", "DINING", "900", "900", "800", "NOT_COMING_BACK", ADDED);
        UUID own = insert(userId, "2026-12-05", "OTHER", "200", "200", "0", null, ADDED);
        UUID free = insert(userId, "2026-12-06", "OTHER", "3000", "0", "0", null, ADDED);

        assertThat(ids(list(DECEMBER + "&sort=AMOUNT_HIGH"))).containsExactly(notComingBack, own, shared, free);
        assertThat(ids(list(DECEMBER + "&sort=AMOUNT_LOW"))).containsExactly(free, shared, own, notComingBack);
    }

    /**
     * The totals are the same in every order. The days of an order by date are those of its page, and an order
     * by amount has none. The categories, the search and the period work in every order.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list7TotalsStayAndOnlyDateOrdersHaveDays() throws Exception {
        UUID older = insert("2026-12-01", "DINING", ADDED);
        UUID newer = insert("2026-12-02", "DINING", ADDED);
        insert("2026-12-02", "HEALTH", ADDED);
        insert("2026-11-30", "DINING", ADDED);
        String query = DECEMBER + "&category=DINING&search=test";
        JsonNode newest = list(query);

        JsonNode oldest = list(query + "&sort=OLDEST");
        assertThat(ids(oldest)).containsExactly(older, newer);
        assertThat(totals(oldest)).isEqualTo(totals(newest));
        assertThat(days(oldest)).isEqualTo(days(newest)).containsExactly("2026-12-02 100.00", "2026-12-01 100.00");
        for (String sort : List.of("AMOUNT_HIGH", "AMOUNT_LOW")) {
            JsonNode byAmount = list(query + "&sort=" + sort);

            assertThat(ids(byAmount)).containsExactly(newer, older);
            assertThat(totals(byAmount)).containsExactly("200.00", "200.00", "0.00");
            assertThat(byAmount.get("days")).isEqualTo(objectMapper.readTree("[]"));
            assertThat(byAmount.get("nextCursor").isNull()).isTrue();
        }
    }

    /**
     * A cursor of an order by date is refused in an order by amount, and the other way round. Orders of the
     * same kind take each other's, as the place names the same values.
     *
     * @param from   the order that gave the cursor
     * @param to     the order that it is sent with
     * @param status what the answer is
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource({
        "NEWEST, AMOUNT_HIGH, 400",
        "NEWEST, AMOUNT_LOW, 400",
        "OLDEST, AMOUNT_HIGH, 400",
        "OLDEST, AMOUNT_LOW, 400",
        "AMOUNT_HIGH, NEWEST, 400",
        "AMOUNT_HIGH, OLDEST, 400",
        "AMOUNT_LOW, NEWEST, 400",
        "AMOUNT_LOW, OLDEST, 400",
        "NEWEST, OLDEST, 200",
        "AMOUNT_HIGH, AMOUNT_LOW, 200"
    })
    void list7ACursorOfTheOtherKindOfOrderIsRefused(String from, String to, int status) throws Exception {
        for (int number = 0; number < 31; number++) {
            insert("2026-12-10", "OTHER", ADDED);
        }
        String cursor = list(DECEMBER + "&sort=" + from).get("nextCursor").asString();

        JsonNode answer = body(status,
                LocalHttp.get(port, EXPENSES + DECEMBER + "&sort=" + to + "&cursor=" + cursor, authorization));

        if (status == 400) {
            assertThat(answer.get("code").asString()).isEqualTo("INVALID_REQUEST");
        }
    }

    /**
     * An amount in a changed cursor that is not an exact decimal of the stored range is refused. Nothing gives
     * a server error.
     *
     * @param status what the answer is
     * @param amount the amount in the text that the cursor encodes
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource({
        "400, -1", "400, 1.234", "400, 1e5", "400, 1234567890", "400, ''", "400, NaN", "400, 1.",
        "200, 0", "200, 999999999.99"
    })
    void list7ATamperedAmountGivesNoServerError(int status, String amount) throws Exception {
        insert("2026-12-10", "OTHER", ADDED);
        String cursor = Base64.getUrlEncoder().withoutPadding().encodeToString(
                (amount + "|2026-12-10|1000|00000000-0000-0000-0000-000000000000")
                        .getBytes(StandardCharsets.UTF_8));

        body(status, LocalHttp.get(port, EXPENSES + "?sort=AMOUNT_HIGH&cursor=" + cursor, authorization));
    }

    /**
     * An order that is not one of the four codes, or is sent twice, is refused with a fixed text.
     *
     * @param query the parameters
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "sort=", "sort", "sort=sentvalue", "sort=newest", "sort=%00", "sort=NEWEST,OLDEST",
        "sort=NEWEST&sort=NEWEST", "sort=OLDEST&sort=AMOUNT_LOW"
    })
    void list7ABadOrderIsRefused(String query) throws Exception {
        JsonNode refusal = body(400, LocalHttp.get(port, EXPENSES + "?" + query, authorization));

        assertThat(refusal.get("code").asString()).isEqualTo("INVALID_REQUEST");
        assertThat(refusal.get("detail").asString()).doesNotContain("sentvalue", "OLDEST");
    }

    /**
     * The order is the newest expense date first, then the one added last, then the higher ID. Scrolling
     * through many expenses of one date, several added at the same microsecond, shows each once.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list4ScrollingSkipsAndRepeatsNothing() throws Exception {
        List<Row> rows = new ArrayList<>();
        for (int number = 0; number < 95; number++) {
            // 75 on one date. Every five share the time they were added, and some differ by a microsecond.
            String date = number < 75 ? "2026-12-10" : "2026-12-" + (11 + number % 3);
            Instant added = ADDED.plusNanos(1000L * (number / 5));
            rows.add(new Row(LocalDate.parse(date), added, insert(date, "OTHER", added)));
        }
        rows.sort(Comparator.comparing(Row::date).thenComparing(Row::added)
                .thenComparing(row -> row.id().toString()).reversed());

        List<UUID> shown = new ArrayList<>();
        List<Integer> sizes = new ArrayList<>();
        String cursor = "";
        while (cursor != null) {
            JsonNode page = list(DECEMBER + cursor);
            shown.addAll(ids(page));
            sizes.add(ids(page).size());
            cursor = page.get("nextCursor").isNull() ? null : "&cursor=" + page.get("nextCursor").asString();
        }

        assertThat(sizes).containsExactly(30, 30, 30, 5);
        assertThat(shown).containsExactlyElementsOf(rows.stream().map(Row::id).toList());
    }

    /**
     * A page that is exactly full and has nothing after it gives no cursor.
     *
     * @param expenses how many there are
     * @param pages    the size of each page
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource({"0, 0", "1, 1", "29, 29", "30, 30", "31, 30 1", "60, 30 30"})
    void list4TheLastPageHasNoCursor(int expenses, String pages) throws Exception {
        for (int number = 0; number < expenses; number++) {
            insert("2026-12-10", "OTHER", ADDED);
        }
        List<String> sizes = new ArrayList<>();
        JsonNode page = list(DECEMBER);
        sizes.add(Integer.toString(ids(page).size()));
        while (!page.get("nextCursor").isNull()) {
            page = list(DECEMBER + "&cursor=" + page.get("nextCursor").asString());
            sizes.add(Integer.toString(ids(page).size()));
        }

        assertThat(String.join(" ", sizes)).isEqualTo(pages);
    }

    /**
     * An expense that is added or deleted between two pages moves no other one: not the one that the
     * cursor was made of, and not one that was shown already.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list4ChangesBetweenPagesRepeatAndSkipNothing() throws Exception {
        for (int number = 0; number < 70; number++) {
            insert("2026-12-10", "OTHER", ADDED.plusSeconds(number));
        }
        JsonNode first = list(DECEMBER);
        String cursor = first.get("nextCursor").asString();
        List<UUID> shown = ids(first);
        List<UUID> next = ids(list(DECEMBER + "&cursor=" + cursor));

        // A new one above the cursor, then the deletion of one that was shown and of the cursor's own.
        insert("2026-12-10", "OTHER", ADDED.plusSeconds(1000));
        assertThat(delete(shown.get(3)).statusCode()).isEqualTo(204);
        assertThat(delete(shown.getLast()).statusCode()).isEqualTo(204);

        assertThat(ids(list(DECEMBER + "&cursor=" + cursor))).containsExactlyElementsOf(next);
    }

    /**
     * An item of the list is the same object as the other endpoints give, with amounts as text.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list4AnItemIsTheExpenseAsViewingGivesIt() throws Exception {
        Map<String, Object> request = with(with(with(request(), "date", "2026-12-23"), "notes", "Test notes"),
                "expectedBackAmount", "200.5");
        JsonNode added = body(201, add(request));

        JsonNode item = list("").get("expenses").get(0);

        assertThat(item).isEqualTo(added);
        assertThat(item).isEqualTo(body(200, view(request.get("id"))));
    }

    /**
     * The list needs a session and the accepted privacy notice, as the other expense endpoints do.
     *
     * @throws Exception if a request fails
     */
    @Test
    void sec1TheListNeedsASessionAndTheNotice() throws Exception {
        HttpResponse<String> withoutSession = LocalHttp.get(port, EXPENSES);
        HttpResponse<String> withoutNotice = LocalHttp.get(port, EXPENSES,
                "Bearer " + testData.createSession(testData.createUser()));

        assertThat(body(401, withoutSession).get("code").asString()).isEqualTo("UNAUTHENTICATED");
        assertThat(body(403, withoutNotice).get("code").asString()).isEqualTo("NOTICE_REQUIRED");
    }

    /**
     * A bad period, date, category or cursor, a wrong combination and a repeated parameter are refused
     * with a fixed text.
     *
     * @param query the parameters
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "period=", "period", "period=sentvalue", "period=WEEK&period=CURRENT_MONTH", "period=WEEK&period=WEEK",
        "period=WEEK,WEEK", "period=%00", "period=%F0%9F%98%80",
        "from=2026-01-01", "period=WEEK&to=2026-01-01", "period=CUSTOM", "period=CUSTOM&from=2026-01-01",
        "period=CUSTOM&from=2026-01-02&to=2026-01-01", "period=CUSTOM&from=2026-02-30&to=2026-03-01",
        "period=CUSTOM&from=%2B999999999-12-31&to=%2B999999999-12-31",
        "period=CUSTOM&from=2026-01-01&to=999999999999999999999999",
        "period=CUSTOM&from=2026-01-01&from=2026-01-01&to=2026-01-31",
        "period=CUSTOM&from=2026-01-01&to=2026-01-31&to=2026-01-31",
        "category=", "category=sentvalue", "category=dining", "category=DINING,HEALTH",
        "category=DINING&category=sentvalue", "category=%00",
        "back=", "back=sentvalue", "back=-1", "back=10000", "back=1.5", "back=1&back=1",
        "period=ALL_TIME&back=1", "period=ALL_TIME&back=0", "period=PREVIOUS_MONTH&back=1", "period=LAST_YEAR&back=1",
        "period=CUSTOM&from=2026-01-01&to=2026-01-31&back=1", "period=CURRENT_YEAR&back=9999",
        "cursor=", "cursor=sentvalue", "cursor=%21%21%21", "cursor=a", "cursor=%00", "cursor=%F0%9F%98%80"
    })
    void list2ABadParameterIsRefused(String query) throws Exception {
        JsonNode refusal = body(400, LocalHttp.get(port, EXPENSES + "?" + query, authorization));

        assertThat(refusal.get("code").asString()).isEqualTo("INVALID_REQUEST");
        assertThat(refusal.get("detail").asString()).doesNotContain("sentvalue", "2026", "999");
    }

    /**
     * A cursor that was changed or made up is refused, or is a place that the caller could have been
     * given. Nothing gives a server error.
     *
     * @param status what the answer is
     * @param parts  the text that the cursor encodes
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
        "400; 2026-12-10|1000",
        "400; 2026-02-30|1000|00000000-0000-0000-0000-000000000000",
        "400; +999999999-12-31|1000|00000000-0000-0000-0000-000000000000",
        "400; -2026-12-10|1000|00000000-0000-0000-0000-000000000000",
        "400; 2026-12-10|-1|00000000-0000-0000-0000-000000000000",
        "400; 2026-12-10|999999999999999999|00000000-0000-0000-0000-000000000000",
        "400; 2026-12-10|1000|1-1-1-1-1",
        "400; 2026-12-10|1000|00000000-0000-0000-0000-000000000000|more",
        "200; 0000-01-01|0|00000000-0000-0000-0000-000000000000",
        "200; 9999-12-31|99999999999999999|ffffffff-ffff-ffff-ffff-ffffffffffff"
    })
    void list4ATamperedCursorGivesNoServerError(int status, String parts) throws Exception {
        insert("2026-12-10", "OTHER", ADDED);
        String cursor = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(parts.getBytes(StandardCharsets.UTF_8));

        body(status, LocalHttp.get(port, EXPENSES + "?cursor=" + cursor, authorization));
    }

    /**
     * A very long cursor is refused, and so are two.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list4ALongOrRepeatedCursorIsRefused() throws Exception {
        for (int number = 0; number < 31; number++) {
            insert("2026-12-10", "OTHER", ADDED);
        }
        String cursor = list("").get("nextCursor").asString();

        body(400, LocalHttp.get(port, EXPENSES + "?cursor=" + "a".repeat(5000), authorization));
        body(400, LocalHttp.get(port, EXPENSES + "?cursor=" + cursor + "&cursor=" + cursor, authorization));
        // Cut short, as by a mistake of the app.
        body(400, LocalHttp.get(port, EXPENSES + "?cursor=" + cursor.substring(0, 20), authorization));
    }

    /**
     * Dates far from any expense are taken: the list is then all of the user's expenses, or none. A
     * parameter that the endpoint does not know is ignored.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list2OddDatesAreTaken() throws Exception {
        UUID id = insert("2026-12-10", "OTHER", ADDED);

        assertThat(ids(list("?period=CUSTOM&from=0000-01-01&to=9999-12-31"))).containsExactly(id);
        assertThat(ids(list("?period=CUSTOM&from=9999-12-31&to=9999-12-31"))).isEmpty();
        assertThat(ids(list("?period=CUSTOM&from=0000-01-01&to=0000-01-01"))).isEmpty();
        assertThat(ids(list("?userId=" + UUID.randomUUID() + "&page=2"))).containsExactly(id);
    }

    /**
     * A name that only looks like that of a parameter is ignored, as any unknown one is.
     *
     * @param query the parameter
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "category%5B0%5D=HEALTH", "category%5B%5D=HEALTH", "category%5B1000%5D=HEALTH", "category.x=1",
        "period.x=1", "period%5B0%5D=WEEK", "%21period=WEEK", "%21category=HEALTH"
    })
    void list2ANameThatOnlyLooksKnownIsIgnored(String query) throws Exception {
        UUID id = insert("2026-12-10", "DINING", ADDED);

        assertThat(ids(list("?" + query))).containsExactly(id);
    }

    /**
     * Addresses that the server cannot take apart, or that hold more parameters or bytes than it
     * reads, are answered as the caller's mistake and not as a server error.
     *
     * @param query    the parameters, as they are sent
     * @param times    how often they are sent, joined with {@code &}
     * @param expected the status of the answer
     * @throws IOException if the request cannot be sent or no answer arrives
     */
    @ParameterizedTest
    @CsvSource({
        "period=%zz, 1, 400",
        "cursor=%, 1, 400",
        "%=%, 1, 400",
        "period=%C3%28, 1, 400",
        // More parameters than Tomcat reads.
        "a, 1500, 400",
        "category=OTHER, 400, 200",
        // A longer address than Tomcat takes.
        "a=1, 3000, 414"
    })
    void list2ABrokenAddressGivesNoServerError(String query, int times, int expected) throws IOException {
        String head = "GET " + EXPENSES + "?" + String.join("&", Collections.nCopies(times, query))
                + " HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\nX-App-Version: 0.1.0\r\nX-Forwarded-For: "
                + LocalHttp.newAddress() + "\r\nAuthorization: " + authorization + "\r\n\r\n";
        try (Socket socket = new Socket("127.0.0.1", port)) {
            socket.setSoTimeout(5000);
            socket.getOutputStream().write(head.getBytes(StandardCharsets.ISO_8859_1));
            socket.getOutputStream().flush();
            String status = new String(socket.getInputStream().readNBytes(12), StandardCharsets.ISO_8859_1);

            assertThat(status).isEqualTo("HTTP/1.1 " + expected);
        }
    }

    /**
     * Every word of the search is somewhere in the description, in any order and whatever its capitals.
     * Spaces around and between the words make no difference, and neither does a part of a word.
     *
     * @param search  what is searched for, as it is written in the address
     * @param matches the descriptions that match, joined by semicolons
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "none", value = {
        "swiggy | Swiggy dinner;Dinner from SWIGGY",
        "dinner%20swiggy | Swiggy dinner;Dinner from SWIGGY",
        "%20%20SwIgGy%09%C2%A0din%20%20 | Swiggy dinner;Dinner from SWIGGY",
        "swiggy%20lunch | none",
        "wig | Swiggy dinner;Dinner from SWIGGY",
        "%20%20 | Swiggy dinner;Dinner from SWIGGY;Lunch",
        "'' | Swiggy dinner;Dinner from SWIGGY;Lunch"
    })
    void list6EveryWordIsFoundInAnyOrderWhateverItsCapitals(String search, String matches) throws Exception {
        for (String description : List.of("Swiggy dinner", "Dinner from SWIGGY", "Lunch")) {
            describe(insert("2026-12-10", "DINING", ADDED), description);
        }

        assertThat(descriptions(list("?search=" + search))).containsExactlyInAnyOrder(
                matches == null ? new String[0] : matches.split(";"));
    }

    /**
     * The characters that a database pattern reads as something else are taken as they are, and a comma
     * does not split the search.
     *
     * @param search what is searched for, as it is written in the address
     * @param match  the only description that matches
     * @throws Exception if a request fails
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "%25 | Offer 50% off",
        "_ | file_name",
        "%5C | back\\slash",
        "a%2Cb | a,b",
        "%27 | Ravi's share"
    })
    void list6SpecialCharactersAreOrdinary(String search, String match) throws Exception {
        for (String description : List.of("Offer 50% off", "file_name", "back\\slash", "a,b", "Ravi's share",
                "filename a b")) {
            describe(insert("2026-12-10", "OTHER", ADDED), description);
        }

        assertThat(descriptions(list("?search=" + search))).containsExactly(match);
    }

    /**
     * The search works with the period and the categories, and the totals and day totals count only what
     * it finds, on every page. Another user's expenses with the same word count in none of them.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list6TotalsAndDaysFollowTheSearchOnEveryPage() throws Exception {
        for (int number = 0; number < 35; number++) {
            describe(insert("2026-12-10", "DINING", ADDED), "Swiggy order");
            describe(insert("2026-12-10", "DINING", ADDED), "Something else");
        }
        describe(insert("2026-12-09", "HEALTH", ADDED), "Swiggy medicines");
        describe(insert("2026-11-09", "DINING", ADDED), "Swiggy last month");
        UUID other = testData.createUser();
        UUID theirs = insert(other, "2026-12-10", "DINING", "900", "900", "0", null, ADDED);
        userTransaction.execute(other, () -> jdbcTemplate.update(
                "UPDATE expense SET description = 'Swiggy' WHERE id = ?", theirs));

        JsonNode first = list(DECEMBER + "&search=swiggy");
        JsonNode second = list(DECEMBER + "&search=swiggy&cursor=" + first.get("nextCursor").asString());

        assertThat(ids(first)).hasSize(30);
        assertThat(ids(second)).hasSize(6);
        assertThat(totals(first)).containsExactly("3600.00", "3600.00", "0.00");
        assertThat(totals(second)).containsExactly("3600.00", "3600.00", "0.00");
        assertThat(days(first)).containsExactly("2026-12-10 3500.00");
        assertThat(days(second)).containsExactly("2026-12-10 3500.00", "2026-12-09 100.00");
        assertThat(totals(list(DECEMBER + "&search=swiggy&category=HEALTH")))
                .containsExactly("100.00", "100.00", "0.00");
        assertThat(totals(list("?period=ALL_TIME&search=swiggy"))).containsExactly("3700.00", "3700.00", "0.00");
    }

    /**
     * For random amounts, descriptions and dates, the totals of a search equal the sum of the expenses on
     * all its pages, and each day's total the sum of those of that day.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list6Mon10TotalsEqualTheSumOfAllPages() throws Exception {
        Random random = new Random(170);
        for (int number = 0; number < 120; number++) {
            int paid = random.nextInt(100_000);
            int back = random.nextInt(paid + 1);
            UUID id = insert(userId, "2026-12-" + (10 + random.nextInt(4)), "OTHER", "1000",
                    BigDecimal.valueOf(paid, 2).toPlainString(), BigDecimal.valueOf(back, 2).toPlainString(),
                    back == 0 ? null : "PENDING", ADDED.plusSeconds(number));
            describe(id, random.nextBoolean() ? "Tea stall " + number : "Bus " + number);
        }

        BigDecimal mine = BigDecimal.ZERO;
        BigDecimal paid = BigDecimal.ZERO;
        BigDecimal pending = BigDecimal.ZERO;
        Map<String, BigDecimal> byDay = new LinkedHashMap<>();
        Map<String, String> daysShown = new LinkedHashMap<>();
        List<JsonNode> pages = new ArrayList<>();
        String cursor = "";
        while (cursor != null) {
            JsonNode page = list(DECEMBER + "&search=tea" + cursor);
            pages.add(page);
            for (JsonNode expense : page.get("expenses")) {
                BigDecimal own = new BigDecimal(expense.get("myExpenseAmount").asString());
                mine = mine.add(own);
                paid = paid.add(new BigDecimal(expense.get("paidAmount").asString()));
                pending = pending.add(new BigDecimal(expense.get("pendingBackAmount").asString()));
                byDay.merge(expense.get("date").asString(), own, BigDecimal::add);
            }
            page.get("days").forEach(day -> daysShown.put(day.get("date").asString(),
                    day.get("myExpenseAmount").asString()));
            cursor = page.get("nextCursor").isNull() ? null : "&cursor=" + page.get("nextCursor").asString();
        }

        assertThat(pages).hasSizeGreaterThan(1);
        for (JsonNode page : pages) {
            assertThat(totals(page)).containsExactly(mine.toPlainString(), paid.toPlainString(),
                    pending.toPlainString());
        }
        assertThat(daysShown).hasSameSizeAs(byDay);
        byDay.forEach((date, total) -> assertThat(daysShown.get(date)).isEqualTo(total.toPlainString()));
    }

    /**
     * A search of 200 characters is taken, also of characters that Java counts twice. A longer one, one
     * that the database cannot store and a second one are refused with a fixed text.
     *
     * @throws Exception if a request fails
     */
    @Test
    void list6ABadSearchIsRefused() throws Exception {
        assertThat(ids(list("?search=" + "a".repeat(200)))).isEmpty();
        assertThat(ids(list("?search=" + "%F0%9F%98%80".repeat(200)))).isEmpty();

        for (String query : List.of("search=" + "a".repeat(201), "search=sentvalue%00", "search=a&search=sentvalue",
                "search=&search=")) {
            JsonNode refusal = body(400, LocalHttp.get(port, EXPENSES + "?" + query, authorization));

            assertThat(refusal.get("code").asString()).isEqualTo("INVALID_REQUEST");
            assertThat(refusal.get("detail").asString()).doesNotContain("sentvalue", "aaa");
        }
    }

    /**
     * Sets the description of an expense of the test's user.
     *
     * @param id          the ID of the expense
     * @param description the description
     * @throws org.springframework.dao.DataAccessException if the database refuses the change
     */
    private void describe(UUID id, String description) {
        userTransaction.execute(userId,
                () -> jdbcTemplate.update("UPDATE expense SET description = ? WHERE id = ?", description, id));
    }

    /**
     * Gives the descriptions of the expenses of an answer.
     *
     * @param list the body of the answer
     * @return the descriptions, in the order of the list
     *
     * Throws no exceptions.
     */
    private static List<String> descriptions(JsonNode list) {
        List<String> descriptions = new ArrayList<>();
        list.get("expenses").forEach(expense -> descriptions.add(expense.get("description").asString()));
        return descriptions;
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
     * Asks for the list of the test's user and checks that it is given.
     *
     * @param query the parameters with their {@code ?}, or an empty string
     * @return the answer's body
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private JsonNode list(String query) throws IOException, InterruptedException {
        return body(200, LocalHttp.get(port, EXPENSES + query, authorization));
    }

    /**
     * Gives the IDs of the expenses of an answer.
     *
     * @param list the body of the answer
     * @return the IDs, in the order of the list
     *
     * Throws no exceptions.
     */
    private static List<UUID> ids(JsonNode list) {
        List<UUID> ids = new ArrayList<>();
        list.get("expenses").forEach(expense -> ids.add(UUID.fromString(expense.get("id").asString())));
        return ids;
    }

    /**
     * Gives the totals of an answer.
     *
     * @param list the body of the answer
     * @return my expense, total paid and pending back
     *
     * Throws no exceptions.
     */
    private static List<String> totals(JsonNode list) {
        JsonNode totals = list.get("totals");
        return List.of(totals.get("myExpenseAmount").asString(), totals.get("totalPaidAmount").asString(),
                totals.get("pendingBackAmount").asString());
    }

    /**
     * Gives the day totals of an answer.
     *
     * @param list the body of the answer
     * @return each day's date and total with a space between, in the order of the answer
     *
     * Throws no exceptions.
     */
    private static List<String> days(JsonNode list) {
        List<String> days = new ArrayList<>();
        list.get("days").forEach(day ->
                days.add(day.get("date").asString() + " " + day.get("myExpenseAmount").asString()));
        return days;
    }

    /**
     * Adds an expense of 100 rupees of the test's user.
     *
     * @param date     the expense date
     * @param category the code of the category
     * @param added    when the expense was added
     * @return its ID
     * @throws org.springframework.dao.DataAccessException if the database refuses the row
     */
    private UUID insert(String date, String category, Instant added) {
        return insert(userId, date, category, "100", "100", "0", null, added);
    }

    /**
     * Adds an expense straight to the database.
     *
     * @param user               the user who owns it
     * @param date               the expense date
     * @param category           the code of the category
     * @param billAmount         the amount of the bill
     * @param paidAmount         the amount paid
     * @param expectedBackAmount the amount expected back
     * @param repaymentStatus    the code of the repayment status, or null
     * @param added              when the expense was added
     * @return its ID
     * @throws org.springframework.dao.DataAccessException if the database refuses the row
     */
    private UUID insert(UUID user, String date, String category, String billAmount, String paidAmount,
            String expectedBackAmount, String repaymentStatus, Instant added) {
        UUID id = UUID.randomUUID();
        userTransaction.execute(user, () -> jdbcTemplate.update("""
                INSERT INTO expense (id, user_id, expense_date, description, payment_mode, bill_amount, paid_amount,
                                     expected_back_amount, repayment_status, category, category_source, created_at)
                VALUES (?, ?, ?::date, 'Test expense', 'UPI', ?::numeric, ?::numeric, ?::numeric, ?, ?, 'USER', ?)
                """, id, user, date, billAmount, paidAmount, expectedBackAmount, repaymentStatus, category,
                added.atOffset(ZoneOffset.UTC)));
        return id;
    }

    /**
     * What orders an expense in the list.
     *
     * @param date  the expense date
     * @param added when it was added
     * @param id    its ID
     */
    private record Row(LocalDate date, Instant added, UUID id) {
    }
}
