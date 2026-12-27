package io.github.rj_4.spendcairn.common;

import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

/**
 * The base of an entity whose ID the application sets itself. Without it Spring Data takes such an
 * entity for a stored one, so {@code save} would read the row first and overwrite one that exists.
 * With it {@code save} only inserts, and the database refuses a second row with the same ID.
 *
 * @param <K> the type of the ID
 */
@MappedSuperclass
public abstract class AssignedIdEntity<K> implements Persistable<K> {

    /** Not a column. True once the row is in the database. */
    @Transient
    private boolean stored;

    /**
     * Creates the base of an entity that is not stored yet.
     *
     * Throws no exceptions.
     */
    protected AssignedIdEntity() {
    }

    /**
     * Tells {@code save} whether to insert this entity.
     *
     * @return true if it was neither read from the database nor added to it
     *
     * Throws no exceptions.
     */
    @Override
    public boolean isNew() {
        return !stored;
    }

    /**
     * Notes that the row is in the database. JPA calls it after it reads or inserts the entity.
     *
     * Throws no exceptions.
     */
    @PostLoad
    @PostPersist
    void markStored() {
        stored = true;
    }
}
