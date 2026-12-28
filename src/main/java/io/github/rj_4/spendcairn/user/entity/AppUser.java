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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * An account, a row of {@code app_user}. Only the columns that the code uses are mapped; the database
 * fills the others with their defaults.
 */
@Entity
@Table(name = "app_user")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AppUser {

    /** The ID of the account, or null before the account is saved. */
    @Getter
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** The name shown in the app. */
    @Getter
    private String displayName;

    // Never written from here: a new account gets the database's default, and storing a change of an
    // account cannot undo a block that was made meanwhile.
    @Enumerated(EnumType.STRING)
    @Column(insertable = false, updatable = false)
    private AccountStatus status;

    /** The version of the privacy notice that the user accepted last, or null if none is accepted. */
    @Getter
    private Integer noticeVersion;

    private Instant noticeAcceptedAt;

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
}
