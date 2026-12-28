package io.github.rj_4.spendcairn.common;

import org.apache.tomcat.util.http.InvalidParameterException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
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
        return problemAnswer(refusal.status(), problem);
    }

    /**
     * Answers a request whose parameters Tomcat cannot take apart, such as one with a broken
     * percent-code or more parameters than it reads: 400 {@code INVALID_REQUEST}. It is the caller's
     * mistake, and would otherwise be answered as a failure of the server.
     *
     * @param failure what Tomcat could not read
     * @return the error answer
     *
     * Throws no exceptions.
     */
    @ExceptionHandler(InvalidParameterException.class)
    ResponseEntity<ProblemDetail> handleUnreadableParameters(InvalidParameterException failure) {
        return handleRefusal(new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
                "The parameters of the address could not be read."));
    }

    /**
     * Answers a request that failed for a reason nothing else handles: 500
     * {@code INTERNAL_SERVER_ERROR} with a fixed text, so that the caller learns nothing about the
     * server. The log names the exceptions and where they were thrown, but not their messages, which
     * can hold personal data ({@link ApprovedFieldsLayout}).
     *
     * @param failure what went wrong
     * @return the error answer
     *
     * Throws no exceptions.
     */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception failure) {
        LOG.error("A request failed", failure);
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status,
                "The server could not handle the request. Try again later.");
        problem.setProperty(CODE, status.name());
        return problemAnswer(status, problem);
    }

    /**
     * Builds an error answer with its content type set. Spring would otherwise take the type from the
     * {@code Accept} header, and a character set there that JSON is not written in made the answer
     * fail: a refusal became 500.
     *
     * @param status  the status of the answer
     * @param problem the body
     * @return the answer
     *
     * Throws no exceptions.
     */
    private static ResponseEntity<ProblemDetail> problemAnswer(HttpStatus status, ProblemDetail problem) {
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem);
    }

    /**
     * Adds a code to the errors that Spring MVC makes itself. A bad request is
     * {@code INVALID_REQUEST}, and any other status gives its own name, such as {@code NOT_FOUND}.
     * The content type is set, as {@link #problemAnswer} explains.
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
            return ResponseEntity.status(statusCode).headers(headers)
                    .contentType(MediaType.APPLICATION_PROBLEM_JSON).body(body);
        }
        return super.createResponseEntity(body, headers, statusCode, request);
    }
}
