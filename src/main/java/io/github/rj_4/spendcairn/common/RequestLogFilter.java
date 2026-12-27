package io.github.rj_4.spendcairn.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Logs one line for each request under {@code /api}: its method, route, status and duration (design
 * section 10.1). The route is the pattern of the endpoint, such as {@code /api/v1/me}, never the
 * address that was sent, which a caller can write anything into. It is {@code none} for a request that
 * was refused before an endpoint was looked for. The health check is not logged, because the server
 * asks for it all the time.
 *
 * <p>It runs before Spring Security, so that refused requests are logged too.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestLogFilter extends OncePerRequestFilter {

    private static final Logger LOG = LoggerFactory.getLogger(RequestLogFilter.class);

    private static final RequestMatcher API = PathPatternRequestMatcher.pathPattern("/api/**");

    /** The methods that are written by name. A caller can make up any other word. */
    private static final Set<String> METHODS =
            Set.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE");

    /**
     * Tells whether a request is left out of the log.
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
     * Passes the request on and then logs it. A request whose failure nothing has answered is logged
     * with status 500, which the server then gives it.
     *
     * @param request     the request
     * @param response    the answer
     * @param filterChain what comes after this filter
     * @throws ServletException if a later filter or the endpoint throws it
     * @throws IOException      if the request or the answer cannot be read or written
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        long start = System.nanoTime();
        boolean answered = false;
        try {
            filterChain.doFilter(request, response);
            answered = true;
        } finally {
            Object route = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
            LOG.atInfo()
                    .addKeyValue("method", METHODS.contains(request.getMethod()) ? request.getMethod() : "OTHER")
                    .addKeyValue("route", route == null ? "none" : route)
                    .addKeyValue("status", answered ? response.getStatus() : 500)
                    .addKeyValue("durationMs", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start))
                    .log("Request");
        }
    }
}
