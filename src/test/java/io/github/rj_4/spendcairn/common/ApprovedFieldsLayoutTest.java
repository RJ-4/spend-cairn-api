package io.github.rj_4.spendcairn.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import org.flywaydb.core.internal.logging.slf4j.Slf4jLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** Which fields reach the console, logged through {@code logback.xml} as everything is. */
@ExtendWith(OutputCaptureExtension.class)
class ApprovedFieldsLayoutTest {

    private static final Logger OURS = LoggerFactory.getLogger(ApprovedFieldsLayoutTest.class);
    private static final Logger LIBRARY = LoggerFactory.getLogger("org.example.library");

    /**
     * Checks a library's line: the level, logger and place, and no message, whether the values were
     * filled into it or written into its text, and no key-value pair.
     *
     * @param output what is written to the console
     * @throws AssertionError if a value appears, or a field is missing
     */
    @Test
    void sec6ALibrarysMessageIsNotWritten(CapturedOutput output) {
        LIBRARY.atWarn().addKeyValue("route", "planted-pair").log("planted-text {}", "planted-argument");

        assertThat(output.getAll())
                .contains("WARN [", "] org.example.library at " + ApprovedFieldsLayoutTest.class.getName()
                        + ".sec6ALibrarysMessageIsNotWritten(ApprovedFieldsLayoutTest.java:")
                .doesNotContain("planted");
    }

    /**
     * Checks a line of our own code: the text of the message without the values filled into it, and
     * only the approved key-value pairs.
     *
     * @param output what is written to the console
     * @throws AssertionError if a value appears, or a field is missing
     */
    @Test
    void sec6OurMessageIsWrittenWithoutItsValuesAndWithApprovedPairsOnly(CapturedOutput output) {
        OURS.atInfo().addKeyValue("status", 200).addKeyValue("email", "planted-pair")
                .log("Done for {}", "planted-argument");

        assertThat(output.getAll())
                .contains(ApprovedFieldsLayoutTest.class.getName() + " - Done for {} status=200")
                .doesNotContain("planted");
    }

    /**
     * Checks Spring Boot's first line, which it logs under the name of the application's class and
     * which names the user and folder of this PC.
     *
     * @param output what is written to the console
     * @throws AssertionError if the message appears, or the place that logged it is not named
     */
    @Test
    void sec6SpringBootsStartLineNamesNoUserOrFolder(CapturedOutput output) {
        SpringApplication springApplication = new SpringApplication(Object.class);
        springApplication.setMainApplicationClass(ApprovedFieldsLayoutTest.class);
        springApplication.setWebApplicationType(WebApplicationType.NONE);

        springApplication.run().close();

        assertThat(output.getAll())
                .contains(ApprovedFieldsLayoutTest.class.getName() + " at org.springframework.boot.StartupInfoLogger.")
                .doesNotContain("using Java", "started by");
    }

    /**
     * Checks that a line of Flyway, which like Tomcat logs through a class of its own, names the place
     * that called it, not that class.
     *
     * @param output what is written to the console
     * @throws AssertionError if the wrapper is named
     */
    @Test
    void sec6ALoggingWrapperIsPassedOver(CapturedOutput output) {
        new Slf4jLog(LoggerFactory.getLogger("org.example.wrapped")).warn("planted-wrapped");

        assertThat(output.getAll())
                .contains("org.example.wrapped at " + ApprovedFieldsLayoutTest.class.getName()
                        + ".sec6ALoggingWrapperIsPassedOver(")
                .doesNotContain("planted");
    }

    /**
     * Checks that an exception gives its class, places, suppressed exceptions and causes, and the
     * database's code, but no message of any of them.
     *
     * @param output what is written to the console
     * @throws AssertionError if a message appears, or a field is missing
     */
    @Test
    void sec6AnExceptionIsWrittenWithoutAnyMessage(CapturedOutput output) {
        SQLException cause = new SQLException("planted-database", "23505");
        cause.addSuppressed(new IllegalStateException("planted-suppressed-of-the-cause"));
        Exception failure = new IllegalStateException("planted-top", cause);
        failure.addSuppressed(new IllegalArgumentException("planted-suppressed"));

        OURS.error("Failed", failure);
        LIBRARY.error("planted-text", new SQLException("planted-database", "planted-state"));

        assertThat(output.getAll())
                .contains("java.lang.IllegalStateException", "\tat " + ApprovedFieldsLayoutTest.class.getName(),
                        "Suppressed: java.lang.IllegalArgumentException",
                        "Caused by: java.sql.SQLException (SQLSTATE 23505)",
                        "Suppressed: java.lang.IllegalStateException", "java.sql.SQLException")
                .doesNotContain("planted");
    }

    /**
     * Checks that causes which point back at each other are written once.
     *
     * @param output what is written to the console
     * @throws AssertionError if a message appears, or the second exception is missing
     */
    @Test
    void sec6CausesThatPointBackAtEachOtherEnd(CapturedOutput output) {
        Exception first = new IllegalStateException("planted-first");
        Exception second = new IllegalArgumentException("planted-second", first);
        first.initCause(second);

        OURS.error("Failed", first);

        assertThat(output.getAll())
                .contains("Caused by: java.lang.IllegalArgumentException",
                        "Caused by: java.lang.IllegalStateException (already written)")
                .doesNotContain("planted");
    }
}
