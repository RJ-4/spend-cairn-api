package io.github.rj_4.spendcairn;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/** The health endpoint of the running application, called over HTTP as the Android app does. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HealthEndpointTest {

    @LocalServerPort
    private int port;

    /**
     * Checks that the endpoint reports UP and shows nothing about the database or the disk.
     *
     * @throws IOException          if the request cannot be sent or gets no answer
     * @throws InterruptedException if the thread is interrupted while waiting
     * @throws AssertionError       if the status code or the body is different
     */
    @Test
    void healthIsUpAndShowsNoDetails() throws IOException, InterruptedException {
        HttpResponse<String> response = LocalHttp.get(port, "/actuator/health");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("{\"status\":\"UP\"}");
    }

    /**
     * Checks that nothing else of Spring Boot Actuator can be reached: not the list of endpoints,
     * not the other endpoints and not the single health checks.
     *
     * @param path an address that must not exist
     * @throws IOException          if the request cannot be sent or gets no answer
     * @throws InterruptedException if the thread is interrupted while waiting
     * @throws AssertionError       if the address answers with anything but 404
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "/actuator",
            "/actuator/beans",
            "/actuator/env",
            "/actuator/flyway",
            "/actuator/info",
            "/actuator/metrics",
            "/actuator/shutdown",
            "/actuator/health/db",
            "/actuator/health/diskSpace",
            "/actuator/health/liveness"})
    void nothingElseIsExposed(String path) throws IOException, InterruptedException {
        HttpResponse<String> response = LocalHttp.get(port, path);

        assertThat(response.statusCode()).isEqualTo(404);
    }
}
