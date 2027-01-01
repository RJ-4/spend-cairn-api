package io.github.rj_4.spendcairn.reporting.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * The breakdown of one view (ANA-1, ANA-6).
 *
 * @param total      what all expenses of the period add up to in this view, in rupees
 * @param categories the categories whose amount is not 0, largest first
 */
public record BreakdownView(BigDecimal total, List<CategoryShare> categories) {
}
