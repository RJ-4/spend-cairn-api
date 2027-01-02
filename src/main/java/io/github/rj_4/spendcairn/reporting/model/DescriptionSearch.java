package io.github.rj_4.spendcairn.reporting.model;

import io.github.rj_4.spendcairn.common.ApiException;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;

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

    /** The most characters of a search, those of the longest description (MON-8). */
    private static final int LONGEST = 200;

    private static final Pattern SPACES = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    /**
     * Reads the search of a list, which may be sent once: at most 200 characters that the database can
     * store (LIST-6, COL-9).
     *
     * @param values every value that was sent, or null
     * @return the words to search for, or {@link #NONE} if none was sent or it is blank
     * @throws ApiException 400 {@code INVALID_REQUEST} if it was sent twice, is too long or has a character
     *                      that the database cannot store. The text of the refusal repeats nothing.
     */
    public static DescriptionSearch sent(List<String> values) {
        if (values == null) {
            return NONE;
        }
        if (values.size() > 1) {
            throw refused("The search may be sent once.");
        }
        String text = values.getFirst();
        if (text.codePointCount(0, text.length()) > LONGEST) {
            throw refused("The search must be at most 200 characters.");
        }
        if (text.codePoints().anyMatch(character -> character == 0
                || (character >= Character.MIN_SURROGATE && character <= Character.MAX_SURROGATE))) {
            throw refused("The search has a character that cannot be stored.");
        }
        return of(text);
    }

    /**
     * Makes the refusal of a search.
     *
     * @param detail a fixed sentence, which repeats nothing that was sent
     * @return the refusal
     *
     * Throws no exceptions.
     */
    private static ApiException refused(String detail) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", detail);
    }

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
