package io.github.rj_4.spendcairn.common;

import java.util.Map;
import org.springframework.http.HttpStatus;

/**
 * A request that the API refuses. {@link ApiErrorHandler} turns it into an error answer. Its texts
 * are sent to the caller and may be logged, so they never hold personal data.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final transient Map<String, Object> fields;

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
        this(status, code, detail, Map.of());
    }

    /**
     * Creates a refusal whose answer has more fields than every error answer has.
     *
     * @param status the HTTP status of the answer
     * @param code   the stable code the app reads
     * @param detail one sentence for a person
     * @param fields the further fields, by name. A value is written as JSON: text, or a map of texts.
     * @throws NullPointerException if {@code fields} is null or holds a null
     */
    public ApiException(HttpStatus status, String code, String detail, Map<String, ?> fields) {
        super(detail);
        this.status = status;
        this.code = code;
        this.fields = Map.copyOf(fields);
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

    /**
     * Gives the further fields of the answer.
     *
     * @return the fields by name, empty for most refusals
     *
     * Throws no exceptions.
     */
    public Map<String, Object> fields() {
        return fields;
    }
}
