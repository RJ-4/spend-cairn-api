package io.github.rj_4.spendcairn.auth;

import static io.github.rj_4.spendcairn.auth.FakeGoogle.claims;
import static io.github.rj_4.spendcairn.auth.FakeGoogle.newSubject;
import static io.github.rj_4.spendcairn.auth.FakeGoogle.sign;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.rj_4.spendcairn.LocalHttp;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.ObjectMapper;

/** Without a client ID or without a list of addresses, as both are by default, nobody can log in. */
class LoginClosedTest {

    /**
     * Logs in with a token that is good in every way that does not depend on the settings.
     *
     * @param port         the port of the application
     * @param jdbcTemplate reads the database
     * @param audience     the client ID in the token
     * @return the status of the answer
     * @throws IOException          if a request fails
     * @throws InterruptedException if the thread is interrupted
     * @throws AssertionError       if an account was created
     */
    private static int logIn(int port, JdbcTemplate jdbcTemplate, String audience)
            throws IOException, InterruptedException {
        ObjectMapper objectMapper = new ObjectMapper();
        String nonce = objectMapper.readTree(LocalHttp.post(port, "/api/v1/auth/nonce", "").body())
                .get("nonce").asString();
        String subject = newSubject();
        String token = sign(claims(subject, "allowed.one@example.com", nonce).audience(audience));

        HttpResponse<String> response = LocalHttp.post(port, "/api/v1/auth/google",
                objectMapper.writeValueAsString(Map.of("idToken", token)));

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM user_identity WHERE subject = ?", Integer.class,
                subject))
                .isZero();
        return response.statusCode();
    }

    /** No client ID: no token can have been made for this app. */
    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
            properties = "spendcairn.auth.google-client-id=")
    class WithoutClientId {

        @LocalServerPort
        private int port;

        @Autowired
        private JdbcTemplate jdbcTemplate;

        /**
         * Makes the application take Google's keys from this PC.
         *
         * @param registry the settings of the test
         *
         * Throws no exceptions.
         */
        @DynamicPropertySource
        static void useFakeGoogle(DynamicPropertyRegistry registry) {
            registry.add("spendcairn.auth.google-keys-url", FakeGoogle::keysUrl);
        }

        /**
         * Checks that a token is refused, also one with an empty audience.
         *
         * @throws Exception if a request fails
         */
        @Test
        void auth1NobodyCanLogIn() throws Exception {
            assertThat(logIn(port, jdbcTemplate, FakeGoogle.CLIENT_ID)).isEqualTo(401);
            assertThat(logIn(port, jdbcTemplate, "")).isEqualTo(401);
        }
    }

    /** An empty list of addresses. */
    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
            properties = "spendcairn.auth.allowed-emails=")
    class WithoutAllowedEmails {

        @LocalServerPort
        private int port;

        @Autowired
        private JdbcTemplate jdbcTemplate;

        /**
         * Makes the application take Google's keys from this PC.
         *
         * @param registry the settings of the test
         *
         * Throws no exceptions.
         */
        @DynamicPropertySource
        static void useFakeGoogle(DynamicPropertyRegistry registry) {
            registry.add("spendcairn.auth.google-keys-url", FakeGoogle::keysUrl);
        }

        /**
         * Checks that a good token finds the app not open.
         *
         * @throws Exception if a request fails
         */
        @Test
        void auth3NobodyCanLogIn() throws Exception {
            assertThat(logIn(port, jdbcTemplate, FakeGoogle.CLIENT_ID)).isEqualTo(403);
        }
    }
}
