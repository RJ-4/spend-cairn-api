package io.github.rj_4.spendcairn.reporting.model;

import java.math.BigDecimal;

/**
 * One category of the comparison in one view (ANA-3). Amounts are in rupees.
 *
 * @param category   the code of the category
 * @param amount     what its expenses of the shown month add up to
 * @param withAmount what those of the other month add up to
 * @param change     {@code amount} less {@code withAmount}
 * @param percentage the change as a share of {@code withAmount}, with 1 decimal, or null if that is 0 (ANA-5)
 */
public record CategoryChange(String category, BigDecimal amount, BigDecimal withAmount, BigDecimal change,
        BigDecimal percentage) {
}
