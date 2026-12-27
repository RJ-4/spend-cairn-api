package io.github.rj_4.spendcairn.auth.config;

import java.net.URI;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The settings of the login, from {@code spendcairn.auth} in {@code application.yml}.
 *
 * @param googleClientId the "Web" client ID that an ID token must be made for. Empty lets nobody in.
 * @param allowedEmails  the addresses that may log in, kept in lower case (AUTH-3). Empty lets
 *                       nobody in.
 * @param googleKeysUrl  where the public keys that sign the ID tokens are
 */
@ConfigurationProperties("spendcairn.auth")
public record AuthProperties(String googleClientId, Set<String> allowedEmails, URI googleKeysUrl) {

    /**
     * Cleans the settings: no spaces around a value, no empty address, and the addresses in lower
     * case.
     *
     * @throws NullPointerException if {@code googleKeysUrl} is missing
     */
    public AuthProperties {
        googleClientId = googleClientId == null ? "" : googleClientId.strip();
        allowedEmails = allowedEmails == null ? Set.of() : allowedEmails.stream()
                .map(AuthProperties::normalized)
                .filter(email -> !email.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        Objects.requireNonNull(googleKeysUrl, "spendcairn.auth.google-keys-url");
    }

    /**
     * Tells whether an address is on the list, without regard to case (AUTH-3).
     *
     * @param email the address
     * @return true if it may log in
     * @throws NullPointerException if {@code email} is null
     */
    public boolean allows(String email) {
        return allowedEmails.contains(normalized(email));
    }

    /**
     * Brings an address into the form in which addresses are compared.
     *
     * @param email the address
     * @return the address without spaces around it, in lower case
     * @throws NullPointerException if {@code email} is null
     */
    private static String normalized(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
