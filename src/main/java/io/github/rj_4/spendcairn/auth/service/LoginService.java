package io.github.rj_4.spendcairn.auth.service;

import io.github.rj_4.spendcairn.auth.config.AuthProperties;
import io.github.rj_4.spendcairn.auth.model.GoogleUser;
import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.user.service.AccountService;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** The rules of logging in with Google (AUTH-1 to AUTH-3, design section 5.1). */
@Service
public class LoginService {

    private final NonceStore nonceStore;
    private final GoogleTokenVerifier googleTokenVerifier;
    private final AuthProperties authProperties;
    private final AccountService accountService;
    private final SessionService sessionService;

    /**
     * Creates the service.
     *
     * @param nonceStore          the one-time values
     * @param googleTokenVerifier checks Google's ID tokens
     * @param authProperties      holds the list of allowed addresses
     * @param accountService      finds and creates accounts
     * @param sessionService      starts the session
     *
     * Throws no exceptions.
     */
    LoginService(NonceStore nonceStore, GoogleTokenVerifier googleTokenVerifier, AuthProperties authProperties,
            AccountService accountService, SessionService sessionService) {
        this.nonceStore = nonceStore;
        this.googleTokenVerifier = googleTokenVerifier;
        this.authProperties = authProperties;
        this.accountService = accountService;
        this.sessionService = sessionService;
    }

    /**
     * Starts a login.
     *
     * @return the one-time value that Google must put into the ID token
     *
     * Throws no exceptions.
     */
    public String newNonce() {
        return nonceStore.create();
    }

    /**
     * Finishes a login: checks the token, uses up its one-time value, checks that the address is
     * allowed, finds or creates the account and starts a session.
     *
     * @param idToken the ID token from Google
     * @return the token of the new session
     * @throws ApiException 401 {@code LOGIN_FAILED} if the token is not good or its one-time value is
     *                      not one that is waiting, and 403 {@code NOT_OPEN} if the address is not
     *                      allowed
     * @throws RuntimeException if the token cannot be checked or the database cannot be reached
     */
    public String logIn(String idToken) {
        GoogleUser user = googleTokenVerifier.verify(idToken)
                .filter(checked -> nonceStore.consume(checked.nonce()))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "LOGIN_FAILED",
                        "The Google login could not be checked. Try again."));
        if (!authProperties.allows(user.email())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_OPEN", "SpendCairn is not open yet.");
        }
        try {
            return startSession(user);
        } catch (DataIntegrityViolationException | ConcurrencyFailureException accountDeletedMeanwhile) {
            // The account was deleted between finding it and starting its session. The person gets a
            // new, empty one (PROF-3). Another failure happens again, and is passed on.
            return startSession(user);
        }
    }

    /**
     * Finds or creates the account of a checked user and starts a session of it.
     *
     * @param user the user that Google vouched for
     * @return the token of the new session
     * @throws org.springframework.dao.DataAccessException          if the database cannot be read or
     *                                                              written, also because the account
     *                                                              was deleted meanwhile
     * @throws org.springframework.transaction.TransactionException if no transaction can be started or
     *                                                              committed
     */
    private String startSession(GoogleUser user) {
        return sessionService.start(
                accountService.findOrCreateGoogleAccount(user.subject(), user.email(), user.name()));
    }
}
