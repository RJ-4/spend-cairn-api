package io.github.rj_4.spendcairn.collection.dto.request;

/**
 * The body of {@code PATCH /collections/{id}}.
 *
 * @param name the new name, as for adding
 */
public record CollectionRenameRequest(Object name) {
}
