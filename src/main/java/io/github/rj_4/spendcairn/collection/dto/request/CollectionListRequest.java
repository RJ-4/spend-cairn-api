package io.github.rj_4.spendcairn.collection.dto.request;

import java.util.List;

/**
 * The query parameters of the list of collections (design section 4, "Collections"). Each component is the
 * text that was sent, or null if the parameter was not sent. The service checks the values.
 *
 * @param period optional: {@code CURRENT_YEAR}, {@code CUSTOM} or {@code ALL_TIME}. If not sent, all time.
 * @param from   the first day of a custom period
 * @param to     the last day of a custom period
 * @param back   optional: how many years before the current one, with {@code CURRENT_YEAR}
 * @param sort   optional: {@code NEWEST}, {@code OLDEST}, {@code AMOUNT_HIGH} or {@code AMOUNT_LOW}
 * @param search optional: words that the name must hold. Every value that was sent, so that the service can
 *               refuse a second one.
 */
public record CollectionListRequest(String period, String from, String to, String back, String sort,
        List<String> search) {
}
