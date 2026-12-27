package io.github.rj_4.spendcairn.user;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The endpoint of the privacy notice (design section 4). It works without login. */
@RestController
@RequestMapping("/api/v1/notice")
class NoticeController {

    private final AccountService accounts;

    /**
     * Creates the controller.
     *
     * @param accounts knows the current notice
     *
     * Throws no exceptions.
     */
    NoticeController(AccountService accounts) {
        this.accounts = accounts;
    }

    /**
     * {@code GET /api/v1/notice}: the current privacy notice, for the login screen and the screen that
     * asks the user to accept it.
     *
     * @return the notice with its version
     *
     * Throws no exceptions.
     */
    @GetMapping
    PrivacyNotice notice() {
        return accounts.currentNotice();
    }
}
