package io.github.rj_4.spendcairn.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * The rules of sessions (AUTH-6, design section 5.2). A session is a random token that the app holds
 * and sends with each request. The server stores only its SHA-256, so the database gives nobody a
 * token. A session ends at logout, or when it has not been used for 30 days.
 */
@Service
class SessionService {

    /** A session ends when its last use is longer ago than this. */
    static final Duration IDLE_LIMIT = Duration.ofDays(30);

    /** The last use is written again only when it is this old, so that not every request writes. */
    static final Duration NOTE_USE_AFTER = Duration.ofMinutes(5);

    /** 256 random bits. */
    private static final int TOKEN_BYTES = 32;

    private final SecureRandom random = new SecureRandom();
    private final SessionRepository sessions;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param sessions reads and writes the sessions
     * @param clock    tells the time
     *
     * Throws no exceptions.
     */
    SessionService(SessionRepository sessions, Clock clock) {
        this.sessions = sessions;
        this.clock = clock;
    }

    /**
     * Starts a session, and removes the sessions of all users that have ended.
     *
     * @param userId the user who has logged in
     * @return the token, 256 random bits in base64url. It cannot be read again later.
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    String start(UUID userId) {
        Instant now = clock.instant();
        sessions.deleteUsedBefore(now.minus(IDLE_LIMIT));
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.insert(hash(token), userId, now);
        return token;
    }

    /**
     * Uses a session: finds its user, and notes the use if the last one noted is 5 minutes old.
     *
     * @param token the token as the app sent it
     * @return the user, or empty if no session has this token or it has ended
     * @throws org.springframework.dao.DataAccessException if the database cannot be read or written
     */
    Optional<UUID> use(String token) {
        Instant now = clock.instant();
        byte[] tokenHash = hash(token);
        return sessions.findUsedSince(tokenHash, now.minus(IDLE_LIMIT)).map(session -> {
            if (!session.lastUsed().isAfter(now.minus(NOTE_USE_AFTER))) {
                sessions.updateLastUsed(tokenHash, now);
            }
            return session.userId();
        });
    }

    /**
     * Ends a session at once. Nothing happens if no session has this token.
     *
     * @param token the token of the session
     * @throws org.springframework.dao.DataAccessException if the database cannot be written
     */
    void end(String token) {
        sessions.delete(hash(token));
    }

    /**
     * Gives the form in which a token is stored. A token is long and random, so a fast hash without
     * salt is enough: nobody can guess a token that would give a stored hash.
     *
     * @param token the token
     * @return the SHA-256 of the token's text
     * @throws IllegalStateException if Java has no SHA-256, which every Java must have
     */
    private static byte[] hash(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
