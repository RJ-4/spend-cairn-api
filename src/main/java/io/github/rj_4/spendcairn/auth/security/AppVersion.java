package io.github.rj_4.spendcairn.auth.security;

import java.util.Comparator;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The version of the Android app, such as 0.1.0. Versions are compared number by number, so 0.10.0 is
 * newer than 0.9.0.
 *
 * @param major the first number
 * @param minor the second number
 * @param patch the third number
 */
record AppVersion(int major, int minor, int patch) implements Comparable<AppVersion> {

    /** Three numbers, and perhaps a suffix such as {@code -debug}, which does not count. */
    private static final Pattern FORM = Pattern.compile("(\\d{1,9})\\.(\\d{1,9})\\.(\\d{1,9})(?:-.*)?");

    private static final Comparator<AppVersion> ORDER = Comparator.comparingInt(AppVersion::major)
            .thenComparingInt(AppVersion::minor)
            .thenComparingInt(AppVersion::patch);

    /**
     * Reads a version.
     *
     * @param text the version as written, or null
     * @return the version, or empty if the text is missing or does not have the form x.y.z
     *
     * Throws no exceptions.
     */
    static Optional<AppVersion> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        Matcher numbers = FORM.matcher(text);
        if (!numbers.matches()) {
            return Optional.empty();
        }
        return Optional.of(new AppVersion(Integer.parseInt(numbers.group(1)), Integer.parseInt(numbers.group(2)),
                Integer.parseInt(numbers.group(3))));
    }

    /**
     * Compares two versions.
     *
     * @param other the other version
     * @return below 0 if this one is older, 0 if they are the same, above 0 if it is newer
     * @throws NullPointerException if {@code other} is null
     */
    @Override
    public int compareTo(AppVersion other) {
        return ORDER.compare(this, other);
    }

    /**
     * Writes the version.
     *
     * @return the three numbers, such as "0.1.0"
     *
     * Throws no exceptions.
     */
    @Override
    public String toString() {
        return major + "." + minor + "." + patch;
    }
}
