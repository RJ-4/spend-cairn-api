package io.github.rj_4.spendcairn.expense.model;

import java.util.List;

/**
 * What a caller sent to list expenses. Each component holds every value of its parameter, or is null if
 * the parameter was not sent.
 *
 * @param period   the code of the period
 * @param from     the first day of a custom period
 * @param to       the last day of a custom period
 * @param category the codes of the categories
 * @param cursor   where the page starts, as the previous answer gave it
 */
public record ExpenseListRequest(List<String> period, List<String> from, List<String> to, List<String> category,
        List<String> cursor) {
}
