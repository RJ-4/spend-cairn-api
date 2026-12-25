package io.github.rj_4.spendcairn;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * The SpendCairn backend. Starting it brings the database up to date with Flyway and then serves
 * HTTP requests.
 */
@SpringBootApplication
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
