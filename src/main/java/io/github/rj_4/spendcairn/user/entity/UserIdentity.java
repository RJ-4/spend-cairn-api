package io.github.rj_4.spendcairn.user.entity;

import io.github.rj_4.spendcairn.common.AssignedIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** A way to log in to an account, a row of {@code user_identity}. */
@Entity
@Table(name = "user_identity")
public class UserIdentity extends AssignedIdEntity<UserIdentityKey> {

    @EmbeddedId
    private UserIdentityKey id;

    // A login never moves to another account.
    @Column(updatable = false)
    private UUID userId;

    private String email;

    /**
     * For JPA, which fills the fields of a row that it reads.
     *
     * Throws no exceptions.
     */
    protected UserIdentity() {
    }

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
     * Gives the key of the login.
     *
     * @return the kind of login and the provider's ID of the user
     *
     * Throws no exceptions.
     */
    @Override
    public UserIdentityKey getId() {
        return id;
    }

    /**
     * Gives the account that this login opens.
     *
     * @return the ID of the account
     *
     * Throws no exceptions.
     */
    public UUID getUserId() {
        return userId;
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
