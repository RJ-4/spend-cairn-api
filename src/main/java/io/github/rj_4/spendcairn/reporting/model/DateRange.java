package io.github.rj_4.spendcairn.reporting.model;

import java.time.LocalDate;

/**
 * The days of a period.
 *
 * @param from the first day, included
 * @param to   the last day, included
 */
public record DateRange(LocalDate from, LocalDate to) {

    /** The earliest day an expense can have. The period "All time" starts on it. */
    public static final LocalDate EARLIEST_DATE = LocalDate.of(1900, 1, 1);
}
