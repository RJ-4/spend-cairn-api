package io.github.rj_4.spendcairn.reporting.dto.response;

/**
 * The amount of one category of the home summary. The amount is text with 2 decimals.
 *
 * @param category the code of the category
 * @param amount   what its expenses add up to in the view of the list that holds this entry
 */
public record CategoryAmountResponse(String category, String amount) {
}
