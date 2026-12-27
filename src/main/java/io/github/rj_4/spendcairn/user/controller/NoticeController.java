package io.github.rj_4.spendcairn.user.controller;

import io.github.rj_4.spendcairn.user.model.PrivacyNotice;
import io.github.rj_4.spendcairn.user.service.AccountService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The endpoint of the privacy notice (design section 4). It works without login. */
@RestController
@RequestMapping("/api/v1/notice")
class NoticeController {

    private final AccountService accountService;

    /**
     * Creates the controller.
     *
     * @param accountService knows the current notice
     *
     * Throws no exceptions.
     */
    NoticeController(AccountService accountService) {
        this.accountService = accountService;
    }

    /**
     * The answer with the privacy notice.
     *
     * @param version    the number of the version
     * @param title      the heading
     * @param paragraphs the text, one entry for each paragraph
     */
    record NoticeResponse(int version, String title, List<String> paragraphs) {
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
    NoticeResponse notice() {
        PrivacyNotice notice = accountService.currentNotice();
        return new NoticeResponse(notice.version(), notice.title(), notice.paragraphs());
    }
}
