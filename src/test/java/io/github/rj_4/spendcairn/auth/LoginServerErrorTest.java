package io.github.rj_4.spendcairn.auth;

import static io.github.rj_4.spendcairn.auth.FakeGoogle.claims;
import static io.github.rj_4.spendcairn.auth.FakeGoogle.newSubject;
import static io.github.rj_4.spendcairn.auth.FakeGoogle.sign;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.LocalHttp;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** A login while Google's keys cannot be fetched: nothing listens at their address. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spendcairn.auth.google-keys-url=http://127.0.0.1:1/certs")
class LoginServerErrorTest {

    @LocalServerPort
    private int port;

    /**
     * Checks that the answer is a server error in the API's error format, not a refused login, and
     * that it says nothing about the cause.
     *
     * @throws IOException          if the request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     * @throws AssertionError       if the answer is different
     */
    @Test
    void auth1KeysOutOfReachGiveAServerErrorWithACode() throws IOException, InterruptedException {
        ObjectMapper objectMapper = new ObjectMapper();
        String token = sign(claims(newSubject(), "allowed.one@example.com", "nonce"));

        HttpResponse<String> response = LocalHttp.post(port, "/api/v1/auth/google",
                objectMapper.writeValueAsString(Map.of("idToken", token)));

        assertThat(response.statusCode()).isEqualTo(500);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        JsonNode problem = objectMapper.readTree(response.body());
        assertThat(problem.get("code").asString()).isEqualTo("INTERNAL_SERVER_ERROR");
        assertThat(problem.get("status").asInt()).isEqualTo(500);
        assertThat(problem.get("title").asString()).isEqualTo("Internal Server Error");
        assertThat(problem.get("detail").asString())
                .isEqualTo("The server could not handle the request. Try again later.");
    }
}
