package io.github.rj_4.spendcairn.reporting.model;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/**
 * What the trend shows of a month (ANA-2), in both views (ANA-6).
 *
 * @param month      the chosen month
 * @param from       its first day
 * @param to         its last day, or today in the current month
 * @param days       every day from {@code from} to {@code to}, also those with nothing spent
 * @param dayTotals  the total of those days
 * @param months     every month of the chosen month's year, up to the current one, also those with nothing spent
 * @param yearTotals the total of those months
 */
public record Trend(YearMonth month, LocalDate from, LocalDate to, List<DayAmounts> days, ViewAmounts dayTotals,
        List<MonthAmounts> months, ViewAmounts yearTotals) {
}
