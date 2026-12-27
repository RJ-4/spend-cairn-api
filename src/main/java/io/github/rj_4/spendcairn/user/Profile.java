package io.github.rj_4.spendcairn.user;

/**
 * What an account stores about its own user that the app shows or acts on.
 *
 * @param displayName           the name shown in the app
 * @param acceptedNoticeVersion the version of the privacy notice that the user accepted last, or null
 */
record Profile(String displayName, Integer acceptedNoticeVersion) {
}
