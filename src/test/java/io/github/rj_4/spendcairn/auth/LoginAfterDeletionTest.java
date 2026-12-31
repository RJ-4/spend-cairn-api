package io.github.rj_4.spendcairn.auth;

import static io.github.rj_4.spendcairn.auth.FakeGoogle.claims;
import static io.github.rj_4.spendcairn.auth.FakeGoogle.newSubject;
import static io.github.rj_4.spendcairn.auth.FakeGoogle.sign;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import io.github.rj_4.spendcairn.LocalHttp;
import io.github.rj_4.spendcairn.user.service.AccountService;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.ObjectMapper;

/** A person whose account was deleted logs in again (PROF-3). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LoginAfterDeletionTest {

    private static final String EMAIL = "allowed.one@example.com";

    private final ObjectMapper objectMapper = new ObjectMapper();

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    private AccountService accountService;

    /**
     * Points the login at the keys of the fake Google.
     *
     * @param registry the test's settings
     *
     * Throws no exceptions.
     */
    @DynamicPropertySource
    static void googleKeys(DynamicPropertyRegistry registry) {
        registry.add("spendcairn.auth.google-keys-url", FakeGoogle::keysUrl);
    }

    /**
     * Removes the accounts that the logins made.
     *
     * @throws org.springframework.dao.DataAccessException if a row cannot be removed
     */
    @AfterEach
    void deleteUsers() {
        jdbcTemplate.update("DELETE FROM app_user WHERE id IN (SELECT user_id FROM user_identity WHERE subject LIKE ?)",
                FakeGoogle.SUBJECT_PREFIX + "%");
    }

    /**
     * After the deletion the same Google user gets a new account, without the expenses and the accepted
     * notice of the old one.
     *
     * @throws Exception if a request fails
     */
    @Test
    void prof3TheSamePersonStartsAgainWithAnEmptyAccount() throws Exception {
        String subject = newSubject();
        String authorization = logIn(subject);
        UUID first = userOf(subject);
        int version = LocalHttp.noticeVersion(port);
        assertThat(LocalHttp.post(port, "/api/v1/me/notice-acceptance",
                "{\"version\": " + version + ", \"adult\": true}", authorization).statusCode()).isEqualTo(204);
        assertThat(LocalHttp.post(port, "/api/v1/expenses", objectMapper.writeValueAsString(Map.of(
                "id", UUID.randomUUID().toString(), "date", "2026-01-15", "description", "Test expense",
                "paymentMode", "UPI", "billAmount", "500")), authorization).statusCode()).isEqualTo(201);
        assertThat(LocalHttp.send(port, "DELETE", "/api/v1/me", authorization).statusCode()).isEqualTo(204);

        String again = logIn(subject);

        assertThat(userOf(subject)).isNotEqualTo(first);
        assertThat(LocalHttp.get(port, "/api/v1/me", again).body()).contains("\"acceptedNoticeVersion\":null");
        assertThat(LocalHttp.post(port, "/api/v1/me/notice-acceptance",
                "{\"version\": " + version + ", \"adult\": true}", again).statusCode()).isEqualTo(204);
        assertThat(LocalHttp.get(port, "/api/v1/expenses?period=ALL_TIME", again).body())
                .contains("\"expenses\":[]");
    }

    /**
     * A login during which the account is deleted, after it was found and before its session starts,
     * succeeds with a new account.
     *
     * @throws Exception if a request fails
     */
    @Test
    void prof3ALoginAtTheMomentOfTheDeletionGetsANewAccount() throws Exception {
        String subject = newSubject();
        logIn(subject);
        List<UUID> found = new ArrayList<>();
        AtomicBoolean deleted = new AtomicBoolean();
        doAnswer(call -> {
            UUID userId = (UUID) call.callRealMethod();
            found.add(userId);
            if (deleted.compareAndSet(false, true)) {
                accountService.delete(userId);
            }
            return userId;
        }).when(accountService).findOrCreateGoogleAccount(any(), any(), any());

        String authorization = logIn(subject);

        assertThat(found).hasSize(2).doesNotHaveDuplicates();
        assertThat(userOf(subject)).isEqualTo(found.getLast());
        assertThat(LocalHttp.get(port, "/api/v1/me", authorization).statusCode()).isEqualTo(200);
    }

    /**
     * Logs a made-up Google user in.
     *
     * @param subject Google's ID of the user
     * @return the {@code Authorization} header of the new session
     * @throws IOException          if a request cannot be sent, or no answer arrives in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private String logIn(String subject) throws IOException, InterruptedException {
        String nonce = objectMapper.readTree(LocalHttp.post(port, "/api/v1/auth/nonce", "").body())
                .get("nonce").asString();
        String body = objectMapper.writeValueAsString(Map.of("idToken", sign(claims(subject, EMAIL, nonce))));
        var answer = LocalHttp.post(port, "/api/v1/auth/google", body);
        assertThat(answer.statusCode()).isEqualTo(200);
        return "Bearer " + objectMapper.readTree(answer.body()).get("token").asString();
    }

    /**
     * Gives the account of a Google user.
     *
     * @param subject Google's ID of the user
     * @return the ID of the account
     * @throws org.springframework.dao.DataAccessException if there is none
     */
    private UUID userOf(String subject) {
        return jdbcTemplate.queryForObject("SELECT user_id FROM user_identity WHERE subject = ?", UUID.class, subject);
    }
}
