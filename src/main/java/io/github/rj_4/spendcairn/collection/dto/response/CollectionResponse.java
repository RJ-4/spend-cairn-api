package io.github.rj_4.spendcairn.collection.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A collection as the API gives it.
 *
 * @param id           its ID
 * @param name         its name
 * @param expenseCount how many expenses it has
 * @param firstDate    the date of the earliest one, or null
 * @param lastDate     the date of the latest one, or null
 * @param totals       the three totals
 * @param categories   the own expense of each category, largest first
 */
public record CollectionResponse(UUID id, String name, long expenseCount, LocalDate firstDate, LocalDate lastDate,
        CollectionTotalsResponse totals, List<CollectionCategoryResponse> categories) {
}
