package io.github.rj_4.spendcairn.auth.security;

import io.github.rj_4.spendcairn.common.ApiException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Applies {@link RateLimiter} to each request (LIM-1, LIM-5). It runs after {@link SessionFilter}: a
 * request with a good session counts for its user, and every other one for its IP address.
 *
 * <p>The address is the one that Caddy saw. Caddy replaces any {@code X-Forwarded-For} that a caller
 * sends with that address, and Tomcat takes it from there
 * ({@code server.request.header.forwarded.strategy} in {@code application.yml}).
 */
class RateLimitFilter extends ApiFilter {

    private final RateLimiter rateLimiter;

    /**
     * Creates the check.
     *
     * @param rateLimiter       counts the requests
     * @param exceptionResolver gives an error the API's format
     *
     * Throws no exceptions.
     */
    RateLimitFilter(RateLimiter rateLimiter, HandlerExceptionResolver exceptionResolver) {
        super(exceptionResolver);
        this.rateLimiter = rateLimiter;
    }

    /**
     * Passes the request on if its caller is under the limit. Otherwise the answer is 429
     * {@code RATE_LIMITED}, with the whole seconds to wait in the header {@code Retry-After}.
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
        Authentication user = SecurityContextHolder.getContext().getAuthentication();
        String caller = user == null ? "address " + request.getRemoteAddr() : "user " + user.getPrincipal();
        Optional<Duration> wait = rateLimiter.admit(caller);
        if (wait.isPresent()) {
            // Rounded up, so that a caller who waits this long is let in.
            long seconds = wait.get().plusNanos(999_999_999).toSeconds();
            response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(seconds));
            refuse(request, response, new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                    "Too many requests. Wait " + seconds + " seconds and try again."));
            return;
        }
        filterChain.doFilter(request, response);
    }
}
