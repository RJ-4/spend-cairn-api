package io.github.rj_4.spendcairn.reporting.service;

import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.common.ClockConfig;
import io.github.rj_4.spendcairn.reporting.model.ComparisonDates;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Turns the months of a comparison into the days of each that count (ANA-3, ANA-4). "Today" is the date
 * in India.
 */
@Component
public class ComparisonResolver {

    private static final Pattern MONTH_FORM = Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])");

    private final Clock clock;

    /**
     * Creates the resolver.
     *
     * @param clock tells the time, from which today's date in India follows
     *
     * Throws no exceptions.
     */
    ComparisonResolver(Clock clock) {
        this.clock = clock;
    }

    /**
     * Gives the months and days of a comparison. A past month is compared in full with the other month in
     * full. The current month counts up to today, and the other month up to the same day number, or in
     * full if it is shorter.
     *
     * @param month the month to show as {@code yyyy-MM}, from 1900-01 to the current month, or null for the
     *              current month
     * @param with  the month to compare it with as {@code yyyy-MM}: the month before, or the same month of
     *              an earlier year, not before 1900-01. Null for the month before, which for 1900-01 is a
     *              month without expenses.
     * @return the months and their days
     * @throws ApiException 400 {@code INVALID_REQUEST} if a month is no such text or out of its range. The
     *                      text of the refusal repeats nothing.
     */
    public ComparisonDates resolve(String month, String with) {
        LocalDate today = ClockConfig.todayInIndia(clock);
        YearMonth current = YearMonth.from(today);
        YearMonth shown = month == null ? current : month(month);
        if (shown.isAfter(current)) {
            throw refused("The month must not be after the current one.");
        }
        YearMonth other = with == null ? shown.minusMonths(1) : month(with);
        boolean sameMonthOfEarlierYear = other.getMonth() == shown.getMonth() && other.isBefore(shown);
        if (with != null && !sameMonthOfEarlierYear && !other.equals(shown.minusMonths(1))) {
            throw refused("Compare with the month before, or the same month of an earlier year.");
        }
        boolean running = shown.equals(current);
        LocalDate to = running ? today : shown.atEndOfMonth();
        // A past month is whole on both sides, even if the other month is longer.
        int lastDay = running ? Math.min(today.getDayOfMonth(), other.lengthOfMonth()) : other.lengthOfMonth();
        return new ComparisonDates(shown, other, new DateRange(shown.atDay(1), to),
                new DateRange(other.atDay(1), other.atDay(lastDay)));
    }

    /**
     * Reads a month.
     *
     * @param text what was sent
     * @return the month
     * @throws ApiException 400 {@code INVALID_REQUEST} if it is not a month as {@code yyyy-MM}, or before
     *                      1900-01
     */
    private static YearMonth month(String text) {
        if (MONTH_FORM.matcher(text).matches()) {
            YearMonth month = YearMonth.parse(text);
            if (!month.isBefore(YearMonth.from(DateRange.EARLIEST_DATE))) {
                return month;
            }
        }
        throw refused("A month must be yyyy-MM, from 1900-01.");
    }

    /**
     * Makes the refusal of a month.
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
