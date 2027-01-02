package io.github.rj_4.spendcairn.common;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/** Reads an ID that a caller wrote. */
public final class IdText {

    /** Only the usual form. {@code UUID.fromString} alone also takes shorter groups. */
    private static final Pattern UUID_FORM =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    /**
     * Makes nothing: the class only has static methods.
     *
     * Throws no exceptions.
     */
    private IdText() {
    }

    /**
     * Reads a value that should be a UUID of the usual 36-character form.
     *
     * @param value what was sent, which may be null or not text
     * @return the ID, or none if the value is no such text
     *
     * Throws no exceptions.
     */
    public static Optional<UUID> uuid(Object value) {
        return value instanceof String text && UUID_FORM.matcher(text).matches()
                ? Optional.of(UUID.fromString(text))
                : Optional.empty();
    }
}
