package io.github.rj_4.spendcairn.reporting.dto.request;

/**
 * The query parameters of the home summary (design section 4). Each component is the text that was
 * sent, or null if the parameter was not sent. The service checks the values. A parameter that is sent
 * twice arrives joined by a comma, which the service refuses.
 *
 * @param period optional: a code of the list of expenses. If not sent, the current month.
 * @param from   the first day of a custom period, included, as {@code yyyy-MM-dd}. Required with
 *               {@code CUSTOM} and refused with another period.
 * @param to     the last day of a custom period, included, as {@code yyyy-MM-dd}. Required with
 *               {@code CUSTOM} and refused with another period.
 * @param back   optional: how many weeks, months or years before the current one, 1 to 4 digits.
 *               Allowed only with {@code WEEK}, {@code CURRENT_MONTH} and {@code CURRENT_YEAR}.
 */
public record SummaryRequest(String period, String from, String to, String back) {
}
