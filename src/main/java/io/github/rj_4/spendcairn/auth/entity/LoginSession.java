package io.github.rj_4.spendcairn.auth.entity;

import io.github.rj_4.spendcairn.common.AssignedIdEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A session, a row of {@code login_session}. It is known by the hash of its token. Every time is given
 * by the application, so that the database's own clock plays no part.
 */
@Entity
@Table(name = "login_session")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoginSession extends AssignedIdEntity<byte[]> {

    @Id
    private byte[] tokenHash;

    /** The ID of the account of the user who is logged in. */
    @Getter
    private UUID userId;

    private Instant createdAt;

    /** When the session was last noted as used. */
    @Getter
    private Instant lastUsedAt;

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
}
