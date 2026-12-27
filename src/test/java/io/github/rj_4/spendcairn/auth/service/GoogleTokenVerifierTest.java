package io.github.rj_4.spendcairn.auth.service;

import static io.github.rj_4.spendcairn.auth.FakeGoogle.claims;
import static io.github.rj_4.spendcairn.auth.FakeGoogle.sign;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JWSAlgorithm;
import io.github.rj_4.spendcairn.auth.FakeGoogle;
import io.github.rj_4.spendcairn.auth.config.AuthProperties;
import java.net.URI;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtException;

/** How the verifier deals with Google's keys. */
class GoogleTokenVerifierTest {

    /**
     * Checks that many tokens in a row that name unknown keys are each answered as bad, not as a
     * failure of the server, although the keys are fetched again for each of them, and that a good
     * token still works afterwards.
     *
     * @throws AssertionError if one is answered in another way
     */
    @Test
    void auth1TokensWithUnknownKeysStayBadAndDoNotStopGoodOnes() {
        GoogleTokenVerifier googleTokenVerifier = newGoogleTokenVerifier(FakeGoogle.keysUrl());
        var unknown = FakeGoogle.newKey("unknown-key");
        String good = sign(claims(FakeGoogle.newSubject(), "allowed.one@example.com", "nonce"));

        for (int i = 0; i < 5; i++) {
            String forged = sign(claims(FakeGoogle.newSubject(), "allowed.one@example.com", "nonce"),
                    unknown, JWSAlgorithm.RS256);
            assertThat(googleTokenVerifier.verify(forged)).isEmpty();
        }

        assertThat(googleTokenVerifier.verify(good)).isPresent();
    }

    /**
     * Checks that Google's keys being out of reach is a failure of the server, not a bad token: the
     * app must not be told that the user's login is wrong.
     *
     * @throws AssertionError if the token is answered as bad, or accepted
     */
    @Test
    void auth1KeysThatCannotBeFetchedAreAFailureAndNotABadToken() {
        GoogleTokenVerifier googleTokenVerifier = newGoogleTokenVerifier("http://127.0.0.1:1/certs");
        String token = sign(claims(FakeGoogle.newSubject(), "allowed.one@example.com", "nonce"));

        assertThatThrownBy(() -> googleTokenVerifier.verify(token))
                .isInstanceOf(JwtException.class)
                .isNotInstanceOf(BadJwtException.class);
    }

    /**
     * Makes a verifier for the test client ID.
     *
     * @param keysUrl where the keys are
     * @return the verifier
     * @throws IllegalArgumentException if the address is not valid
     */
    private static GoogleTokenVerifier newGoogleTokenVerifier(String keysUrl) {
        return new GoogleTokenVerifier(new AuthProperties(FakeGoogle.CLIENT_ID, Set.of(), URI.create(keysUrl)));
    }
}
