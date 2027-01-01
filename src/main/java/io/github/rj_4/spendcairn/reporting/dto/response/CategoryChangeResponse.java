package io.github.rj_4.spendcairn.reporting.dto.response;

/**
 * One category of the comparison. Amounts are text with 2 decimals, and the percentage text with 1.
 *
 * @param category   the code of the category
 * @param amount     its amount in the shown month
 * @param withAmount its amount in the other month
 * @param change     {@code amount} less {@code withAmount}, with a {@code -} if negative
 * @param percentage the change as a share of {@code withAmount}, or null if that is 0
 */
public record CategoryChangeResponse(String category, String amount, String withAmount, String change,
        String percentage) {
}
