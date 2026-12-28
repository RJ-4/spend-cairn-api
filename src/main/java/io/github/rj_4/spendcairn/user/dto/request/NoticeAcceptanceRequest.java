package io.github.rj_4.spendcairn.user.dto.request;

/**
 * The request that accepts the privacy notice.
 *
 * @param version the version that the user read
 * @param adult   true if the user confirmed to be 18 or older
 */
public record NoticeAcceptanceRequest(Integer version, Boolean adult) {
}
