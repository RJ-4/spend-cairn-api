package io.github.rj_4.spendcairn.reporting.service;

import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.reporting.model.ComparisonDates;
import io.github.rj_4.spendcairn.reporting.model.DateRange;
import java.time.LocalDate;
import java.time.YearMonth;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Turns the months of a comparison into the days of each that count (ANA-3, ANA-4). {@link PeriodResolver}
 * reads the months and tells what "today" is.
 */
@Component
public class ComparisonResolver {

    private final PeriodResolver periodResolver;

    /**
     * Creates the resolver.
     *
     * @param periodResolver reads a month and gives its days so far
     *
     * Throws no exceptions.
     */
    ComparisonResolver(PeriodResolver periodResolver) {
        this.periodResolver = periodResolver;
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
        YearMonth shown = periodResolver.month(month);
        // The month before 1900-01 is not sent, so it does not go through the check of a sent month.
        YearMonth other = with == null ? shown.minusMonths(1) : periodResolver.month(with);
        boolean sameMonthOfEarlierYear = other.getMonth() == shown.getMonth() && other.isBefore(shown);
        if (with != null && !sameMonthOfEarlierYear && !other.equals(shown.minusMonths(1))) {
            throw refused("Compare with the month before, or the same month of an earlier year.");
        }
        DateRange range = periodResolver.monthDays(shown);
        // A past month is whole on both sides, even if the other month is longer. The current one ends today.
        int lastDay = shown.equals(periodResolver.month(null))
                ? Math.min(range.to().getDayOfMonth(), other.lengthOfMonth()) : other.lengthOfMonth();
        return new ComparisonDates(shown, other, range, new DateRange(other.atDay(1), other.atDay(lastDay)));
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
