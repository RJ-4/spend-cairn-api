package io.github.rj_4.spendcairn.reporting.dto.response;

/**
 * One category of the breakdown. Both numbers are text.
 *
 * @param category   the code of the category
 * @param amount     what its expenses add up to, with 2 decimals
 * @param percentage its share of the total, with 1 decimal, such as {@code 37.3}
 */
public record CategoryShareResponse(String category, String amount, String percentage) {
}
