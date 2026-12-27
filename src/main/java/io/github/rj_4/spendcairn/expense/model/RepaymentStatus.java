package io.github.rj_4.spendcairn.expense.model;

/**
 * Where the money that is expected back stands (MON-4). Only an expense with such an amount has one. The
 * names are the codes of the API and of the database.
 */
public enum RepaymentStatus {

    /** Not repaid yet. */
    PENDING,
    /** Repaid. */
    RECEIVED,
    /** Given up, so it counts as the own expense. */
    NOT_COMING_BACK
}
