package io.github.rj_4.spendcairn.collection.dto.response;

import java.util.List;

/**
 * A part of the list of collections.
 *
 * @param year        the year of its collections, or null
 * @param collections the collections
 */
public record CollectionSectionResponse(Integer year, List<CollectionRowResponse> collections) {
}
