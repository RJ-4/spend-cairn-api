package io.github.rj_4.spendcairn;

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

    /**
     * Starts the backend.
     *
     * @param args command line arguments, such as {@code --server.port=9000}, which Spring Boot reads
     *             as settings
     * @throws RuntimeException if the application cannot start, for example when the database cannot
     *                          be reached or a migration fails
     */
    public static void main(String[] args) {
        SpringApplication.run(SpendCairnApplication.class, args);
    }
}
