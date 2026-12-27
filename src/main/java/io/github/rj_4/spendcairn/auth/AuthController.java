package io.github.rj_4.spendcairn.auth;

import io.github.rj_4.spendcairn.common.ApiException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The login endpoints of the API (design section 4). */
@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    private final LoginService logins;

    /**
     * Creates the controller.
     *
     * @param logins holds the rules of logging in
     *
     * Throws no exceptions.
     */
    AuthController(LoginService logins) {
        this.logins = logins;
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
     * @return an empty object. The session token is added in plan step 2.3.
     * @throws ApiException 400 {@code INVALID_REQUEST} if there is no token, and as
     *                      {@link LoginService#logIn} says
     */
    @PostMapping("/google")
    Map<String, Object> google(@RequestBody GoogleLoginRequest request) {
        if (request.idToken() == null || request.idToken().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "idToken is required.");
        }
        logins.logIn(request.idToken());
        return Map.of();
    }
}
