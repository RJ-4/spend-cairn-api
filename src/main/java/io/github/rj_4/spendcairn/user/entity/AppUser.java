package io.github.rj_4.spendcairn.user.entity;

import io.github.rj_4.spendcairn.user.enums.AccountStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * An account, a row of {@code app_user}. Only the columns that the code uses are mapped; the database
 * fills the others with their defaults.
 */
@Entity
@Table(name = "app_user")
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private String displayName;

    // Never written from here: a new account gets the database's default, and storing a change of an
    // account cannot undo a block that was made meanwhile.
    @Enumerated(EnumType.STRING)
    @Column(insertable = false, updatable = false)
    private AccountStatus status;

    private Integer noticeVersion;

    private Instant noticeAcceptedAt;

    /**
     * For JPA, which fills the fields of a row that it reads.
     *
     * Throws no exceptions.
     */
    protected AppUser() {
    }

    /**
     * Makes a new account. Its ID is given when it is saved.
     *
     * @param displayName the name shown in the app, 1 to 50 characters
     *
     * Throws no exceptions.
     */
    public AppUser(String displayName) {
        this.displayName = displayName;
    }

    /**
     * Gives the ID of the account.
     *
     * @return the ID, or null before the account is saved
     *
     * Throws no exceptions.
     */
    public UUID getId() {
        return id;
    }

    /**
     * Gives the name shown in the app.
     *
     * @return the name
     *
     * Throws no exceptions.
     */
    public String getDisplayName() {
        return displayName;
    }

    /**
     * Gives the version of the privacy notice that the user accepted last.
     *
     * @return the version, or null if none is accepted
     *
     * Throws no exceptions.
     */
    public Integer getNoticeVersion() {
        return noticeVersion;
    }
}
