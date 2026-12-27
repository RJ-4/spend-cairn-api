package io.github.rj_4.spendcairn.auth.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * The one-time values of logins that have started (design section 5.1). A value works once, for 5
 * minutes. They are kept in memory only, so a restart ends the logins that are under way. The number
 * kept is limited, so that requests cannot fill the memory: when it is full, the oldest value goes.
 */
@Component
class NonceStore {

    static final Duration LIFETIME = Duration.ofMinutes(5);
    static final int CAPACITY = 10_000;

    private static final int RANDOM_BYTES = 32;

    private final SecureRandom secureRandom = new SecureRandom();
    private final Clock clock;

    /** When each value ends, in the order in which the values were made. Guarded by itself. */
    private final Map<String, Instant> expiryByNonce = new LinkedHashMap<>() {
        /**
         * Removes the oldest value when a new one makes the store too large.
         *
         * @param eldest the oldest entry
         * @return true if it must go
         *
         * Throws no exceptions.
         */
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Instant> eldest) {
            return size() > CAPACITY;
        }
    };

    /**
     * Creates an empty store.
     *
     * @param clock tells the time
     *
     * Throws no exceptions.
     */
    NonceStore(Clock clock) {
        this.clock = clock;
    }

    /**
     * Makes a new value and remembers it.
     *
     * @return 32 random bytes as text that is safe in a URL
     *
     * Throws no exceptions.
     */
    String create() {
        byte[] bytes = new byte[RANDOM_BYTES];
        secureRandom.nextBytes(bytes);
        String nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        synchronized (expiryByNonce) {
            expiryByNonce.put(nonce, clock.instant().plus(LIFETIME));
        }
        return nonce;
    }

    /**
     * Uses a value up. Of two calls with the same value, only one succeeds.
     *
     * @param nonce the value, or null
     * @return true if it was made here, has not been used and has not ended
     *
     * Throws no exceptions.
     */
    boolean consume(String nonce) {
        Instant expiry;
        synchronized (expiryByNonce) {
            expiry = expiryByNonce.remove(nonce);
        }
        return expiry != null && clock.instant().isBefore(expiry);
    }
}
