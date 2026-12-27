package io.github.rj_4.spendcairn.auth;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * Stands in for Google in tests: it has its own key pair, publishes the public key on this PC, and
 * signs ID tokens with the private one. No test calls Google.
 */
public final class FakeGoogle {

    /** The client ID that the test settings give the application. */
    public static final String CLIENT_ID = "test-web-client.apps.example.com";

    static final RSAKey KEY = newKey("test-key");

    private static final HttpServer HTTP_SERVER = publish(KEY);

    /**
     * Prevents instances, because the class has only static members.
     *
     * Throws no exceptions.
     */
    private FakeGoogle() {
    }

    /**
     * Gives the address of the public key.
     *
     * @return the address on this PC
     *
     * Throws no exceptions.
     */
    public static String keysUrl() {
        return "http://127.0.0.1:" + HTTP_SERVER.getAddress().getPort() + "/certs";
    }

    /**
     * Makes a new RSA key pair.
     *
     * @param keyId the name of the key, which a token carries
     * @return the key pair
     * @throws IllegalStateException if the key cannot be made
     */
    public static RSAKey newKey(String keyId) {
        try {
            return new RSAKeyGenerator(2048).keyID(keyId).generate();
        } catch (JOSEException failure) {
            throw new IllegalStateException(failure);
        }
    }

    /**
     * Starts the claims of a good ID token for a made-up user. A test changes what it wants to be
     * wrong.
     *
     * @param subject Google's ID of the user
     * @param email   the user's address
     * @param nonce   the one-time value from the application
     * @return the claims, to be changed or signed
     *
     * Throws no exceptions.
     */
    public static JWTClaimsSet.Builder claims(String subject, String email, String nonce) {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder()
                .issuer("https://accounts.google.com")
                .audience(CLIENT_ID)
                .subject(subject)
                .claim("email", email)
                .claim("email_verified", true)
                .claim("name", "Test Person")
                .claim("nonce", nonce)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(3600)));
    }

    /**
     * Signs claims as Google does, with RS256 and the published key.
     *
     * @param claims the claims
     * @return the token
     * @throws IllegalStateException if signing fails
     */
    public static String sign(JWTClaimsSet.Builder claims) {
        return sign(claims, KEY, JWSAlgorithm.RS256);
    }

    /**
     * Signs claims with any key and algorithm.
     *
     * @param claims    the claims
     * @param key       the key pair to sign with
     * @param algorithm an RSA signature algorithm
     * @return the token
     * @throws IllegalStateException if signing fails
     */
    public static String sign(JWTClaimsSet.Builder claims, RSAKey key, JWSAlgorithm algorithm) {
        SignedJWT token = new SignedJWT(
                new JWSHeader.Builder(algorithm).keyID(key.getKeyID()).build(), claims.build());
        try {
            token.sign(new RSASSASigner(key));
        } catch (JOSEException failure) {
            throw new IllegalStateException(failure);
        }
        return token.serialize();
    }

    /**
     * Makes a subject that no other test uses, marked so that {@link #SUBJECT_PREFIX} finds it.
     *
     * @return the subject
     *
     * Throws no exceptions.
     */
    public static String newSubject() {
        return SUBJECT_PREFIX + UUID.randomUUID();
    }

    /** Begins every subject of {@link #newSubject()}, so that tests can remove their accounts. */
    static final String SUBJECT_PREFIX = "test-login-";

    /**
     * Serves the public half of a key on a free port of this PC, for as long as the tests run.
     *
     * @param key the key pair
     * @return the running server
     * @throws IllegalStateException if no server can be started
     */
    private static HttpServer publish(RSAKey key) {
        byte[] body = new JWKSet(List.of(key.toPublicJWK())).toString().getBytes(StandardCharsets.UTF_8);
        try {
            HttpServer httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            httpServer.createContext("/certs", exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            });
            httpServer.setExecutor(null);
            httpServer.start();
            return httpServer;
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
