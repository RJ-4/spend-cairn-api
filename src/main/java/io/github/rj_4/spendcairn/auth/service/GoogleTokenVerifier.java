package io.github.rj_4.spendcairn.auth.service;

import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import io.github.rj_4.spendcairn.auth.config.AuthProperties;
import io.github.rj_4.spendcairn.auth.model.GoogleUser;
import java.io.UncheckedIOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/**
 * Checks Google's ID tokens (design section 5.1): the signature with Google's published keys, the
 * algorithm RS256, the issuer, that the token was made for our app, its times, and that the email
 * address is verified. The one-time value is checked by {@link LoginService}.
 */
@Component
@EnableConfigurationProperties(AuthProperties.class)
class GoogleTokenVerifier {

    /** Google writes its issuer in either of these forms. */
    private static final Set<String> ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");

    /** How long to wait for Google's keys, to connect and then for the answer. */
    private static final Duration KEYS_TIMEOUT = Duration.ofSeconds(3);

    private final NimbusJwtDecoder jwtDecoder;

    /**
     * Creates the verifier. The keys are fetched with the first token, not now.
     *
     * @param authProperties the client ID and where the keys are
     * @throws UncheckedIOException if the address of the keys is not one that can be fetched
     */
    GoogleTokenVerifier(AuthProperties authProperties) {
        jwtDecoder = NimbusJwtDecoder.withJwkSource(keys(authProperties))
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .build();

        // Refuses a token that has ended or has not started yet, allowing clocks to differ by a minute.
        JwtTimestampValidator timestampValidator = new JwtTimestampValidator();
        timestampValidator.setAllowEmptyExpiryClaim(false);
        String clientId = authProperties.googleClientId();
        jwtDecoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                timestampValidator,
                new JwtClaimValidator<Object>("iss",
                        issuer -> issuer != null && ISSUERS.contains(issuer.toString())),
                new JwtClaimValidator<List<String>>("aud",
                        audience -> !clientId.isEmpty() && List.of(clientId).equals(audience)),
                new JwtClaimValidator<Object>("email_verified", Boolean.TRUE::equals),
                new JwtClaimValidator<Object>("sub", GoogleTokenVerifier::isText),
                new JwtClaimValidator<Object>("email", GoogleTokenVerifier::isText)));
    }

    /**
     * Gives Google's public keys. They are fetched when needed and kept for a while, and fetched
     * again when a token names a key that is not among them. Nimbus's limit on how often that happens
     * is off, because a token refused by the limit looks like a failure of the server. The limit on
     * requests bounds it instead (plan step 2.4).
     *
     * @param authProperties where the keys are
     * @return the source of the keys
     * @throws UncheckedIOException if the address is not one that can be fetched
     */
    private static JWKSource<SecurityContext> keys(AuthProperties authProperties) {
        URL url;
        try {
            url = authProperties.googleKeysUrl().toURL();
        } catch (MalformedURLException invalid) {
            throw new UncheckedIOException(invalid);
        }
        int timeout = (int) KEYS_TIMEOUT.toMillis();
        return JWKSourceBuilder.create(url, new DefaultResourceRetriever(timeout, timeout))
                .rateLimited(false)
                .build();
    }

    /**
     * Checks a token and reads its user.
     *
     * @param idToken the token as the app received it from Google
     * @return the user, or empty if the token is not a good one
     * @throws org.springframework.security.oauth2.jwt.JwtException if the token could not be checked,
     *         for example because Google's keys cannot be fetched
     */
    Optional<GoogleUser> verify(String idToken) {
        try {
            Jwt token = jwtDecoder.decode(idToken);
            return Optional.of(new GoogleUser(token.getSubject(), token.getClaimAsString("email"),
                    token.getClaimAsString("name"), token.getClaimAsString("nonce")));
        } catch (BadJwtException refused) {
            // Not logged, because the reason can quote the token's content.
            return Optional.empty();
        }
    }

    /**
     * Tells whether a claim holds text.
     *
     * @param claim the value of the claim, or null
     * @return true if it is a string that is not blank
     *
     * Throws no exceptions.
     */
    private static boolean isText(Object claim) {
        return claim instanceof String text && !text.isBlank();
    }
}
