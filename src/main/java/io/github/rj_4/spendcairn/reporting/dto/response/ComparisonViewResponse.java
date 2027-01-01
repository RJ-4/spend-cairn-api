package io.github.rj_4.spendcairn.reporting.dto.response;

import java.util.List;

/**
 * One view of the comparison. Amounts are text with 2 decimals, and the percentage text with 1.
 *
 * @param total      the total of the shown month in this view
 * @param withTotal  the total of the other month
 * @param change     {@code total} less {@code withTotal}, with a {@code -} if negative
 * @param percentage the change as a share of {@code withTotal}, or null if that is 0
 * @param categories the categories whose amount is not 0 in either month, largest first
 */
public record ComparisonViewResponse(String total, String withTotal, String change, String percentage,
        List<CategoryChangeResponse> categories) {
}
