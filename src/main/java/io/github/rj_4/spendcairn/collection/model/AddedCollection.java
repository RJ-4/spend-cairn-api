package io.github.rj_4.spendcairn.collection.model;

/**
 * The result of adding a collection.
 *
 * @param created    true if this request stored it, false if it repeated an earlier one
 * @param collection the stored collection
 */
public record AddedCollection(boolean created, NamedCollection collection) {
}
