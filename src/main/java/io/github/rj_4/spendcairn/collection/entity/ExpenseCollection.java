package io.github.rj_4.spendcairn.collection.entity;

import io.github.rj_4.spendcairn.common.AssignedIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A row of {@code collection}: a named group of expenses (COL-1). It is not called {@code Collection},
 * which is a type of Java.
 */
@Entity
@Table(name = "collection")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExpenseCollection extends AssignedIdEntity<UUID> {

    /** The ID that the app made. */
    @Id
    private UUID id;

    /** The user who owns it. */
    private UUID userId;

    /** The name, different from those of the user's other collections, ignoring capitals. */
    private String name;

    /** The database sets it for a new row. */
    @Column(insertable = false, updatable = false)
    private Instant createdAt;
}
