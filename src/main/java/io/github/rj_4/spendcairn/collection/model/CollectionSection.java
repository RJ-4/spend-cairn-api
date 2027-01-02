package io.github.rj_4.spendcairn.collection.model;

import java.util.List;

/**
 * A part of the list of collections.
 *
 * @param year        the year of the latest expense of its collections, or null if the list has no years here
 * @param collections the collections, in the order asked for
 */
public record CollectionSection(Integer year, List<CollectionRow> collections) {
}
