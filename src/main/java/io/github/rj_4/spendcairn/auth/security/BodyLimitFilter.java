package io.github.rj_4.spendcairn.auth.security;

import io.github.rj_4.spendcairn.common.ApiException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Limits the size of a request's body, so that a caller, also one without a session, cannot make the
 * server read and keep a large one. The body must state its length: one sent in pieces
 * ({@code Transfer-Encoding}) is refused, because its size is known only once it has been read.
 */
class BodyLimitFilter extends ApiFilter {

    /** 64 KB, many times the largest request of the app. */
    static final int MAX_BYTES = 64 * 1024;

    /**
     * Creates the check.
     *
     * @param exceptionResolver gives an error the API's format
     *
     * Throws no exceptions.
     */
    BodyLimitFilter(HandlerExceptionResolver exceptionResolver) {
        super(exceptionResolver);
    }

    /**
     * Passes the request on if its body is small enough. A larger one is refused with 413
     * {@code REQUEST_TOO_LARGE}, and one sent in pieces with 411 {@code LENGTH_REQUIRED}.
     *
     * @param request     the request
     * @param response    the answer
     * @param filterChain what comes after this check
     * @throws ServletException if a later filter or the endpoint throws it
     * @throws IOException      if the request or the answer cannot be read or written
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (request.getHeader(HttpHeaders.TRANSFER_ENCODING) != null) {
            refuse(request, response, new ApiException(HttpStatus.LENGTH_REQUIRED, "LENGTH_REQUIRED",
                    "Send the body with its length."));
            return;
        }
        if (request.getContentLengthLong() > MAX_BYTES) {
            refuse(request, response, new ApiException(HttpStatus.CONTENT_TOO_LARGE, "REQUEST_TOO_LARGE",
                    "The request is too large."));
            return;
        }
        filterChain.doFilter(request, response);
    }
}
