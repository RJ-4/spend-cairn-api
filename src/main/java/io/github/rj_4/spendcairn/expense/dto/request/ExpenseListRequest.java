package io.github.rj_4.spendcairn.expense.dto.request;

import java.util.List;

/**
 * The query parameters of the list of expenses (design section 4, "The expense list"). Each component
 * is the text that was sent, or null if the parameter was not sent. The service checks the values. A
 * parameter other than the category that is sent twice arrives joined by a comma, which the service
 * refuses.
 *
 * @param period   optional: {@code TODAY}, {@code WEEK}, {@code CURRENT_MONTH}, {@code CURRENT_YEAR},
 *                 {@code LAST_YEAR}, {@code LAST_12_MONTHS}, {@code CURRENT_FINANCIAL_YEAR},
 *                 {@code LAST_FINANCIAL_YEAR} or {@code CUSTOM}. If not sent, the current month up to
 *                 today in India.
 * @param from     the first day of a custom period, included, as {@code yyyy-MM-dd}. Required with
 *                 {@code CUSTOM} and refused with another period.
 * @param to       the last day of a custom period, included, as {@code yyyy-MM-dd}, not before
 *                 {@code from}. Required with {@code CUSTOM} and refused with another period.
 * @param category optional, and may be sent more than once, meaning any of them: {@code GROCERIES},
 *                 {@code DINING}, {@code BILLS_RECHARGES}, {@code FUEL_TRANSPORT}, {@code SHOPPING},
 *                 {@code ENTERTAINMENT}, {@code HEALTH}, {@code INSURANCE}, {@code EDUCATION}, {@code TRAVEL},
 *                 {@code RENT_HOME}, {@code TAX_PAYMENTS} or {@code OTHER}. If not sent, all categories.
 * @param cursor   optional: the {@code nextCursor} of the previous answer, as it was given. If not sent,
 *                 the first page.
 */
public record ExpenseListRequest(String period, String from, String to, List<String> category, String cursor) {
}
