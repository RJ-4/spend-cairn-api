package io.github.rj_4.spendcairn.collection.model;

import java.util.UUID;

/** An expense in a collection, as the database reads it with the collection's name. */
public interface Membership {

    /**
     * Gives the expense.
     *
     * @return its ID
     *
     * Throws no exceptions.
     */
    UUID getExpenseId();

    /**
     * Gives the collection.
     *
     * @return its ID
     *
     * Throws no exceptions.
     */
    UUID getId();

    /**
     * Gives the name of the collection.
     *
     * @return the name
     *
     * Throws no exceptions.
     */
    String getName();
}
