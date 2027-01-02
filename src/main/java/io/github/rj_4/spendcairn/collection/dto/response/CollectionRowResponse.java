package io.github.rj_4.spendcairn.collection.dto.response;

import java.time.LocalDate;
import java.util.UUID;

/**
 * A collection in the list.
 *
 * @param id                    its ID
 * @param name                  its name
 * @param expenseCount          how many expenses it has
 * @param firstDate             the date of the earliest one, or null
 * @param lastDate              the date of the latest one, or null
 * @param myExpenseAmount       the sum of the own expense of all of them
 * @param periodMyExpenseAmount the sum of those in the period, if some are outside it, otherwise null
 */
public record CollectionRowResponse(UUID id, String name, long expenseCount, LocalDate firstDate,
        LocalDate lastDate, String myExpenseAmount, String periodMyExpenseAmount) {
}
