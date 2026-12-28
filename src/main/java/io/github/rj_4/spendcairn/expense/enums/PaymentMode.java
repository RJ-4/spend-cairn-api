package io.github.rj_4.spendcairn.expense.enums;

/**
 * How an expense was paid (EXP-2). The names are the codes of the API and of the database.
 */
public enum PaymentMode {

    /** UPI. */
    UPI,
    /** Cash. */
    CASH,
    /** Netbanking. */
    NETBANKING,
    /** A credit card. */
    CREDIT_CARD,
    /** A debit card. */
    DEBIT_CARD,
    /** A prepaid card. */
    PREPAID_CARD,
    /** A wallet or a gift card. */
    WALLET_GIFT_CARD
}
