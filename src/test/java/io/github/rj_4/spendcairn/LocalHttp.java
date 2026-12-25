package io.github.rj_4.spendcairn;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Sends real HTTP requests to an application that a test has started on this PC. */
final class LocalHttp {

    /** How long the Android app waits for a whole health request before it gives up. */
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    /**
     * Prevents instances, because the class has only static methods.
     *
     * Throws no exceptions.
     */
    private LocalHttp() {
    }

    /**
     * Sends a GET request to the application on this PC.
     *
     * @param port the port the application listens on
     * @param path the path to request, starting with {@code /}
     * @return the status code, headers and body of the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives within 5
     *                              seconds
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    static HttpResponse<String> get(int port, String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(TIMEOUT)
                .build();
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }
}
