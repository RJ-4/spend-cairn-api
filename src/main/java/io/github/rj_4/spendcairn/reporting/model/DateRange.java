package io.github.rj_4.spendcairn.reporting.model;

import java.time.LocalDate;

/**
 * The days of a period.
 *
 * @param from the first day, included
 * @param to   the last day, included
 */
public record DateRange(LocalDate from, LocalDate to) {
}
