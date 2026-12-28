package io.github.rj_4.spendcairn.auth.dto;

/**
 * The answer with a one-time value.
 *
 * @param nonce the value
 */
public record NonceResponse(String nonce) {
}
