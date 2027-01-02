package io.github.rj_4.spendcairn.collection.enums;

/** The orders of the list of collections (COL-8). The names are the codes of the API. */
public enum CollectionSort {

    /** The one with the latest expense first. */
    NEWEST,
    /** The one whose latest expense is the earliest first. */
    OLDEST,
    /** The highest full total first. */
    AMOUNT_HIGH,
    /** The lowest full total first. */
    AMOUNT_LOW
}
