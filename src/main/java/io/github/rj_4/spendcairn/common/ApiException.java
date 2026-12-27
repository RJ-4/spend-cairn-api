package io.github.rj_4.spendcairn.common;

import org.springframework.http.HttpStatus;

/**
 * A request that the API refuses. {@link ApiErrorHandler} turns it into an error answer. Its texts
 * are sent to the caller and may be logged, so they never hold personal data.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    /**
     * Creates the refusal.
     *
     * @param status the HTTP status of the answer
     * @param code   the stable code the app reads, such as {@code LOGIN_FAILED}
     * @param detail one sentence for a person
     *
     * Throws no exceptions.
     */
    public ApiException(HttpStatus status, String code, String detail) {
        super(detail);
        this.status = status;
        this.code = code;
    }

    /**
     * Gives the HTTP status of the answer.
     *
     * @return the status
     *
     * Throws no exceptions.
     */
    public HttpStatus status() {
        return status;
    }

    /**
     * Gives the stable code the app reads.
     *
     * @return the code
     *
     * Throws no exceptions.
     */
    public String code() {
        return code;
    }
}
