package io.github.rj_4.spendcairn.user.config;

import io.github.rj_4.spendcairn.user.model.PrivacyNotice;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The text of the current privacy notice, with the number of its version. The two are written here
 * together, and {@code PrivacyNoticeTest} fails when one changes without the other being looked at.
 * Design section 4 in spend-cairn says how to publish a new version. The owner approves the text.
 */
@Configuration
class PrivacyNoticeConfig {

    /**
     * Gives the notice that every user must have accepted. It is a bean so that a test can raise its
     * version.
     *
     * @return the current notice
     *
     * Throws no exceptions.
     */
    @Bean
    PrivacyNotice privacyNotice() {
        return new PrivacyNotice(3, "Privacy notice", List.of(
                "SpendCairn is a private hobby project for a few family members and friends. It is not a "
                        + "business, and it can be shut down at any time. You must be 18 or older to use it.",
                "What is stored: your Google account ID, name and email address, and the expenses you add, "
                        + "with their dates, descriptions, notes, amounts, payment modes and categories, and the "
                        + "collections you make, with their names and which expenses are in them. Also when you "
                        + "joined, when you accepted this notice, when your logins were last used, and the list of "
                        + "email addresses that may log in.",
                "Where: on a server rented from Amazon Web Services in Mumbai, India. Its disk is encrypted, "
                        + "and so is the connection between the app and the server. Your expenses are not "
                        + "stored on your phone. The server's logs hold no names, email addresses or expenses. "
                        + "Your internet (IP) address is used to limit how many requests can be made, and is "
                        + "not written to the database or the logs.",
                "Who can see it: other users cannot see your expenses.",
                "Google: you log in with your Google account, so Google knows that you use SpendCairn. Your "
                        + "expenses are not sent to Google.",
                "AI: nothing is sent to an AI provider now. A later version will send some text, such as an "
                        + "expense description or a chat message, to an AI provider outside India. Before it "
                        + "is sent, phone numbers, email addresses, PAN, Aadhaar, card and account numbers, UPI "
                        + "IDs and full vehicle numbers will be replaced with placeholders. You will be asked to "
                        + "accept a new notice before this starts.",
                "How long: your data is kept until you delete your account, which you can do in the app "
                        + "under Profile. This removes your account and expenses, and cannot be undone. Your "
                        + "email address stays on the list of addresses that may log in. To have it taken off, "
                        + "ask the person who invited you. Backup copies are meant to be kept for 7 days.",
                "Please do not type sensitive details into SpendCairn, such as passwords, PINs, or card, bank "
                        + "account, PAN or Aadhaar numbers."));
    }
}
