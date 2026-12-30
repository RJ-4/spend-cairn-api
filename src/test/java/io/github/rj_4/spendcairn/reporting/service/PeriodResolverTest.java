package io.github.rj_4.spendcairn.reporting.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The days of each period (spec section 3.3), which the list (LIST-2) and the home summary (HOME-1) take.
 * "Today" is the date in India, so each test states a time in UTC.
 */
class PeriodResolverTest {

    /**
     * The examples of the table of spec section 3.3, on 23 December 2026.
     *
     * @param period the code of the period
     * @param from   the first day
     * @param to     the last day
     *
     * Throws no exceptions.
     */
    @ParameterizedTest
    @CsvSource({
        "WEEK, 2026-12-21, 2026-12-27",
        "CURRENT_MONTH, 2026-12-01, 2026-12-23",
        "PREVIOUS_MONTH, 2026-11-01, 2026-11-30",
        "CURRENT_YEAR, 2026-01-01, 2026-12-23",
        "LAST_YEAR, 2025-01-01, 2025-12-31",
        "ALL_TIME, 1900-01-01, 2026-12-23"
    })
    void list2EachPeriodMeansWhatTheSpecificationSays(String period, LocalDate from, LocalDate to) {
        assertThat(at("2026-12-23T06:00:00Z").resolve(period, null, null)).isEqualTo(new DateRange(from, to));
    }

    /**
     * Month ends, the month before, 29 February, and the first and last day of a year and of a week.
     * Noon in India on the given day.
     *
     * @param today  the date in India
     * @param period the code of the period
     * @param from   the first day
     * @param to     the last day
     *
     * Throws no exceptions.
     */
    @ParameterizedTest
    @CsvSource({
        // Month ends.
        "2026-01-31, CURRENT_MONTH, 2026-01-01, 2026-01-31",
        "2026-04-30, CURRENT_MONTH, 2026-04-01, 2026-04-30",
        "2026-02-28, CURRENT_MONTH, 2026-02-01, 2026-02-28",
        "2026-05-01, CURRENT_MONTH, 2026-05-01, 2026-05-01",
        // The month before January is December of the year before.
        "2026-01-01, PREVIOUS_MONTH, 2025-12-01, 2025-12-31",
        "2026-01-31, PREVIOUS_MONTH, 2025-12-01, 2025-12-31",
        // The month before March is February, with 29 days in a leap year.
        "2028-03-01, PREVIOUS_MONTH, 2028-02-01, 2028-02-29",
        "2028-03-31, PREVIOUS_MONTH, 2028-02-01, 2028-02-29",
        "2026-03-01, PREVIOUS_MONTH, 2026-02-01, 2026-02-28",
        "2026-03-31, PREVIOUS_MONTH, 2026-02-01, 2026-02-28",
        // From the 31st of a month, also when the month before is shorter.
        "2026-05-31, PREVIOUS_MONTH, 2026-04-01, 2026-04-30",
        "2026-08-31, PREVIOUS_MONTH, 2026-07-01, 2026-07-31",
        "2026-12-31, PREVIOUS_MONTH, 2026-11-01, 2026-11-30",
        // 29 February.
        "2028-02-29, CURRENT_MONTH, 2028-02-01, 2028-02-29",
        "2028-02-29, PREVIOUS_MONTH, 2028-01-01, 2028-01-31",
        "2028-02-29, LAST_YEAR, 2027-01-01, 2027-12-31",
        // The first and last day of a year.
        "2026-01-01, CURRENT_YEAR, 2026-01-01, 2026-01-01",
        "2026-01-01, LAST_YEAR, 2025-01-01, 2025-12-31",
        "2026-12-31, CURRENT_YEAR, 2026-01-01, 2026-12-31",
        // A week runs from Monday to Sunday, also over the end of a year.
        "2026-12-21, WEEK, 2026-12-21, 2026-12-27",
        "2026-12-27, WEEK, 2026-12-21, 2026-12-27",
        "2026-12-31, WEEK, 2026-12-28, 2027-01-03",
        "2027-01-03, WEEK, 2026-12-28, 2027-01-03"
    })
    void list2TheEndsOfMonthsAndYears(LocalDate today, String period, LocalDate from, LocalDate to) {
        assertThat(at(today + "T06:30:00Z").resolve(period, null, null)).isEqualTo(new DateRange(from, to));
    }

    /**
     * The day turns at midnight in India, which is 18:30 in UTC on the day before.
     *
     * @param time   the time in UTC
     * @param period the code of the period
     * @param from   the first day
     * @param to     the last day
     *
     * Throws no exceptions.
     */
    @ParameterizedTest
    @CsvSource({
        "2026-03-31T18:29:59.999999Z, CURRENT_MONTH, 2026-03-01, 2026-03-31",
        "2026-03-31T18:29:59Z, CURRENT_MONTH, 2026-03-01, 2026-03-31",
        "2026-03-31T18:30:00Z, CURRENT_MONTH, 2026-04-01, 2026-04-01",
        "2026-03-31T18:29:59Z, PREVIOUS_MONTH, 2026-02-01, 2026-02-28",
        "2026-03-31T18:30:00Z, PREVIOUS_MONTH, 2026-03-01, 2026-03-31",
        "2026-12-31T18:29:59Z, CURRENT_YEAR, 2026-01-01, 2026-12-31",
        "2026-12-31T18:30:00Z, CURRENT_YEAR, 2027-01-01, 2027-01-01",
        "2026-12-31T18:29:59Z, ALL_TIME, 1900-01-01, 2026-12-31",
        "2026-12-31T18:30:00Z, ALL_TIME, 1900-01-01, 2027-01-01",
        // Sunday night turns into the Monday of the next week.
        "2026-12-27T18:29:59Z, WEEK, 2026-12-21, 2026-12-27",
        "2026-12-27T18:30:00Z, WEEK, 2026-12-28, 2027-01-03"
    })
    void list2TodayTurnsAtMidnightInIndia(String time, String period, LocalDate from, LocalDate to) {
        assertThat(at(time).resolve(period, null, null)).isEqualTo(new DateRange(from, to));
    }

    /**
     * Without a period, the list takes the current month.
     *
     * @param period nothing
     *
     * Throws no exceptions.
     */
    @ParameterizedTest
    @NullSource
    void list2NoPeriodMeansTheCurrentMonth(String period) {
        assertThat(at("2026-12-23T06:00:00Z").resolve(period, null, null))
                .isEqualTo(new DateRange(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 23)));
    }

    /**
     * The week, month or year before the current one is the whole of it: a week from Monday to Sunday, a
     * month and a year to their last day. Noon in India on the given day.
     *
     * @param today  the date in India
     * @param period the code of the period, or null
     * @param back   how far back
     * @param from   the first day
     * @param to     the last day
     *
     * Throws no exceptions.
     */
    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
        "2026-12-23, WEEK, 1, 2026-12-14, 2026-12-20",
        "2027-01-03, WEEK, 1, 2026-12-21, 2026-12-27",
        "2028-03-06, WEEK, 1, 2028-02-28, 2028-03-05",
        "2026-03-31, CURRENT_MONTH, 1, 2026-02-01, 2026-02-28",
        "2028-03-31, CURRENT_MONTH, 1, 2028-02-01, 2028-02-29",
        "2026-02-28, CURRENT_MONTH, 1, 2026-01-01, 2026-01-31",
        "2026-01-15, CURRENT_MONTH, 1, 2025-12-01, 2025-12-31",
        "2026-12-23, CURRENT_MONTH, 0012, 2025-12-01, 2025-12-31",
        "2026-12-23, null, 1, 2026-11-01, 2026-11-30",
        "2028-02-29, CURRENT_YEAR, 1, 2027-01-01, 2027-12-31",
        "2026-12-23, CURRENT_YEAR, 2, 2024-01-01, 2024-12-31",
        // The furthest that can be asked for: a date has no year before 0000.
        "2026-12-23, CURRENT_YEAR, 2026, 0000-01-01, 0000-12-31",
        "2026-12-23, CURRENT_MONTH, 9999, 1193-09-01, 1193-09-30"
    })
    void home1AnEarlierPeriodIsTheWholeOfIt(LocalDate today, String period, String back, LocalDate from,
            LocalDate to) {
        assertThat(at(today + "T06:30:00Z").resolve(period, null, null, back)).isEqualTo(new DateRange(from, to));
    }

    /**
     * With 0 back, a week, month and year have the days that the list takes.
     *
     * @param period the code of the period, or null
     *
     * Throws no exceptions.
     */
    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"WEEK", "CURRENT_MONTH", "CURRENT_YEAR", "null"})
    void home1ZeroBackIsTheCurrentPeriodOfTheList(String period) {
        PeriodResolver resolver = at("2026-12-23T06:00:00Z");

        assertThat(resolver.resolve(period, null, null, "0")).isEqualTo(resolver.resolve(period, null, null));
        assertThat(resolver.resolve(period, null, null, null)).isEqualTo(resolver.resolve(period, null, null));
    }

    /**
     * Moving back starts from today in India, which turns at 18:30 in UTC.
     *
     * @param time the time in UTC
     * @param from the first day of the month before
     * @param to   its last day
     *
     * Throws no exceptions.
     */
    @ParameterizedTest
    @CsvSource({
        "2026-03-31T18:29:59Z, 2026-02-01, 2026-02-28",
        "2026-03-31T18:30:00Z, 2026-03-01, 2026-03-31"
    })
    void home1MovingBackStartsFromTodayInIndia(String time, LocalDate from, LocalDate to) {
        assertThat(at(time).resolve("CURRENT_MONTH", null, null, "1")).isEqualTo(new DateRange(from, to));
    }

    /**
     * Only a week, a month and a year can be moved back, by 1 to 4 digits, and not to a year before 0000.
     *
     * @param period the code of the period, or null
     * @param back   what was sent
     *
     * Throws no exceptions.
     */
    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
        "PREVIOUS_MONTH, 0",
        "PREVIOUS_MONTH, 1",
        "LAST_YEAR, 1",
        "ALL_TIME, 0",
        "ALL_TIME, 1",
        "CUSTOM, 0",
        "WEEK, ''",
        "WEEK, -1",
        "WEEK, +1",
        "WEEK, 1.0",
        "WEEK, ' 1'",
        "WEEK, one",
        "WEEK, 10000",
        "WEEK, 00000",
        "WEEK, '1,1'",
        // Digits of another script.
        "WEEK, \u0661",
        "CURRENT_YEAR, 2027",
        "CURRENT_YEAR, 9999"
    })
    void home1AWrongBackIsRefused(String period, String back) {
        assertThatThrownBy(() -> at("2026-12-23T06:00:00Z").resolve(period, null, null, back))
                .isInstanceOfSatisfying(ApiException.class, refusal -> {
                    assertThat(refusal.status().value()).isEqualTo(400);
                    assertThat(refusal.code()).isEqualTo("INVALID_REQUEST");
                });
    }

    /**
     * A custom period takes its two days, both included, also a single day and years that no expense
     * has.
     *
     * @param from the first day
     * @param to   the last day
     *
     * Throws no exceptions.
     */
    @ParameterizedTest
    @CsvSource({
        "2026-01-15, 2026-02-20",
        "2028-02-29, 2028-02-29",
        "0000-01-01, 9999-12-31",
        // A day in the future is no fault of a period.
        "2030-01-01, 2030-01-02"
    })
    void list2ACustomPeriodTakesBothDays(String from, String to) {
        assertThat(at("2026-12-23T06:00:00Z").resolve("CUSTOM", from, to))
                .isEqualTo(new DateRange(LocalDate.parse(from), LocalDate.parse(to)));
    }

    /**
     * A period that does not exist is refused, also one written in another way.
     *
     * @param period what was sent
     *
     * Throws no exceptions.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", " ", "week", "WEEK ", "MONTH", "WEEK,WEEK", "1",
        // Periods that the list had before.
        "TODAY", "LAST_12_MONTHS", "CURRENT_FINANCIAL_YEAR", "LAST_FINANCIAL_YEAR"})
    void list2AnUnknownPeriodIsRefused(String period) {
        assertRefused(period, null, null);
    }

    /**
     * A custom period needs two real dates in order, and no other period takes one.
     *
     * @param period the code of the period, or null
     * @param from   the first day, or null
     * @param to     the last day, or null
     *
     * Throws no exceptions.
     */
    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
        "CUSTOM, null, null",
        "CUSTOM, 2026-01-01, null",
        "CUSTOM, null, 2026-01-01",
        "CUSTOM, 2026-01-02, 2026-01-01",
        "CUSTOM, 2026-02-30, 2026-03-01",
        "CUSTOM, 2027-02-29, 2027-03-01",
        "CUSTOM, 2026-13-01, 2026-12-31",
        "CUSTOM, 2026-1-1, 2026-12-31",
        "CUSTOM, 2026-01-01T00:00, 2026-12-31",
        "CUSTOM, +999999999-12-31, +999999999-12-31",
        "CUSTOM, 999999999-12-31, 999999999-12-31",
        "CUSTOM, -0001-01-01, 2026-12-31",
        "CUSTOM, 2026-01-01, +10000-01-01",
        "CUSTOM, '', 2026-12-31",
        "PREVIOUS_MONTH, 2026-01-01, null",
        "LAST_YEAR, null, 2026-01-01",
        "ALL_TIME, 2026-01-01, null",
        "ALL_TIME, null, 2026-01-01",
        "null, 2026-01-01, 2026-01-02"
    })
    void list2WrongDatesAreRefused(String period, String from, String to) {
        assertRefused(period, from, to);
    }

    /**
     * The text of a refusal repeats nothing that was sent.
     *
     * Throws no exceptions.
     */
    @Test
    void sec6ARefusalRepeatsNothing() {
        assertThatThrownBy(() -> at("2026-12-23T06:00:00Z").resolve("sentPeriod", "sentFrom", "sentTo"))
                .hasMessage("Not a known period.");
        assertThatThrownBy(() -> at("2026-12-23T06:00:00Z").resolve("CUSTOM", "sentFrom", "sentTo"))
                .hasMessage("A custom period needs two dates as yyyy-MM-dd.");
    }

    /**
     * Checks that a period is refused as a bad request.
     *
     * @param period the code of the period, or null
     * @param from   the first day, or null
     * @param to     the last day, or null
     * @throws AssertionError if it is not refused with 400 {@code INVALID_REQUEST}
     */
    private static void assertRefused(String period, String from, String to) {
        assertThatThrownBy(() -> at("2026-12-23T06:00:00Z").resolve(period, from, to))
                .isInstanceOfSatisfying(ApiException.class, refusal -> {
                    assertThat(refusal.status().value()).isEqualTo(400);
                    assertThat(refusal.code()).isEqualTo("INVALID_REQUEST");
                });
    }

    /**
     * Makes a resolver whose clock stands at a time.
     *
     * @param time the time in UTC, as ISO 8601
     * @return the resolver
     * @throws java.time.format.DateTimeParseException if the text is no time
     */
    private static PeriodResolver at(String time) {
        return new PeriodResolver(Clock.fixed(Instant.parse(time), ZoneOffset.UTC));
    }
}
