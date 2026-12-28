package io.github.rj_4.spendcairn.auth.dto;

/**
 * The answer to a login.
 *
 * @param token the token of the new session
 */
public record SessionResponse(String token) {
}
