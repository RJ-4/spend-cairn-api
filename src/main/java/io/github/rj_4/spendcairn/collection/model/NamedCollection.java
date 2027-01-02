package io.github.rj_4.spendcairn.collection.model;

import java.util.UUID;

/**
 * A collection by its ID and name.
 *
 * @param id   its ID
 * @param name its name
 */
public record NamedCollection(UUID id, String name) {
}
