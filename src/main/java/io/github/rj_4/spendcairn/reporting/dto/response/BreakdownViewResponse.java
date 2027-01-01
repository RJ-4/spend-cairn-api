package io.github.rj_4.spendcairn.reporting.dto.response;

import java.util.List;

/**
 * One view of the breakdown.
 *
 * @param total      the total of the period in this view, with 2 decimals
 * @param categories the categories whose amount is not 0, largest first
 */
public record BreakdownViewResponse(String total, List<CategoryShareResponse> categories) {
}
