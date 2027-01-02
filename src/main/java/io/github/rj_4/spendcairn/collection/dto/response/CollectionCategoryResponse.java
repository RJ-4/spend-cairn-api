package io.github.rj_4.spendcairn.collection.dto.response;

/**
 * The own expense of one category in a collection.
 *
 * @param category the code of the category
 * @param amount   the sum, as text with 2 decimals
 */
public record CollectionCategoryResponse(String category, String amount) {
}
