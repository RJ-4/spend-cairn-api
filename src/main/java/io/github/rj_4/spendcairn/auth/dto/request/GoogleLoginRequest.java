package io.github.rj_4.spendcairn.auth.dto.request;

/**
 * The request that finishes a login.
 *
 * @param idToken the ID token from Google
 */
public record GoogleLoginRequest(String idToken) {
}
