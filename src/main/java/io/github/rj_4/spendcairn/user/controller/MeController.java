package io.github.rj_4.spendcairn.user.controller;

import io.github.rj_4.spendcairn.user.dto.request.NoticeAcceptanceRequest;
import io.github.rj_4.spendcairn.user.dto.request.ProfileEditRequest;
import io.github.rj_4.spendcairn.user.dto.response.MeResponse;
import io.github.rj_4.spendcairn.user.model.Profile;
import io.github.rj_4.spendcairn.user.service.AccountService;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
        return new MeResponse(profile.displayName(), profile.maskedEmail(), profile.expenseCount(),
                accountService.currentNotice().version(), profile.acceptedNoticeVersion());
    }

    /**
     * {@code PATCH /api/v1/me}: the user of the session changes their display name (PROF-1).
     *
     * @param userId the user of the session
     * @param change the new name
     * @return the profile after the change, as {@link #me} gives it
     * @throws io.github.rj_4.spendcairn.common.ApiException as {@link AccountService#changeDisplayName} says
     * @throws org.springframework.dao.DataAccessException   if the database cannot be read or written
     */
    @PatchMapping
    MeResponse change(@AuthenticationPrincipal UUID userId, @RequestBody ProfileEditRequest change) {
        accountService.changeDisplayName(userId, change.displayName());
        return me(userId);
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
    void acceptNotice(@AuthenticationPrincipal UUID userId, @RequestBody NoticeAcceptanceRequest acceptance) {
        accountService.acceptNotice(userId, acceptance.version(), acceptance.adult());
    }

    /**
     * {@code DELETE /api/v1/me}: removes the account of the user of the session with everything that
     * belongs to it, so that every session of that user ends (PROF-3). The request cannot name another
     * user, and needs no accepted privacy notice. The app asks the user to type DELETE first.
     *
     * @param userId the user of the session
     * @throws org.springframework.dao.DataAccessException as {@link AccountService#delete} says
     */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal UUID userId) {
        accountService.delete(userId);
    }
}
