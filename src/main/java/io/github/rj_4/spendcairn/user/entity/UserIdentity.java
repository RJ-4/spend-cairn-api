package io.github.rj_4.spendcairn.user.entity;

import io.github.rj_4.spendcairn.common.AssignedIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A way to log in to an account, a row of {@code user_identity}. */
@Entity
@Table(name = "user_identity")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserIdentity extends AssignedIdEntity<UserIdentityKey> {

    /** The key of the login: the kind of login and the provider's ID of the user. */
    @Getter
    @EmbeddedId
    private UserIdentityKey id;

    /** The ID of the account that this login opens. */
    @Getter
    // A login never moves to another account.
    @Column(updatable = false)
    private UUID userId;

    private String email;

    /**
     * Makes a new login of an account.
     *
     * @param id     the kind of login and the provider's ID of the user
     * @param userId the account
     * @param email  the email address of the login
     *
     * Throws no exceptions.
     */
    public UserIdentity(UserIdentityKey id, UUID userId, String email) {
        this.id = id;
        this.userId = userId;
        this.email = email;
    }

    /**
     * Sets the email address of the login. On an entity read in a transaction, the change is stored
     * when the transaction commits.
     *
     * @param email the address now
     *
     * Throws no exceptions.
     */
    public void changeEmail(String email) {
        this.email = email;
    }
}
