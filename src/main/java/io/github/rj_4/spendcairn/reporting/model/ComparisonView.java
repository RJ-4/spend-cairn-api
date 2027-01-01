package io.github.rj_4.spendcairn.reporting.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * The comparison of one view (ANA-3, ANA-6). Amounts are in rupees.
 *
 * @param total      what the expenses of the shown month add up to
 * @param withTotal  what those of the other month add up to
 * @param change     {@code total} less {@code withTotal}, negative if less was spent
 * @param percentage the change as a share of {@code withTotal}, with 1 decimal, or null if that is 0 (ANA-5)
 * @param categories the categories whose amount is not 0 in either month, largest first
 */
public record ComparisonView(BigDecimal total, BigDecimal withTotal, BigDecimal change, BigDecimal percentage,
        List<CategoryChange> categories) {
}
