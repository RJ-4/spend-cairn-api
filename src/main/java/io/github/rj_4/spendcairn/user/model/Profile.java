package io.github.rj_4.spendcairn.user.model;

/**
 * What an account stores about its own user that the app shows or acts on.
 *
 * @param displayName           the name shown in the app
 * @param maskedEmail           the email address of the Google login with most of it hidden, or null
 * @param expenseCount          the number of the user's expenses, of every date
 * @param acceptedNoticeVersion the version of the privacy notice that the user accepted last, or null
 */
public record Profile(String displayName, String maskedEmail, long expenseCount, Integer acceptedNoticeVersion) {
}
