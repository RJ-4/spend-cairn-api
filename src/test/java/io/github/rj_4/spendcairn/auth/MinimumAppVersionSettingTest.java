package io.github.rj_4.spendcairn.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.rj_4.spendcairn.LocalHttp;
import io.github.rj_4.spendcairn.SpendCairnApplication;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/** The server's setting of the oldest app version that it serves (APP-2). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spendcairn.minimum-app-version=1.10.0")
class MinimumAppVersionSettingTest {

    @LocalServerPort
    private int port;

    /**
     * Checks that a raised minimum refuses the versions below it, compared as numbers, and names itself.
     *
     * @throws Exception if a request fails
     */
    @Test
    void app2ARaisedMinimumRefusesOlderApps() throws Exception {
        HttpResponse<String> old = nonce("1.9.9");

        assertThat(old.statusCode()).isEqualTo(426);
        assertThat(old.body()).contains("\"minimumVersion\":\"1.10.0\"");
        assertThat(nonce("1.10.0").statusCode()).isEqualTo(200);
    }

    /**
     * Checks that the server does not start with a minimum that cannot be read, rather than refuse or
     * accept every app.
     *
     * @throws AssertionError if it starts
     */
    @Test
    void app2AMinimumThatCannotBeReadStopsTheStart() {
        assertThatThrownBy(() -> SpringApplication
                .run(SpendCairnApplication.class, "--server.port=0", "--spendcairn.minimum-app-version=soon")
                .close())
                .hasRootCauseInstanceOf(IllegalArgumentException.class);
    }

    /**
     * Asks for a one-time value with a version of the app.
     *
     * @param version the header {@code X-App-Version}
     * @return the answer
     * @throws Exception if the request fails
     */
    private HttpResponse<String> nonce(String version) throws Exception {
        return LocalHttp.exchange(port, "POST", "/api/v1/auth/nonce", BodyPublishers.noBody(),
                "X-App-Version", version);
    }
}
