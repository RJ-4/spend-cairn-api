package io.github.rj_4.spendcairn.reporting.enums;

/** The periods of spec section 3.3. The names are the codes of the API. */
public enum Period {

    /** The current date. */
    TODAY,
    /** Monday to Sunday of the current week. */
    WEEK,
    /** From the 1st of this month to today. */
    CURRENT_MONTH,
    /** From 1 January to today. */
    CURRENT_YEAR,
    /** The previous calendar year. */
    LAST_YEAR,
    /** The 12 months that end today. */
    LAST_12_MONTHS,
    /** From 1 April to today. */
    CURRENT_FINANCIAL_YEAR,
    /** The previous April to March. */
    LAST_FINANCIAL_YEAR,
    /** Any two days that the caller names. */
    CUSTOM
}
