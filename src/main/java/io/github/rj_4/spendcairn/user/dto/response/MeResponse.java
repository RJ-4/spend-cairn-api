package io.github.rj_4.spendcairn.user.dto.response;

/**
 * The user's own profile.
 *
 * @param displayName           the name shown in the app
 * @param noticeVersion         the version of the current privacy notice
 * @param acceptedNoticeVersion the version that the user accepted last, or null
 */
public record MeResponse(String displayName, int noticeVersion, Integer acceptedNoticeVersion) {
}
