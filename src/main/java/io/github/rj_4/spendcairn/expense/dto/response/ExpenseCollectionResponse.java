package io.github.rj_4.spendcairn.expense.dto.response;

import java.util.UUID;

/**
 * A collection that an expense is in.
 *
 * @param id   its ID
 * @param name its name
 */
public record ExpenseCollectionResponse(UUID id, String name) {
}
