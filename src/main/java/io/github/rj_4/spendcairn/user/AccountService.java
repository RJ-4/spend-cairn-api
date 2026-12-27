package io.github.rj_4.spendcairn.user;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The accounts of the users. An account is separate from its login method (AUTH-2), and other modules
 * reach accounts only through this class.
 */
@Service
public class AccountService {

    private static final String GOOGLE = "GOOGLE";
    private static final String NAME_WHEN_NONE = "User";

    /** The longest display name, in characters, as {@code app_user.display_name} allows. */
    private static final int LONGEST_NAME = 50;

    private final AccountRepository accounts;

    /**
     * Creates the service.
     *
     * @param accounts reads and writes the accounts
     *
     * Throws no exceptions.
     */
    AccountService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    /**
     * Finds the account of a Google user, or creates it. The account is found by Google's permanent
     * user ID and never by the email address, so a changed address finds the same account, and the
     * stored address is brought up to date (AUTH-2). Two first logins of one person at the same
     * moment create one account.
     *
     * @param subject    Google's permanent ID of the user
     * @param email      the user's email address as Google gives it now
     * @param googleName the user's name at Google, or null. It becomes the display name of a new
     *                   account only.
     * @return the ID of the account
     * @throws org.springframework.dao.DataAccessException if the database cannot be read or written
     */
    @Transactional
    public UUID findOrCreateGoogleAccount(String subject, String email, String googleName) {
        accounts.lockLogin(GOOGLE, subject);
        return accounts.updateEmail(GOOGLE, subject, email).orElseGet(() -> {
            UUID userId = UUID.randomUUID();
            accounts.insertAccount(userId, displayName(googleName));
            accounts.insertLogin(GOOGLE, subject, userId, email);
            return userId;
        });
    }

    /**
     * Tells whether a user is blocked and may not use the app.
     *
     * @param userId the account
     * @return true if it is blocked
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    public boolean isBlocked(UUID userId) {
        return accounts.isBlocked(userId);
    }

    /**
     * Gives the display name of an account.
     *
     * @param userId the account
     * @return the name
     * @throws org.springframework.dao.DataAccessException if there is no such account, or the database
     *                                                     cannot be read
     */
    String displayNameOf(UUID userId) {
        return accounts.findDisplayName(userId);
    }

    /**
     * Turns the name at Google into a display name of 1 to 50 characters.
     *
     * @param googleName the name at Google, or null
     * @return the name without spaces around it, cut after 50 characters, or "User" if there is none
     *
     * Throws no exceptions.
     */
    private static String displayName(String googleName) {
        String name = googleName == null ? "" : googleName.strip();
        if (name.isEmpty()) {
            return NAME_WHEN_NONE;
        }
        // Counted in code points, as PostgreSQL counts, so that no character is cut in half.
        return name.codePoints()
                .limit(LONGEST_NAME)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString()
                .strip();
    }
}
