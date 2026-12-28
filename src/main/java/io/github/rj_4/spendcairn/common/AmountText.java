package io.github.rj_4.spendcairn.common;

import java.math.BigDecimal;

/** How the API writes an amount of money: the same on every endpoint, so that equal amounts look equal. */
public final class AmountText {

    /**
     * Prevents instances, because the class has only a static method.
     *
     * Throws no exceptions.
     */
    private AmountText() {
    }

    /**
     * Writes an amount as text with exactly 2 decimals. It never rounds.
     *
     * @param amount the amount
     * @return the text, such as {@code 500.00}
     * @throws ArithmeticException  if the amount has more than 2 decimals
     * @throws NullPointerException if the amount is null
     */
    public static String of(BigDecimal amount) {
        return amount.setScale(2).toPlainString();
    }
}
