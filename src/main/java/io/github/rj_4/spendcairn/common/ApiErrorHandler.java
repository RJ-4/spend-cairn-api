package io.github.rj_4.spendcairn.common;

import java.util.HashSet;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * The one format of the API's errors: {@code application/problem+json} (RFC 9457) with a stable
 * {@code code} besides {@code title}, {@code status} and {@code detail} (design section 4). It covers
 * the application's own refusals, those of Spring MVC, such as a body that cannot be read, and any
 * other exception of a request, such as a database that cannot be reached.
 */
@RestControllerAdvice
class ApiErrorHandler extends ResponseEntityExceptionHandler {

    private static final String CODE = "code";

    private static final Logger LOG = LoggerFactory.getLogger(ApiErrorHandler.class);

    /**
     * Answers a request that the application refused.
     *
     * @param refusal what was refused and why
     * @return the error answer
     *
     * Throws no exceptions.
     */
    @ExceptionHandler(ApiException.class)
    ResponseEntity<ProblemDetail> handleRefusal(ApiException refusal) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(refusal.status(), refusal.getMessage());
        problem.setProperty(CODE, refusal.code());
        refusal.fields().forEach(problem::setProperty);
        return ResponseEntity.status(refusal.status()).body(problem);
    }

    /**
     * Answers a request that failed for a reason nothing else handles: 500
     * {@code INTERNAL_SERVER_ERROR} with a fixed text, so that the caller learns nothing about the
     * server. The log names the exceptions and where they were thrown.
     *
     * @param failure what went wrong
     * @return the error answer
     *
     * Throws no exceptions.
     */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception failure) {
        LOG.error("A request failed: {}", traceWithoutMessages(failure));
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status,
                "The server could not handle the request. Try again later.");
        problem.setProperty(CODE, status.name());
        return ResponseEntity.status(status).body(problem);
    }

    /**
     * Writes the stack trace of an exception and of its causes, leaving out their messages. A message
     * can hold personal data, such as the values of a row that the database refused, which must not be
     * logged (SEC-6).
     *
     * @param failure the exception
     * @return the class of each exception, followed by the places it was thrown through
     *
     * Throws no exceptions.
     */
    private static String traceWithoutMessages(Throwable failure) {
        StringBuilder trace = new StringBuilder();
        Set<Throwable> written = new HashSet<>();
        // The set ends the loop if causes point back at each other.
        for (Throwable cause = failure; cause != null && written.add(cause); cause = cause.getCause()) {
            trace.append(trace.isEmpty() ? "" : "\nCaused by: ").append(cause.getClass().getName());
            for (StackTraceElement place : cause.getStackTrace()) {
                trace.append("\n\tat ").append(place);
            }
        }
        return trace.toString();
    }

    /**
     * Adds a code to the errors that Spring MVC makes itself. A bad request is
     * {@code INVALID_REQUEST}, and any other status gives its own name, such as {@code NOT_FOUND}.
     *
     * @param body       the body of the answer, a problem for the errors of Spring MVC
     * @param headers    the headers of the answer
     * @param statusCode the status of the answer
     * @param request    the request that failed
     * @return the error answer
     * @throws IllegalArgumentException if the status is not one that HTTP defines
     */
    @Override
    protected ResponseEntity<Object> createResponseEntity(
            Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        if (body instanceof ProblemDetail problem) {
            HttpStatus status = HttpStatus.valueOf(statusCode.value());
            problem.setProperty(CODE, status == HttpStatus.BAD_REQUEST ? "INVALID_REQUEST" : status.name());
        }
        return super.createResponseEntity(body, headers, statusCode, request);
    }
}
