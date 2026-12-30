package io.github.rj_4.spendcairn.reporting.model;

import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The words that a description must hold to match a search (LIST-6). Every word must be in it, in any
 * order, ignoring capitals. The list and its totals take the same value, so that they agree (MON-10).
 *
 * @param patterns one {@code ILIKE} pattern for each word, all of which a description must match, with a
 *                 space between them. A word holds no space, so a query takes them apart with
 *                 {@code string_to_array}. Never empty: without a word it is the pattern that every
 *                 description matches. A list is not used, because Hibernate writes one into a query as a
 *                 record.
 */
public record DescriptionSearch(String patterns) {

    /** No search: every description matches. */
    public static final DescriptionSearch NONE = new DescriptionSearch("%");

    private static final Pattern SPACES = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    /** The characters that {@code ILIKE} would read as a pattern, and the one that switches that off. */
    private static final Pattern SPECIAL = Pattern.compile("[\\\\%_]");

    /**
     * Takes a text apart at its spaces.
     *
     * @param text what was searched for
     * @return a search for each of its words, or {@link #NONE} if it has none
     *
     * Throws no exceptions.
     */
    public static DescriptionSearch of(String text) {
        String patterns = SPACES.splitAsStream(text)
                .filter(word -> !word.isEmpty())
                .map(word -> "%" + SPECIAL.matcher(word).replaceAll("\\\\$0") + "%")
                .collect(Collectors.joining(" "));
        return patterns.isEmpty() ? NONE : new DescriptionSearch(patterns);
    }
}
