package io.github.rj_4.spendcairn.user.model;

import java.util.List;

/**
 * The privacy notice that users accept before they use the app (AUTH-5, PRIV-1), and the number of its
 * version. {@code PrivacyNoticeConfig} holds the current one.
 *
 * @param version    the number of the version, raised when the notice changes in a meaningful way (PRIV-2)
 * @param title      the heading
 * @param paragraphs the text, one entry for each paragraph
 */
public record PrivacyNotice(int version, String title, List<String> paragraphs) {
}
