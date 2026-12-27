package io.github.rj_4.spendcairn.expense.model;

/**
 * Who gave an expense its category (design section 3).
 */
public enum CategorySource {

    /** The user chose it. */
    USER,
    /** The AI chose it. */
    AI,
    /** The AI has not chosen it yet. */
    PENDING,
    /** Nobody chose it. */
    DEFAULT
}
