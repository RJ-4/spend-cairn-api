package io.github.rj_4.spendcairn.auth.dto;

/**
 * The request that finishes a login.
 *
 * @param idToken the ID token from Google
 */
public record GoogleLoginRequest(String idToken) {
}
