package io.github.rj_4.spendcairn.user.service;

import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.user.entity.AppUser;
import io.github.rj_4.spendcairn.user.entity.UserIdentity;
import io.github.rj_4.spendcairn.user.entity.UserIdentityKey;
import io.github.rj_4.spendcairn.user.enums.AccountStatus;
import io.github.rj_4.spendcairn.user.model.PrivacyNotice;
import io.github.rj_4.spendcairn.user.model.Profile;
import io.github.rj_4.spendcairn.user.repository.AppUserRepository;
import io.github.rj_4.spendcairn.user.repository.UserIdentityRepository;
import java.time.Clock;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The accounts of the users. An account is separate from its login method (AUTH-2), and other modules
 * reach accounts only through this class. It also holds the rules of the privacy notice (AUTH-5,
 * PRIV-2), whose acceptance is stored with the account.
 */
@Service
public class AccountService {

    private static final String GOOGLE = "GOOGLE";
    private static final String NAME_WHEN_NONE = "User";

    /** The longest display name, in characters, as {@code app_user.display_name} allows. */
    private static final int LONGEST_NAME = 50;

    private final AppUserRepository appUserRepository;
    private final UserIdentityRepository userIdentityRepository;
    private final PrivacyNotice privacyNotice;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param appUserRepository      reads and writes the accounts
     * @param userIdentityRepository reads and writes their logins
     * @param privacyNotice          the current privacy notice
     * @param clock                  tells the time of an acceptance
     *
     * Throws no exceptions.
     */
    AccountService(AppUserRepository appUserRepository, UserIdentityRepository userIdentityRepository,
            PrivacyNotice privacyNotice, Clock clock) {
        this.appUserRepository = appUserRepository;
        this.userIdentityRepository = userIdentityRepository;
        this.privacyNotice = privacyNotice;
        this.clock = clock;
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
     * @throws org.springframework.dao.DataAccessException           if the database cannot be read or
     *                                                               written
     * @throws org.springframework.transaction.TransactionException  if no transaction can be started
     *                                                               or committed
     */
    @Transactional
    public UUID findOrCreateGoogleAccount(String subject, String email, String googleName) {
        userIdentityRepository.lockLogin(GOOGLE, subject);
        UserIdentityKey key = new UserIdentityKey(GOOGLE, subject);
        return userIdentityRepository.findById(key)
                .map(identity -> {
                    identity.changeEmail(email);
                    return identity.getUserId();
                })
                .orElseGet(() -> {
                    UUID userId = appUserRepository.save(new AppUser(displayName(googleName))).getId();
                    userIdentityRepository.save(new UserIdentity(key, userId, email));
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
        return appUserRepository.existsByIdAndStatus(userId, AccountStatus.BLOCKED);
    }

    /**
     * Tells whether a user has accepted the current privacy notice, which everything beyond the own
     * profile needs (AUTH-5). After a new version the answer is false until that one is accepted
     * (PRIV-2).
     *
     * @param userId the account
     * @return true if the current version is the accepted one
     * @throws org.springframework.dao.DataAccessException if the database cannot be read
     */
    public boolean hasAcceptedNotice(UUID userId) {
        return appUserRepository.existsByIdAndNoticeVersion(userId, privacyNotice.version());
    }

    /**
     * Gives the current privacy notice.
     *
     * @return the notice
     *
     * Throws no exceptions.
     */
    public PrivacyNotice currentNotice() {
        return privacyNotice;
    }

    /**
     * Stores that a user accepted the current privacy notice and confirmed to be 18 or older, with the
     * time. Nothing is stored without the confirmation, so every stored acceptance includes it.
     *
     * @param userId  the account
     * @param version the version that the user read, or null
     * @param adult   the confirmation to be 18 or older, or null
     * @throws ApiException 400 {@code INVALID_REQUEST} if there is no version or {@code adult} is not
     *                      true, and 409 {@code NOTICE_OUTDATED} if the version is not the current one
     * @throws org.springframework.dao.DataAccessException           if the database cannot be written
     * @throws org.springframework.transaction.TransactionException  if no transaction can be started
     *                                                               or committed
     */
    @Transactional
    public void acceptNotice(UUID userId, Integer version, Boolean adult) {
        if (version == null || !Boolean.TRUE.equals(adult)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                    "version is required, and adult must be true.");
        }
        if (version != privacyNotice.version()) {
            throw new ApiException(HttpStatus.CONFLICT, "NOTICE_OUTDATED",
                    "The privacy notice has changed. Read the current one.");
        }
        appUserRepository.saveNoticeAcceptance(userId, version, clock.instant());
    }

    /**
     * Gives the profile of an account.
     *
     * @param userId the account
     * @return the profile
     * @throws ApiException                                          401 {@code UNAUTHENTICATED} if there
     *                                                               is no such account, as when it was
     *                                                               deleted while the request ran
     * @throws org.springframework.dao.DataAccessException           if the database cannot be read
     * @throws org.springframework.transaction.TransactionException  if no transaction can be started
     *                                                               or committed
     */
    public Profile profileOf(UUID userId) {
        AppUser appUser = appUserRepository.findById(userId).orElseThrow(AccountService::accountGone);
        return new Profile(appUser.getDisplayName(), appUser.getNoticeVersion());
    }

    /**
     * Removes an account for good, with every row that belongs to it: the database removes them with
     * the account, in one transaction (PROF-3). Its sessions are among them, so they all end. Nothing
     * happens if there is no such account, so that a second request at the same moment succeeds too.
     *
     * @param userId the account
     * @throws org.springframework.dao.DataAccessException           if the database cannot be written
     * @throws org.springframework.transaction.TransactionException  if no transaction can be started
     *                                                               or committed
     */
    @Transactional
    public void delete(UUID userId) {
        appUserRepository.deleteAccount(userId);
    }

    /**
     * Keeps an account from being deleted until the running transaction ends. Whoever adds or changes
     * rows that belong to an account calls this first, in that transaction. A deletion then waits and
     * removes those rows too, or has happened already and the request is refused. Without this, adding
     * a row fails in the database, and an edit and a deletion can each wait for the other.
     *
     * @param userId the account
     * @throws ApiException 401 {@code UNAUTHENTICATED} if there is no such account
     * @throws org.springframework.transaction.IllegalTransactionStateException if no transaction is
     *                                                                          running
     * @throws org.springframework.dao.DataAccessException                      if the database cannot
     *                                                                          be read
     */
    public void holdAccount(UUID userId) {
        if (appUserRepository.lockAgainstDeletion(userId).isEmpty()) {
            throw accountGone();
        }
    }

    /**
     * Makes the refusal of a request whose account was deleted after its session was checked. It is the
     * answer to an ended session, on which the app forgets its token.
     *
     * @return the refusal
     *
     * Throws no exceptions.
     */
    private static ApiException accountGone() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Log in first.");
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
