package io.github.rj_4.spendcairn.collection.model;

import java.time.LocalDate;
import java.util.List;

/**
 * The collections of a period (COL-5 to COL-9).
 *
 * @param from         the first day of the period
 * @param to           its last day
 * @param count        the collections in all sections
 * @param sectioned    whether the sections are years
 * @param expenseYears the years with an expense in any collection, newest first
 * @param sections     the collections, in one or more parts
 */
public record CollectionList(LocalDate from, LocalDate to, int count, boolean sectioned, List<Integer> expenseYears,
        List<CollectionSection> sections) {
}
