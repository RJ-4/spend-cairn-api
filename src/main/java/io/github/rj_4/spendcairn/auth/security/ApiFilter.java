package io.github.rj_4.spendcairn.auth.security;

import io.github.rj_4.spendcairn.common.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * A check that every request under {@code /api} passes (design section 5.3). Other addresses, such as
 * the health check, are not checked. {@link SecurityConfig} sets the order of the checks.
 *
 * <p>The checks are not beans, because Spring Boot would then also run them outside Spring Security.
 */
abstract class ApiFilter extends OncePerRequestFilter {

    // Matches the address as Spring MVC reads it, so that writing "api" differently passes by nothing.
    private static final RequestMatcher API = PathPatternRequestMatcher.pathPattern("/api/**");

    private final HandlerExceptionResolver exceptionResolver;

    /**
     * Creates the check.
     *
     * @param exceptionResolver gives an error the API's format
     *
     * Throws no exceptions.
     */
    ApiFilter(HandlerExceptionResolver exceptionResolver) {
        this.exceptionResolver = exceptionResolver;
    }

    /**
     * Tells whether a request is left unchecked.
     *
     * @param request the request
     * @return true if it is not under {@code /api}
     *
     * Throws no exceptions.
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !API.matches(request);
    }

    /**
     * Answers a request with an error. The caller must then not pass it on.
     *
     * @param request  the request
     * @param response the answer
     * @param failure  what is wrong: an {@link ApiException} for a refusal, anything else gives a
     *                 server error
     *
     * Throws no exceptions.
     */
    void refuse(HttpServletRequest request, HttpServletResponse response, Exception failure) {
        exceptionResolver.resolveException(request, response, null, failure);
    }
}
