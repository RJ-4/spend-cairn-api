package io.github.rj_4.spendcairn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * What the application does when it cannot reach the database. These tests point it at a port where
 * nothing listens.
 */
class DatabaseDownTest {

    /**
     * Let the application start although there is no database, as if it went away later: Flyway is
     * off, the pool does not try to connect first, and Hibernate is told the kind of database, which it
     * would otherwise ask the database for.
     */
    private static final String[] RUNNING = {
        "--spring.flyway.enabled=false",
        "--spring.datasource.hikari.initialization-fail-timeout=-1",
        "--spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect"
    };

    /**
     * Checks that the application stops during startup, instead of serving requests with a database
     * that may not have been migrated.
     *
     * @throws AssertionError if the application starts, or fails for another reason
     */
    @Test
    void startupFailsWhenTheDatabaseCannotBeReached() {
        assertThatThrownBy(() -> startWithoutDatabase().close())
                .hasRootCauseInstanceOf(ConnectException.class);
    }

    /**
     * Checks the health endpoint when the database goes away while the application runs. It must
     * answer DOWN within the 5 seconds the Android app waits, which {@link LocalHttp} also uses, and
     * show no details.
     *
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     * @throws AssertionError       if the status code or the body is different
     */
    @Test
    void healthIsDownWhenTheDatabaseCannotBeReached() throws IOException, InterruptedException {
        // A health request waits for a connection, as it does when the database goes away later.
        try (ConfigurableApplicationContext application = startWithoutDatabase(RUNNING)) {
            int port = application.getEnvironment().getRequiredProperty("local.server.port", Integer.class);

            // This test is about a database that goes away while the application already runs. The
            // first request to a new application is slow, and on a busy PC that and the wait for a
            // connection can pass the 5 seconds. So send one request that needs no database first.
            LocalHttp.get(port, "/");

            HttpResponse<String> response = LocalHttp.get(port, "/actuator/health");

            assertThat(response.statusCode()).isEqualTo(503);
            assertThat(response.body()).isEqualTo("{\"status\":\"DOWN\"}");
        }
    }

    /**
     * Checks that a request with a token, while the database cannot be reached, gets a server error
     * and not 401. A 401 would make the app forget its token and ask the user to log in again.
     *
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     * @throws AssertionError       if the status code or the code is different
     */
    @Test
    void auth6ADatabaseThatCannotBeReachedDoesNotEndASession() throws IOException, InterruptedException {
        try (ConfigurableApplicationContext application = startWithoutDatabase(RUNNING)) {
            int port = application.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
            // As in the health test, so that the slow first request is not the one that is timed.
            LocalHttp.get(port, "/");

            HttpResponse<String> response = LocalHttp.get(port, "/api/v1/me", "Bearer made-up-token");

            assertThat(response.statusCode()).isEqualTo(500);
            assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
            assertThat(response.body()).contains("\"code\":\"INTERNAL_SERVER_ERROR\"");
        }
    }

    /**
     * Checks that a server error keeps the API's format although the {@code Accept} header asks for it
     * in a character set that JSON is not written in.
     *
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     * @throws AssertionError       if the answer is different
     */
    @Test
    void aServerErrorIgnoresACharacterSetThatItCannotBeWrittenIn() throws IOException, InterruptedException {
        try (ConfigurableApplicationContext application = startWithoutDatabase(RUNNING)) {
            int port = application.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
            // As in the health test, so that the slow first request is not the one that is timed.
            LocalHttp.get(port, "/");

            HttpResponse<String> response = LocalHttp.exchange(port, "GET", "/api/v1/me",
                    HttpRequest.BodyPublishers.noBody(), "X-App-Version", "0.1.0", "Authorization",
                    "Bearer made-up-token", "Accept", "application/problem+json;charset=ISO-8859-1");

            assertThat(response.statusCode()).isEqualTo(500);
            assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
            assertThat(response.body()).contains("\"code\":\"INTERNAL_SERVER_ERROR\"");
        }
    }

    /**
     * Starts the application on a free port, with a database address where nothing listens.
     *
     * @param settings more settings, each written as {@code --name=value}
     * @return the running application, which the caller must close
     * @throws RuntimeException if the application cannot start
     */
    private static ConfigurableApplicationContext startWithoutDatabase(String... settings) {
        String[] arguments = Stream.concat(
                        Stream.of("--server.port=0", "--spring.datasource.url=jdbc:postgresql://127.0.0.1:1/none"),
                        Stream.of(settings))
                .toArray(String[]::new);
        return SpringApplication.run(SpendCairnApplication.class, arguments);
    }
}
