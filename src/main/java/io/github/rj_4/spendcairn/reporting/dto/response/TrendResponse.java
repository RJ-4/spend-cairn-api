package io.github.rj_4.spendcairn.reporting.dto.response;

import java.time.LocalDate;
import java.util.List;

/**
 * The answer of the trend.
 *
 * @param month      the chosen month as {@code yyyy-MM}
 * @param from       its first day
 * @param to         its last day, or today in the current month
 * @param days       every day from {@code from} to {@code to}
 * @param dayTotals  the total of those days
 * @param months     every month of the year, up to the current one
 * @param yearTotals the total of those months
 */
public record TrendResponse(String month, LocalDate from, LocalDate to, List<DayAmountsResponse> days,
        AmountsResponse dayTotals, List<MonthAmountsResponse> months, AmountsResponse yearTotals) {
}
