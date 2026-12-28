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
        Period known = period == null ? Period.CURRENT_MONTH : period(period);
        if (known != Period.CUSTOM && (from != null || to != null)) {
            throw refused("Dates are allowed only with a custom period.");
        }
        LocalDate today = ClockConfig.todayInIndia(clock);
        // The financial year starts on 1 April.
        LocalDate financialYear = LocalDate.of(
                today.getMonth().getValue() >= Month.APRIL.getValue() ? today.getYear() : today.getYear() - 1,
                Month.APRIL, 1);
        return switch (known) {
            case TODAY -> new DateRange(today, today);
            case WEEK -> {
                LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                yield new DateRange(monday, monday.plusDays(6));
            }
            case CURRENT_MONTH -> new DateRange(today.withDayOfMonth(1), today);
            case CURRENT_YEAR -> new DateRange(today.withDayOfYear(1), today);
            case LAST_YEAR -> new DateRange(LocalDate.of(today.getYear() - 1, Month.JANUARY, 1),
                    LocalDate.of(today.getYear() - 1, Month.DECEMBER, 31));
            // A year before 29 February is 28 February, so that period starts on 1 March.
            case LAST_12_MONTHS -> new DateRange(today.minusYears(1).plusDays(1), today);
            case CURRENT_FINANCIAL_YEAR -> new DateRange(financialYear, today);
            case LAST_FINANCIAL_YEAR -> new DateRange(financialYear.minusYears(1), financialYear.minusDays(1));
            case CUSTOM -> custom(from, to);
        };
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
