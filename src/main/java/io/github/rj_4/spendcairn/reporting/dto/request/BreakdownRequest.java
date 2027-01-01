package io.github.rj_4.spendcairn.reporting.dto.request;

/**
 * The query parameters of the breakdown (design section 4). Each component is the text that was sent, or
 * null if the parameter was not sent. The service checks the values. A parameter that is sent twice
 * arrives joined by a comma, which the service refuses.
 *
 * @param period optional: a code of the list of expenses. If not sent, the current month.
 * @param from   the first day of a custom period, included, as {@code yyyy-MM-dd}. Required with
 *               {@code CUSTOM} and refused with another period.
 * @param to     the last day of a custom period, included, as {@code yyyy-MM-dd}. Required with
 *               {@code CUSTOM} and refused with another period.
 */
public record BreakdownRequest(String period, String from, String to) {
}
