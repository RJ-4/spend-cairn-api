package io.github.rj_4.spendcairn.reporting.dto.request;

/**
 * The query parameter of the trend (design section 4). It is the text that was sent, or null if the parameter
 * was not sent. The service checks it. A parameter that is sent twice arrives joined by a comma, which the
 * service refuses.
 *
 * @param month optional: the month as {@code yyyy-MM}. If not sent, the current month.
 */
public record TrendRequest(String month) {
}
