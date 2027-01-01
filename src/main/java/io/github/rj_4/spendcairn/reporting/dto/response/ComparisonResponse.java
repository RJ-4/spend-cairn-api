package io.github.rj_4.spendcairn.reporting.dto.response;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/**
 * The answer of the comparison. Months are written as {@code yyyy-MM}.
 *
 * @param month          the month that is shown
 * @param with           the month it is compared with
 * @param from           the first day that counts of the month
 * @param to             the last day that counts of the month
 * @param withFrom       the first day that counts of the other month
 * @param withTo         the last day that counts of the other month
 * @param hasEarlierData false only if the user has no expense from {@code withFrom} to {@code withTo}
 * @param otherYears     the same month of earlier years in which the user has an expense, newest first
 * @param myExpenses     the view "My expenses" (ANA-6)
 * @param totalPaid      the view "Total paid"
 */
public record ComparisonResponse(YearMonth month, YearMonth with, LocalDate from, LocalDate to, LocalDate withFrom,
        LocalDate withTo, boolean hasEarlierData, List<YearMonth> otherYears, ComparisonViewResponse myExpenses,
        ComparisonViewResponse totalPaid) {
}
