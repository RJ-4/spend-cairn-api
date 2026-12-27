package io.github.rj_4.spendcairn;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Sends real HTTP requests to an application that a test has started on this PC. */
public final class LocalHttp {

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
    public static HttpResponse<String> get(int port, String path) throws IOException, InterruptedException {
        return send(request(port, path));
    }

    /**
     * Sends a POST request with a JSON body to the application on this PC.
     *
     * @param port the port the application listens on
     * @param path the path to request, starting with {@code /}
     * @param json the body, or an empty string for none
     * @return the status code, headers and body of the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives within 5
     *                              seconds
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    public static HttpResponse<String> post(int port, String path, String json)
            throws IOException, InterruptedException {
        return send(request(port, path)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)));
    }

    /**
     * Starts a request to the application on this PC.
     *
     * @param port the port the application listens on
     * @param path the path to request, starting with {@code /}
     * @return the request, still a GET
     * @throws IllegalArgumentException if the path does not give a valid address
     */
    private static HttpRequest.Builder request(int port, String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).timeout(TIMEOUT);
    }

    /**
     * Sends a request and waits for the answer.
     *
     * @param request the request
     * @return the answer
     * @throws IOException          if the request cannot be sent or gets no answer in time
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    private static HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }
}
