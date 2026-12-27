package io.github.rj_4.spendcairn.auth;

import io.github.rj_4.spendcairn.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The login and logout endpoints of the API (design section 4). */
@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    private final LoginService logins;
    private final SessionService sessions;

    /**
     * Creates the controller.
     *
     * @param logins   holds the rules of logging in
     * @param sessions holds the rules of sessions
     *
     * Throws no exceptions.
     */
    AuthController(LoginService logins, SessionService sessions) {
        this.logins = logins;
        this.sessions = sessions;
    }

    /**
     * The answer with a one-time value.
     *
     * @param nonce the value
     */
    record NonceResponse(String nonce) {
    }

    /**
     * The request that finishes a login.
     *
     * @param idToken the ID token from Google
     */
    record GoogleLoginRequest(String idToken) {
    }

    /**
     * The answer to a login.
     *
     * @param token the token of the new session
     */
    record SessionResponse(String token) {
    }

    /**
     * {@code POST /api/v1/auth/nonce}: starts a login.
     *
     * @return a one-time value, valid for 5 minutes
     *
     * Throws no exceptions.
     */
    @PostMapping("/nonce")
    NonceResponse nonce() {
        return new NonceResponse(logins.newNonce());
    }

    /**
     * {@code POST /api/v1/auth/google}: logs in with an ID token from Google.
     *
     * @param request the token
     * @return the token of the new session
     * @throws ApiException 400 {@code INVALID_REQUEST} if there is no token, and as
     *                      {@link LoginService#logIn} says
     */
    @PostMapping("/google")
    SessionResponse google(@RequestBody GoogleLoginRequest request) {
        if (request.idToken() == null || request.idToken().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "idToken is required.");
        }
        return new SessionResponse(logins.logIn(request.idToken()));
    }

    /**
     * {@code POST /api/v1/auth/logout}: ends the session that the request came with, at once. Other
     * sessions of the user go on.
     *
     * @param authentication the user of the request, as {@link SessionFilter} set it
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(Authentication authentication) {
        sessions.end((String) authentication.getCredentials());
    }
}
