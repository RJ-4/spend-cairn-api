package io.github.rj_4.spendcairn;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * The SpendCairn backend. Starting it brings the database up to date with Flyway and then serves
 * HTTP requests.
 */
// Without the exclusion Spring Boot adds a user with a random password, and writes it to the log.
// Nobody logs in with a password here.
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class SpendCairnApplication {

    private static final Logger LOG = LoggerFactory.getLogger(SpendCairnApplication.class);

    /**
     * Starts the backend. An error that nothing catches, on any thread, is logged like every other,
     * without its message (SEC-6). Java itself would print the message. A failed start is logged here
     * too, because Spring Boot's report of some failures names no exception, only a message, which
     * is left out of the log.
     *
     * @param args command line arguments, such as {@code --server.port=9000}, which Spring Boot reads
     *             as settings
     * @throws RuntimeException if the application cannot start, for example when the database cannot
     *                          be reached or a migration fails
     */
    public static void main(String[] args) {
        Thread.setDefaultUncaughtExceptionHandler((thread, failure) -> LOG.error("A thread failed", failure));
        try {
            SpringApplication.run(SpendCairnApplication.class, args);
        } catch (RuntimeException failure) {
            LOG.error("The application could not start", failure);
            throw failure;
        }
    }
}
