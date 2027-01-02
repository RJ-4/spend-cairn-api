package io.github.rj_4.spendcairn.expense.dto.request;

import java.util.List;

/**
 * The query parameters of the list of expenses (design section 4, "The expense list"). Each component
 * is the text that was sent, or null if the parameter was not sent. The service checks the values. A
 * parameter other than the category and the search that is sent twice arrives joined by a comma, which the service
 * refuses.
 *
 * @param period   optional: {@code WEEK}, {@code CURRENT_MONTH}, {@code PREVIOUS_MONTH},
 *                 {@code CURRENT_YEAR}, {@code LAST_YEAR} or {@code CUSTOM}. If not sent, the current month
 *                 up to today in India.
 * @param from     the first day of a custom period, included, as {@code yyyy-MM-dd}. Required with
 *                 {@code CUSTOM} and refused with another period.
 * @param to       the last day of a custom period, included, as {@code yyyy-MM-dd}, not before
 *                 {@code from}. Required with {@code CUSTOM} and refused with another period.
 * @param back     optional: how many weeks, months or years before the current one, as 1 to 4 digits.
 *                 Allowed only with {@code WEEK}, {@code CURRENT_MONTH} and {@code CURRENT_YEAR}, as in
 *                 the home summary. If not sent, 0.
 * @param category optional, and may be sent more than once, meaning any of them: {@code GROCERIES},
 *                 {@code DINING}, {@code BILLS_RECHARGES}, {@code FUEL_TRANSPORT}, {@code SHOPPING},
 *                 {@code ENTERTAINMENT}, {@code HEALTH}, {@code INSURANCE}, {@code EDUCATION}, {@code TRAVEL},
 *                 {@code OTHER_HOUSEHOLD}, {@code TAX_PAYMENTS} or {@code OTHER}. If not sent, all categories.
 * @param search   optional: words that the description must hold, in any order, ignoring capitals (LIST-6).
 *                 Up to 200 characters, and blank means no search. It is every value that was sent, so that
 *                 the service can refuse a second one, which a comma could not show.
 * @param sort     optional: the order, {@code NEWEST}, {@code OLDEST}, {@code AMOUNT_HIGH} or
 *                 {@code AMOUNT_LOW} (LIST-7). If not sent, {@code NEWEST}.
 * @param cursor   optional: the {@code nextCursor} of the previous answer, as it was given. If not sent,
 *                 the first page.
 * @param collection optional: the ID of a collection, whose expenses alone are listed. Every value that was
 *                 sent, so that the service can refuse a second one.
 */
public record ExpenseListRequest(String period, String from, String to, String back, List<String> category,
        List<String> search, String sort, String cursor, List<String> collection) {
}
