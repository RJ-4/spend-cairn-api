package io.github.rj_4.spendcairn.user.controller;

import io.github.rj_4.spendcairn.user.model.Profile;
import io.github.rj_4.spendcairn.user.service.AccountService;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The endpoints about the user's own account (design section 4). */
@RestController
@RequestMapping("/api/v1/me")
class MeController {

    private final AccountService accountService;

    /**
     * Creates the controller.
     *
     * @param accountService knows the accounts
     *
     * Throws no exceptions.
     */
    MeController(AccountService accountService) {
        this.accountService = accountService;
    }

    /**
     * The user's own profile.
     *
     * @param displayName           the name shown in the app
     * @param noticeVersion         the version of the current privacy notice
     * @param acceptedNoticeVersion the version that the user accepted last, or null
     */
    record MeResponse(String displayName, int noticeVersion, Integer acceptedNoticeVersion) {
    }

    /**
     * The request that accepts the privacy notice.
     *
     * @param version the version that the user read
     * @param adult   true if the user confirmed to be 18 or older
     */
    record NoticeAcceptance(Integer version, Boolean adult) {
    }

    /**
     * {@code GET /api/v1/me}: the profile of the user whose session the request came with. The request
     * cannot name another user.
     *
     * @param userId the user of the session
     * @return the profile
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    @GetMapping
    MeResponse me(@AuthenticationPrincipal UUID userId) {
        Profile profile = accountService.profileOf(userId);
        return new MeResponse(profile.displayName(), accountService.currentNotice().version(),
                profile.acceptedNoticeVersion());
    }

    /**
     * {@code POST /api/v1/me/notice-acceptance}: the user of the session accepts the privacy notice and
     * confirms to be 18 or older (AUTH-5).
     *
     * @param userId     the user of the session
     * @param acceptance the version and the confirmation
     * @throws io.github.rj_4.spendcairn.common.ApiException as {@link AccountService#acceptNotice} says
     * @throws org.springframework.dao.DataAccessException   if the database cannot be written
     */
    @PostMapping("/notice-acceptance")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void acceptNotice(@AuthenticationPrincipal UUID userId, @RequestBody NoticeAcceptance acceptance) {
        accountService.acceptNotice(userId, acceptance.version(), acceptance.adult());
    }
}
