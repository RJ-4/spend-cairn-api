package io.github.rj_4.spendcairn.collection.dto.response;

import java.time.LocalDate;
import java.util.List;

/**
 * The list of collections.
 *
 * @param from         the first day of the period
 * @param to           its last day
 * @param count        the collections in all sections
 * @param sectioned    whether the sections are years
 * @param expenseYears the years with an expense in any collection
 * @param sections     the collections
 */
public record CollectionListResponse(LocalDate from, LocalDate to, int count, boolean sectioned,
        List<Integer> expenseYears, List<CollectionSectionResponse> sections) {
}
