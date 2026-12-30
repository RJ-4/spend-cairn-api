package io.github.rj_4.spendcairn.user.dto.response;

/**
 * The user's own profile.
 *
 * @param displayName           the name shown in the app
 * @param email                 the email address of the Google login with most of it hidden, or null
 * @param expenseCount          the number of the user's expenses, of every date
 * @param noticeVersion         the version of the current privacy notice
 * @param acceptedNoticeVersion the version that the user accepted last, or null
 */
public record MeResponse(String displayName, String email, long expenseCount, int noticeVersion,
        Integer acceptedNoticeVersion) {
}
