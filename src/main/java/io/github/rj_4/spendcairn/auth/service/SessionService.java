package io.github.rj_4.spendcairn.auth.service;

import io.github.rj_4.spendcairn.auth.entity.LoginSession;
import io.github.rj_4.spendcairn.auth.repository.LoginSessionRepository;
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
import org.springframework.transaction.annotation.Transactional;

/**
 * The rules of sessions (AUTH-6, design section 5.2). A session is a random token that the app holds
 * and sends with each request. The server stores only its SHA-256, so the database gives nobody a
 * token. A session ends at logout, or when it has not been used for 30 days.
 */
@Service
public class SessionService {

    /** A session ends when its last use is longer ago than this. */
    static final Duration IDLE_LIMIT = Duration.ofDays(30);

    /** The last use is written again only when it is this old, so that not every request writes. */
    static final Duration NOTE_USE_AFTER = Duration.ofMinutes(5);

    /** 256 random bits. */
    private static final int TOKEN_BYTES = 32;

    private final SecureRandom secureRandom = new SecureRandom();
    private final LoginSessionRepository loginSessionRepository;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param loginSessionRepository reads and writes the sessions
     * @param clock                  tells the time
     *
     * Throws no exceptions.
     */
    SessionService(LoginSessionRepository loginSessionRepository, Clock clock) {
        this.loginSessionRepository = loginSessionRepository;
        this.clock = clock;
    }

    /**
     * Starts a session, and removes the sessions of all users that have ended.
     *
     * <p>The new session is written first. Writing it locks the account, which a deletion of the account
     * locks before the sessions. In the other order, a login that had removed an ended session of the
     * account and a deletion of the account would wait for each other (PROF-3).
     *
     * @param userId the user who has logged in
     * @return the token, 256 random bits in base64url. It cannot be read again later.
     * @throws org.springframework.dao.DataAccessException           if the database cannot be written
     * @throws org.springframework.transaction.TransactionException  if no transaction can be started
     *                                                               or committed
     */
    @Transactional
    String start(UUID userId) {
        Instant now = clock.instant();
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        loginSessionRepository.saveAndFlush(new LoginSession(hash(token), userId, now));
        loginSessionRepository.deleteUsedBefore(now.minus(IDLE_LIMIT));
        return token;
    }

    /**
     * Uses a session: finds its user, and notes the use if the last one noted is 5 minutes old.
     *
     * @param token the token as the app sent it
     * @return the user, or empty if no session has this token or it has ended, also if it was removed
     *         while its use was noted
     * @throws org.springframework.dao.DataAccessException           if the database cannot be read or
     *                                                               written
     * @throws org.springframework.transaction.TransactionException  if no transaction can be started
     *                                                               or committed
     */
    @Transactional
    public Optional<UUID> use(String token) {
        Instant now = clock.instant();
        byte[] tokenHash = hash(token);
        return loginSessionRepository
                .findByTokenHashAndLastUsedAtGreaterThanEqual(tokenHash, now.minus(IDLE_LIMIT))
                // No row is changed if a logout or the deletion of the account removed it meanwhile.
                .filter(session -> session.getLastUsedAt().isAfter(now.minus(NOTE_USE_AFTER))
                        || loginSessionRepository.updateLastUsed(tokenHash, now) == 1)
                .map(LoginSession::getUserId);
    }

    /**
     * Ends a session at once. Nothing happens if no session has this token.
     *
     * @param token the token of the session
     * @throws org.springframework.dao.DataAccessException           if the database cannot be written
     * @throws org.springframework.transaction.TransactionException  if no transaction can be started
     *                                                               or committed
     */
    @Transactional
    public void end(String token) {
        loginSessionRepository.deleteByTokenHash(hash(token));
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
