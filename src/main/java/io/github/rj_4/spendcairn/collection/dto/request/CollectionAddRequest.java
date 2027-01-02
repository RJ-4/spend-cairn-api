package io.github.rj_4.spendcairn.collection.dto.request;

/**
 * The body of {@code POST /collections}. The values are what was sent, which the service checks.
 *
 * @param id   the ID that the app made, as a UUID
 * @param name the name: text of 1 to 50 characters after spaces around it are removed
 */
public record CollectionAddRequest(Object id, Object name) {
}
