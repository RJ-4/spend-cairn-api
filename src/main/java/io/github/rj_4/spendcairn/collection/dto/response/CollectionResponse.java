package io.github.rj_4.spendcairn.collection.dto.response;

import java.util.UUID;

/**
 * A collection as the API gives it.
 *
 * @param id   its ID
 * @param name its name
 */
public record CollectionResponse(UUID id, String name) {
}
