package io.github.rj_4.spendcairn.common;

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
 * the application's own refusals and those of Spring MVC, such as a body that cannot be read.
 */
@RestControllerAdvice
class ApiErrorHandler extends ResponseEntityExceptionHandler {

    private static final String CODE = "code";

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
        return ResponseEntity.status(refusal.status()).body(problem);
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
