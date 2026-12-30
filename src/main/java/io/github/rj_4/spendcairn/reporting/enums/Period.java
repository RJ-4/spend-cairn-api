package io.github.rj_4.spendcairn.reporting.enums;

/** The periods of spec section 3.3. The names are the codes of the API. */
public enum Period {

    /** Monday to Sunday of the current week. */
    WEEK,
    /** From the 1st of this month to today. */
    CURRENT_MONTH,
    /** The whole calendar month before the current one. */
    PREVIOUS_MONTH,
    /** From 1 January to today. */
    CURRENT_YEAR,
    /** The previous calendar year. */
    LAST_YEAR,
    /** From the earliest day an expense can have to today, so that it leaves none out. */
    ALL_TIME,
    /** Any two days that the caller names. */
    CUSTOM
}
