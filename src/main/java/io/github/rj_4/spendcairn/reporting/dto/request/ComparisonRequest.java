package io.github.rj_4.spendcairn.reporting.dto.request;

/**
 * The query parameters of the comparison (design section 4). Each component is the text that was sent, or
 * null if the parameter was not sent. The service checks the values. A parameter that is sent twice
 * arrives joined by a comma, which the service refuses.
 *
 * @param month optional: the month to show, as {@code yyyy-MM}. If not sent, the current month.
 * @param with  optional: the month to compare it with, as {@code yyyy-MM}. If not sent, the month before.
 */
public record ComparisonRequest(String month, String with) {
}
