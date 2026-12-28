package io.github.rj_4.spendcairn;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import tools.jackson.databind.ObjectMapper;

/**
 * Sends real HTTP requests to an application that a test has started on this PC. Unless a method says
 * otherwise, a request states the app version that the server requires at least, and comes from a
 * made-up address of its own, as if Caddy had passed it on, so that tests do not share a rate limit.
 */
public final class LocalHttp {

    /** How long the Android app waits for a whole health request before it gives up. */
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private static final AtomicInteger ADDRESSES = new AtomicInteger();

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
     * Sends a GET request with an {@code Authorization} header.
     *
     * @param port          the port the application listens on
     * @param path          the path to request, starting with {@code /}
     * @param authorization the value of the header, such as {@code Bearer ...}, or null to send none
     * @return the status code, headers and body of the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives within 5
     *                              seconds
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    public static HttpResponse<String> get(int port, String path, String authorization)
            throws IOException, InterruptedException {
        return send(authorized(request(port, path), authorization));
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
        return post(port, path, json, null);
    }

    /**
     * Sends a POST request with a JSON body and an {@code Authorization} header.
     *
     * @param port          the port the application listens on
     * @param path          the path to request, starting with {@code /}
     * @param json          the body, or an empty string for none
     * @param authorization the value of the header, such as {@code Bearer ...}, or null to send none
     * @return the status code, headers and body of the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives within 5
     *                              seconds
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    public static HttpResponse<String> post(int port, String path, String json, String authorization)
            throws IOException, InterruptedException {
        return send(authorized(request(port, path), authorization)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)));
    }

    /**
     * Sends a PATCH request with a JSON body and an {@code Authorization} header.
     *
     * @param port          the port the application listens on
     * @param path          the path to request, starting with {@code /}
     * @param json          the body, or an empty string for none
     * @param authorization the value of the header, such as {@code Bearer ...}, or null to send none
     * @return the status code, headers and body of the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives within 5
     *                              seconds
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    public static HttpResponse<String> patch(int port, String path, String json, String authorization)
            throws IOException, InterruptedException {
        return send(authorized(request(port, path), authorization)
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(json)));
    }

    /**
     * Sends a request with any HTTP method and no body, with an {@code Authorization} header.
     *
     * @param port          the port the application listens on
     * @param method        the HTTP method, which may be one that HTTP does not define
     * @param path          the path to request, starting with {@code /}
     * @param authorization the value of the header, such as {@code Bearer ...}, or null to send none
     * @return the status code, headers and body of the answer
     * @throws IOException          if the request cannot be sent, or no answer arrives within 5
     *                              seconds
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    public static HttpResponse<String> send(int port, String method, String path, String authorization)
            throws IOException, InterruptedException {
        return send(authorized(request(port, path), authorization)
                .method(method, HttpRequest.BodyPublishers.noBody()));
    }

    /**
     * Sends a request with exactly the headers given: no app version and no address are added.
     *
     * @param port    the port the application listens on
     * @param method  the HTTP method
     * @param path    the path to request, starting with {@code /}
     * @param body    what to send as the body
     * @param headers the name and value of each header, one after the other
     * @return the status code, headers and body of the answer
     * @throws IOException              if the request cannot be sent, or no answer arrives within 5
     *                                  seconds
     * @throws InterruptedException     if the thread is interrupted while waiting
     * @throws IllegalArgumentException if a header cannot be sent
     */
    public static HttpResponse<String> exchange(int port, String method, String path,
            HttpRequest.BodyPublisher body, String... headers) throws IOException, InterruptedException {
        HttpRequest.Builder request = bare(port, path).method(method, body);
        return send(headers.length == 0 ? request : request.headers(headers));
    }

    /**
     * Asks the application for the version of the privacy notice that a user accepts now. A test takes
     * it from here and never writes the number, so that a new notice does not break it.
     *
     * @param port the port the application listens on
     * @return the current version
     * @throws IOException          if the request cannot be sent, or no answer arrives within 5
     *                              seconds
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    public static int noticeVersion(int port) throws IOException, InterruptedException {
        return new ObjectMapper().readTree(get(port, "/api/v1/notice").body()).get("version").asInt();
    }

    /**
     * Gives a made-up address that no request of the tests has come from, out of the range that is
     * kept for tests of networks.
     *
     * @return the address
     *
     * Throws no exceptions.
     */
    public static String newAddress() {
        int number = ADDRESSES.incrementAndGet();
        return "198.18." + (number >> 8 & 0xFF) + "." + (number & 0xFF);
    }

    /**
     * Adds an {@code Authorization} header to a request.
     *
     * @param request       the request
     * @param authorization the value of the header, or null to add none
     * @return the same request
     * @throws IllegalArgumentException if the value cannot be sent in a header
     */
    private static HttpRequest.Builder authorized(HttpRequest.Builder request, String authorization) {
        return authorization == null ? request : request.header("Authorization", authorization);
    }

    /**
     * Starts a request to the application on this PC, with an app version and an address.
     *
     * @param port the port the application listens on
     * @param path the path to request, starting with {@code /}
     * @return the request, still a GET
     * @throws IllegalArgumentException if the path does not give a valid address
     */
    private static HttpRequest.Builder request(int port, String path) {
        return bare(port, path)
                .header("X-App-Version", "0.1.0")
                .header("X-Forwarded-For", newAddress());
    }

    /**
     * Starts a request to the application on this PC without any headers of its own.
     *
     * @param port the port the application listens on
     * @param path the path to request, starting with {@code /}
     * @return the request, still a GET
     * @throws IllegalArgumentException if the path does not give a valid address
     */
    private static HttpRequest.Builder bare(int port, String path) {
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
        try (HttpClient httpClient = HttpClient.newHttpClient()) {
            return httpClient.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
    }
}
