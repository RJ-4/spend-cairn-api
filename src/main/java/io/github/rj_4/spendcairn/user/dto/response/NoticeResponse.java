package io.github.rj_4.spendcairn.user.dto.response;

import java.util.List;

/**
 * The answer with the privacy notice.
 *
 * @param version    the number of the version
 * @param title      the heading
 * @param paragraphs the text, one entry for each paragraph
 */
public record NoticeResponse(int version, String title, List<String> paragraphs) {
}
