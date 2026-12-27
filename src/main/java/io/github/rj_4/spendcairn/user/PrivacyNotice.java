package io.github.rj_4.spendcairn.user;

import java.util.List;

/**
 * The privacy notice that users accept before they use the app (AUTH-5, PRIV-1), and the number of its
 * version. {@link PrivacyNoticeConfig} holds the current one. {@code GET /api/v1/notice} answers with
 * this record, so its names are part of the API.
 *
 * @param version    the number of the version, raised when the notice changes in a meaningful way (PRIV-2)
 * @param title      the heading
 * @param paragraphs the text, one entry for each paragraph
 */
record PrivacyNotice(int version, String title, List<String> paragraphs) {
}
