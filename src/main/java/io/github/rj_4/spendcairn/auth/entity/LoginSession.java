package io.github.rj_4.spendcairn.auth.entity;

import io.github.rj_4.spendcairn.common.AssignedIdEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * A session, a row of {@code login_session}. It is known by the hash of its token. Every time is given
 * by the application, so that the database's own clock plays no part.
 */
@Entity
@Table(name = "login_session")
public class LoginSession extends AssignedIdEntity<byte[]> {

    @Id
    private byte[] tokenHash;

    private UUID userId;

    private Instant createdAt;

    private Instant lastUsedAt;

    /**
     * For JPA, which fills the fields of a row that it reads.
     *
     * Throws no exceptions.
     */
    protected LoginSession() {
    }

    /**
     * Makes a session that starts now.
     *
     * @param tokenHash the hash of its token
     * @param userId    the user who is logged in
     * @param now       the time of the login
     *
     * Throws no exceptions.
     */
    public LoginSession(byte[] tokenHash, UUID userId, Instant now) {
        this.tokenHash = tokenHash;
        this.userId = userId;
        this.createdAt = now;
        this.lastUsedAt = now;
    }

    /**
     * Gives the key of the session.
     *
     * @return the hash of its token
     *
     * Throws no exceptions.
     */
    @Override
    public byte[] getId() {
        return tokenHash;
    }

    /**
     * Gives the user who is logged in.
     *
     * @return the ID of the account
     *
     * Throws no exceptions.
     */
    public UUID getUserId() {
        return userId;
    }

    /**
     * Gives when the session was last noted as used.
     *
     * @return the time
     *
     * Throws no exceptions.
     */
    public Instant getLastUsedAt() {
        return lastUsedAt;
    }
}
