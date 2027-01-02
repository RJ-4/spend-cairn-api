package io.github.rj_4.spendcairn.reporting.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * What the expenses of one collection come to, of all dates and of a period.
 *
 * @param expenseCount          how many expenses it has
 * @param firstDate             the date of the earliest one
 * @param lastDate              the date of the latest one
 * @param myExpenseAmount       the sum of their own expense
 * @param periodExpenseCount    how many of them are in the period
 * @param periodMyExpenseAmount the sum of their own expense, 0 without any
 */
public record CollectionAmounts(long expenseCount, LocalDate firstDate, LocalDate lastDate,
        BigDecimal myExpenseAmount, long periodExpenseCount, BigDecimal periodMyExpenseAmount) {
}
