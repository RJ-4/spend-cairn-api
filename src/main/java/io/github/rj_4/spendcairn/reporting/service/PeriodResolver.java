package io.github.rj_4.spendcairn.reporting.service;

import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.common.ClockConfig;
import io.github.rj_4.spendcairn.reporting.enums.Period;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Turns the name of a period into its first and last day, as the table of spec section 3.3 says.
 * "Today" is the date in India.
 */
@Component
public class PeriodResolver {

    private static final Pattern DATE_FORM = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");

    private static final Pattern MONTH_FORM = Pattern.compile("[0-9]{4}-[0-9]{2}");

    private static final Pattern BACK_FORM = Pattern.compile("[0-9]{1,4}");

    private final Clock clock;

    /**
     * Creates the resolver.
     *
     * @param clock tells the time, from which today's date in India follows
     *
     * Throws no exceptions.
     */
    PeriodResolver(Clock clock) {
        this.clock = clock;
    }

    /**
     * Gives the days of a period.
     *
     * @param period the code of the period as the caller wrote it, or null for the current month
     * @param from   the first day of a custom period as {@code yyyy-MM-dd}, or null
     * @param to     the last day of a custom period as {@code yyyy-MM-dd}, or null
     * @return the first and the last day, both included
     * @throws ApiException 400 {@code INVALID_REQUEST} if the code is unknown, if a custom period lacks
     *                      one of its days, has one that is no date or starts after it ends, or if a day
     *                      is given with another period. The text of the refusal repeats nothing.
     */
    public DateRange resolve(String period, String from, String to) {
        return resolve(period, from, to, null);
    }

    /**
     * Gives the days of a period, or of a week, month or year before the current one.
     *
     * @param period the code of the period as the caller wrote it, or null for the current month
     * @param from   the first day of a custom period as {@code yyyy-MM-dd}, or null
     * @param to     the last day of a custom period as {@code yyyy-MM-dd}, or null
     * @param back   how many weeks, months or years before the current one, as 1 to 4 digits, or null.
     *               Allowed only with {@code WEEK}, {@code CURRENT_MONTH} and {@code CURRENT_YEAR}.
     * @return the first and the last day, both included. With 0 or no {@code back}, the current month and
     *         year end today. Above 0, the whole week (Monday to Sunday), month or year.
     * @throws ApiException 400 {@code INVALID_REQUEST} as {@link #resolve(String, String, String)} says,
     *                      and if {@code back} is not 1 to 4 digits, is given with another period, or
     *                      leads to a year before 0000. The text of the refusal repeats nothing.
     */
    public DateRange resolve(String period, String from, String to, String back) {
        Period known = period == null ? Period.CURRENT_MONTH : period(period);
        if (known != Period.CUSTOM && (from != null || to != null)) {
            throw refused("Dates are allowed only with a custom period.");
        }
        int steps = back == null ? 0 : steps(known, back);
        LocalDate today = ClockConfig.todayInIndia(clock);
        DateRange range = switch (known) {
            case WEEK -> {
                LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(steps);
                yield new DateRange(monday, monday.plusDays(6));
            }
            case CURRENT_MONTH -> {
                LocalDate first = today.withDayOfMonth(1).minusMonths(steps);
                yield new DateRange(first, steps == 0 ? today : first.with(TemporalAdjusters.lastDayOfMonth()));
            }
            case PREVIOUS_MONTH -> {
                LocalDate first = today.withDayOfMonth(1).minusMonths(1);
                yield new DateRange(first, first.with(TemporalAdjusters.lastDayOfMonth()));
            }
            case CURRENT_YEAR -> {
                LocalDate first = today.withDayOfYear(1).minusYears(steps);
                yield new DateRange(first, steps == 0 ? today : first.with(TemporalAdjusters.lastDayOfYear()));
            }
            case LAST_YEAR -> new DateRange(LocalDate.of(today.getYear() - 1, Month.JANUARY, 1),
                    LocalDate.of(today.getYear() - 1, Month.DECEMBER, 31));
            case ALL_TIME -> new DateRange(DateRange.EARLIEST_DATE, today);
            case CUSTOM -> custom(from, to);
        };
        // A date has a year of 4 digits, and PostgreSQL cannot take one that is thousands of years before.
        if (range.from().getYear() < 0) {
            throw refused("The period is too far back.");
        }
        return range;
    }

    /**
     * Reads a month of the analysis screen.
     *
     * @param text the month as {@code yyyy-MM}, or null for the current month in India
     * @return the month
     * @throws ApiException 400 {@code INVALID_REQUEST} if it is not a month as {@code yyyy-MM}, or is before
     *                      1900-01 or after the current month. The text of the refusal repeats nothing.
     */
    public YearMonth month(String text) {
        YearMonth current = YearMonth.from(ClockConfig.todayInIndia(clock));
        if (text == null) {
            return current;
        }
        if (MONTH_FORM.matcher(text).matches()) {
            try {
                YearMonth month = YearMonth.parse(text);
                if (!month.isBefore(YearMonth.from(DateRange.EARLIEST_DATE)) && !month.isAfter(current)) {
                    return month;
                }
            } catch (DateTimeException noSuchMonth) {
                // Answered below, as text of another form is.
            }
        }
        throw refused("A month must be yyyy-MM, from 1900-01 to the current one.");
    }

    /**
     * Gives the days of a month that has begun.
     *
     * @param month the month, not after the current one
     * @return its first and last day. The current month ends today.
     *
     * Throws no exceptions.
     */
    public DateRange monthDays(YearMonth month) {
        return upToToday(month.atDay(1), month.atEndOfMonth());
    }

    /**
     * Gives the days of the year of a month that has begun.
     *
     * @param month the month, not after the current one
     * @return the first and last day of its year. The current year ends today.
     *
     * Throws no exceptions.
     */
    public DateRange yearDays(YearMonth month) {
        LocalDate first = LocalDate.of(month.getYear(), Month.JANUARY, 1);
        return upToToday(first, first.with(TemporalAdjusters.lastDayOfYear()));
    }

    /**
     * Ends a range that has begun at today, if it would end later.
     *
     * @param first its first day, not after today
     * @param last  its last day
     * @return the days up to the earlier of {@code last} and today
     *
     * Throws no exceptions.
     */
    private DateRange upToToday(LocalDate first, LocalDate last) {
        LocalDate today = ClockConfig.todayInIndia(clock);
        return new DateRange(first, last.isAfter(today) ? today : last);
    }

    /**
     * Reads how far back a week, month or year is asked for.
     *
     * @param period the period it was sent with
     * @param back   what was sent
     * @return the number of weeks, months or years, from 0
     * @throws ApiException 400 {@code INVALID_REQUEST} if the period has no earlier one to move to, or if
     *                      the text is not 1 to 4 digits
     */
    private static int steps(Period period, String back) {
        if (period != Period.WEEK && period != Period.CURRENT_MONTH && period != Period.CURRENT_YEAR) {
            throw refused("Moving back is allowed only with a week, a month or a year.");
        }
        if (!BACK_FORM.matcher(back).matches()) {
            throw refused("How far back must be 1 to 4 digits.");
        }
        return Integer.parseInt(back);
    }

    /**
     * Finds the period that was named, written exactly as its code.
     *
     * @param code what was sent
     * @return the period
     * @throws ApiException 400 {@code INVALID_REQUEST} if no period has this code
     */
    private static Period period(String code) {
        for (Period period : Period.values()) {
            if (period.name().equals(code)) {
                return period;
            }
        }
        throw refused("Not a known period.");
    }

    /**
     * Reads the two days of a custom period.
     *
     * @param from the first day, or null
     * @param to   the last day, or null
     * @return the days
     * @throws ApiException 400 {@code INVALID_REQUEST} if a day is missing or no date, or if the first
     *                      is after the last
     */
    private static DateRange custom(String from, String to) {
        LocalDate first = date(from);
        LocalDate last = date(to);
        if (first.isAfter(last)) {
            throw refused("The first date must not be after the last one.");
        }
        return new DateRange(first, last);
    }

    /**
     * Reads one day of a custom period.
     *
     * @param text what was sent, or null
     * @return the date, with a year of 4 digits
     * @throws ApiException 400 {@code INVALID_REQUEST} if it is missing or not a date as
     *                      {@code yyyy-MM-dd}
     */
    private static LocalDate date(String text) {
        if (text != null && DATE_FORM.matcher(text).matches()) {
            try {
                return LocalDate.parse(text);
            } catch (DateTimeException noSuchDay) {
                // Answered below, as text of another form is.
            }
        }
        throw refused("A custom period needs two dates as yyyy-MM-dd.");
    }

    /**
     * Makes the refusal of a period.
     *
     * @param detail a fixed sentence, which repeats nothing that was sent
     * @return the refusal
     *
     * Throws no exceptions.
     */
    private static ApiException refused(String detail) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", detail);
    }
}
