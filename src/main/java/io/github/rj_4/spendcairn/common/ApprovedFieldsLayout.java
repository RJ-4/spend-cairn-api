package io.github.rj_4.spendcairn.common;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.StackTraceElementProxy;
import ch.qos.logback.classic.spi.ThrowableProxy;
import ch.qos.logback.core.LayoutBase;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.event.KeyValuePair;

/**
 * Writes a log event with the approved fields only (SEC-6, design section 10.1): time, level, thread
 * and logger, then either our own message or the place in the code that logged, and the types and
 * places of an exception. {@code logback.xml} uses it for everything that is logged, also by
 * libraries, so a new field or library cannot bring personal data into the log by itself.
 *
 * <p>A library's message is left out, because it can quote what a caller sent or what the database
 * holds. So is the message of every exception, its causes and its suppressed exceptions. Of a message
 * of our own code, the text is written without the values filled into it, followed by the values named
 * in {@link #APPROVED_KEYS}. Markers and the MDC are never written.
 *
 * <p>A message is our own only if both the logger and the code that logged are ours. A library can
 * log under the name of our class: a Spring class that ours extends does so.
 */
public class ApprovedFieldsLayout extends LayoutBase<ILoggingEvent> {

    /** Begins the name of every class of our own code, and so of its loggers. */
    private static final String OWN_PACKAGE = "io.github.rj_4.spendcairn.";

    /** The only key-value pairs that are written, and only with a message of our own code. */
    private static final Set<String> APPROVED_KEYS = Set.of("method", "route", "status", "durationMs");

    /**
     * Libraries log through classes of their own. They are passed over, so that the place that is
     * written is the one that had something to say.
     */
    private static final List<String> LOGGING_WRAPPERS =
            List.of("org.apache.juli.logging", "org.flywaydb.core.internal.logging");

    /** The form of an SQLSTATE, the database's code for what went wrong. */
    private static final Pattern SQL_STATE = Pattern.compile("[0-9A-Z]{5}");

    /**
     * Makes the layout ready, when Logback reads its settings.
     *
     * Throws no exceptions.
     */
    @Override
    public void start() {
        if (getContext() instanceof LoggerContext context) {
            context.getFrameworkPackages().addAll(LOGGING_WRAPPERS);
        }
        super.start();
    }

    /**
     * Writes one event.
     *
     * @param event what is being logged
     * @return the text of the event, of one or more lines, ending with a line break
     *
     * Throws no exceptions.
     */
    @Override
    public String doLayout(ILoggingEvent event) {
        StringBuilder text = new StringBuilder()
                .append(event.getInstant()).append(' ').append(event.getLevel())
                .append(" [").append(event.getThreadName()).append("] ")
                .append(event.getLoggerName());
        if (isOwnMessage(event)) {
            appendOwnMessage(text, event);
        } else {
            appendPlace(text, event);
        }
        text.append(System.lineSeparator());
        if (event.getThrowableProxy() != null) {
            appendException(text, "", event.getThrowableProxy());
        }
        return text.toString();
    }

    /**
     * Tells whether our own code wrote the message. The logger's name alone does not show it, because
     * a Spring class that ours extends logs under the name of our class.
     *
     * @param event the event
     * @return whether the logger and the code that called it are both ours; not if that code is unknown
     *
     * Throws no exceptions.
     */
    private static boolean isOwnMessage(ILoggingEvent event) {
        StackTraceElement[] caller = event.getCallerData();
        return event.getLoggerName().startsWith(OWN_PACKAGE)
                && caller != null && caller.length > 0
                && caller[0].getClassName().startsWith(OWN_PACKAGE);
    }

    /**
     * Writes a message of our own code, without the values filled into it, and the approved key-value
     * pairs.
     *
     * @param text  where to write
     * @param event an event that our own code logged
     *
     * Throws no exceptions.
     */
    private static void appendOwnMessage(StringBuilder text, ILoggingEvent event) {
        text.append(" - ").append(event.getMessage());
        List<KeyValuePair> pairs = event.getKeyValuePairs();
        if (pairs == null) {
            return;
        }
        for (KeyValuePair pair : pairs) {
            if (APPROVED_KEYS.contains(pair.key)) {
                text.append(' ').append(pair.key).append('=').append(pair.value);
            }
        }
    }

    /**
     * Writes the class, method and line that logged, which stand for a message that is left out.
     *
     * @param text  where to write
     * @param event the event
     *
     * Throws no exceptions.
     */
    private static void appendPlace(StringBuilder text, ILoggingEvent event) {
        StackTraceElement[] caller = event.getCallerData();
        if (caller != null && caller.length > 0) {
            text.append(" at ").append(caller[0]);
        }
    }

    /**
     * Writes an exception, its suppressed exceptions and its causes: the class of each, the SQLSTATE of
     * a database error, and the places it was thrown through.
     *
     * @param text      where to write
     * @param label     what the exception is to the one before it, such as "Caused by: "
     * @param exception the exception
     *
     * Throws no exceptions.
     */
    private static void appendException(StringBuilder text, String label, IThrowableProxy exception) {
        text.append(label).append(exception.getClassName());
        if (exception instanceof ThrowableProxy proxy && proxy.getThrowable() instanceof SQLException failure
                && failure.getSQLState() != null && SQL_STATE.matcher(failure.getSQLState()).matches()) {
            text.append(" (SQLSTATE ").append(failure.getSQLState()).append(')');
        }
        // Logback gives an exception that was already written no places, causes or suppressed
        // exceptions, so causes that point back at each other end here.
        if (exception.isCyclic()) {
            text.append(" (already written)").append(System.lineSeparator());
            return;
        }
        text.append(System.lineSeparator());
        for (StackTraceElementProxy place : exception.getStackTraceElementProxyArray()) {
            text.append("\tat ").append(place.getStackTraceElement()).append(System.lineSeparator());
        }
        for (IThrowableProxy suppressed : exception.getSuppressed()) {
            appendException(text, "Suppressed: ", suppressed);
        }
        if (exception.getCause() != null) {
            appendException(text, "Caused by: ", exception.getCause());
        }
    }
}
