package io.github.rj_4.spendcairn;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.common.UserTransaction;
import java.io.IOException;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

/** The health endpoint of the running application, called over HTTP as the Android app does. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HealthEndpointTest {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserTransaction userTransaction;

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
     * not the other endpoints and not the single health checks. Without a session the addresses are
     * refused like any other, and with one they are not there.
     *
     * @param path an address that must not exist
     * @throws IOException          if the request cannot be sent or gets no answer
     * @throws InterruptedException if the thread is interrupted while waiting
     * @throws AssertionError       if the address answers with anything but 401 without a session and
     *                              404 with one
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
        TestData testData = new TestData(jdbcTemplate, userTransaction);
        try {
            String token = testData.createSession(testData.createUser());

            assertThat(LocalHttp.get(port, path).statusCode()).isEqualTo(401);
            assertThat(LocalHttp.get(port, path, "Bearer " + token).statusCode()).isEqualTo(404);
        } finally {
            testData.deleteUsers();
        }
    }
}
