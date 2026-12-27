package io.github.rj_4.spendcairn.user;

import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The endpoints about the user's own account (design section 4). */
@RestController
@RequestMapping("/api/v1/me")
class MeController {

    private final AccountService accounts;

    /**
     * Creates the controller.
     *
     * @param accounts knows the accounts
     *
     * Throws no exceptions.
     */
    MeController(AccountService accounts) {
        this.accounts = accounts;
    }

    /**
     * The user's own profile.
     *
     * @param displayName the name shown in the app
     */
    record MeResponse(String displayName) {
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
        return new MeResponse(accounts.displayNameOf(userId));
    }
}
