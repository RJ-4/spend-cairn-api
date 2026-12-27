package io.github.rj_4.spendcairn.auth.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** How the version of the app is read and compared (APP-2). */
class AppVersionTest {

    /**
     * Checks that a version with three numbers is read, and that a suffix does not count.
     *
     * @param written  the text
     * @param expected the version that it states
     * @throws AssertionError if it is read differently
     */
    @ParameterizedTest
    @CsvSource({"0.1.0, 0.1.0", "0.1.0-debug, 0.1.0", "12.34.56, 12.34.56", "1.02.3, 1.2.3", "1.2.3-, 1.2.3"})
    void app2AVersionIsReadWithoutItsSuffix(String written, String expected) {
        assertThat(AppVersion.parse(written).orElseThrow()).hasToString(expected);
    }

    /**
     * Checks that anything else is not taken for a version.
     *
     * @param written the text, which may be null
     * @throws AssertionError if it is read as a version
     */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"1", "1.2", "1.2.3.4", "v1.2.3", "1.2.x", "-debug", "1.2.3debug", "-1.2.3", " 1.2.3",
            "1.2.9999999999", "latest"})
    void app2AnythingElseIsNotAVersion(String written) {
        assertThat(AppVersion.parse(written)).isEmpty();
    }

    /**
     * Checks that versions are compared number by number and not as text.
     *
     * @param older the older version
     * @param newer the newer version
     * @throws AssertionError if they are ordered differently
     */
    @ParameterizedTest
    @CsvSource({"0.9.0, 0.10.0", "0.1.9, 0.1.10", "9.0.0, 10.0.0", "0.9.9, 1.0.0", "1.1.9, 1.2.0"})
    void app2NumbersAreComparedAsNumbers(String older, String newer) {
        AppVersion first = AppVersion.parse(older).orElseThrow();
        AppVersion second = AppVersion.parse(newer).orElseThrow();

        assertThat(first).isLessThan(second);
        assertThat(second).isGreaterThan(first);
    }

    /**
     * Checks that a version with a suffix is the same as the one without.
     *
     * @throws AssertionError if they differ
     */
    @Test
    void app2ATestVersionCountsAsItsVersion() {
        assertThat(AppVersion.parse("0.1.0-debug").orElseThrow())
                .isEqualByComparingTo(AppVersion.parse("0.1.0").orElseThrow());
    }
}
