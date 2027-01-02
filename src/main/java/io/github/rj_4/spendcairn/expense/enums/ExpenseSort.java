package io.github.rj_4.spendcairn.expense.enums;

/** The orders that the list of expenses can have (LIST-4, LIST-7), by the code that the API takes. */
public enum ExpenseSort {

    /** The newest expense date first, then the one added last, then the higher ID. */
    NEWEST,

    /** The reverse of {@link #NEWEST}. */
    OLDEST,

    /** The highest own expense first, and expenses of one amount as in {@link #NEWEST}. */
    AMOUNT_HIGH,

    /** The lowest own expense first, and expenses of one amount as in {@link #NEWEST}. */
    AMOUNT_LOW;

    /**
     * Tells whether the amount decides the order.
     *
     * @return true for the two orders by amount, false for the two by date
     *
     * Throws no exceptions.
     */
    public boolean byAmount() {
        return this == AMOUNT_HIGH || this == AMOUNT_LOW;
    }
}
