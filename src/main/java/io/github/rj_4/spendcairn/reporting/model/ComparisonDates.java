package io.github.rj_4.spendcairn.reporting.model;

import java.time.YearMonth;

/**
 * The two months of a comparison and the days of each that count (ANA-3, ANA-4).
 *
 * @param month     the month that is shown
 * @param with      the month it is compared with
 * @param range     the days of the month that is shown
 * @param withRange the days of the other month
 */
public record ComparisonDates(YearMonth month, YearMonth with, DateRange range, DateRange withRange) {
}
