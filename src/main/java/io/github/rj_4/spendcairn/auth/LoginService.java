package io.github.rj_4.spendcairn.auth;

import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.user.AccountService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** The rules of logging in with Google (AUTH-1 to AUTH-3, design section 5.1). */
@Service
class LoginService {

    private final NonceStore nonces;
    private final GoogleTokenVerifier tokens;
    private final AuthProperties properties;
    private final AccountService accounts;
    private final SessionService sessions;

    /**
     * Creates the service.
     *
     * @param nonces     the one-time values
     * @param tokens     checks Google's ID tokens
     * @param properties holds the list of allowed addresses
     * @param accounts   finds and creates accounts
     * @param sessions   starts the session
     *
     * Throws no exceptions.
     */
    LoginService(NonceStore nonces, GoogleTokenVerifier tokens, AuthProperties properties, AccountService accounts,
            SessionService sessions) {
        this.nonces = nonces;
        this.tokens = tokens;
        this.properties = properties;
        this.accounts = accounts;
        this.sessions = sessions;
    }

    /**
     * Starts a login.
     *
     * @return the one-time value that Google must put into the ID token
     *
     * Throws no exceptions.
     */
    String newNonce() {
        return nonces.create();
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
    String logIn(String idToken) {
        GoogleUser user = tokens.verify(idToken)
                .filter(checked -> nonces.consume(checked.nonce()))
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "LOGIN_FAILED",
                        "The Google login could not be checked. Try again."));
        if (!properties.allows(user.email())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_OPEN", "SpendCairn is not open yet.");
        }
        return sessions.start(accounts.findOrCreateGoogleAccount(user.subject(), user.email(), user.name()));
    }
}
