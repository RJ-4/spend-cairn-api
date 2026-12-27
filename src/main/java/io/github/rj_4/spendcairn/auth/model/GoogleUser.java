package io.github.rj_4.spendcairn.auth.model;

/**
 * What a checked Google ID token says about its user.
 *
 * @param subject Google's permanent ID of the user
 * @param email   the user's email address, which Google has verified
 * @param name    the user's name, or null
 * @param nonce   the one-time value in the token, or null
 */
public record GoogleUser(String subject, String email, String name, String nonce) {
}
