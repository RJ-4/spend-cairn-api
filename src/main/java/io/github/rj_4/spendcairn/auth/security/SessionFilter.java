package io.github.rj_4.spendcairn.auth.security;

import io.github.rj_4.spendcairn.auth.service.SessionService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Reads the session token of a request, {@code Authorization: Bearer <token>}. With a good one, the
 * user of its session becomes the user of the request: the principal is the user's ID, and the
 * credentials are the token. Without one the request goes on with no user, and
 * {@link SecurityConfig} decides whether that is allowed.
 *
 * <p>It is not a bean, because Spring Boot would then also run it outside Spring Security.
 */
class SessionFilter extends OncePerRequestFilter {

    private static final String BEARER = "Bearer ";

    private final SessionService sessionService;
    private final HandlerExceptionResolver exceptionResolver;

    /**
     * Creates the filter.
     *
     * @param sessionService    knows the sessions
     * @param exceptionResolver gives an error the API's format
     *
     * Throws no exceptions.
     */
    SessionFilter(SessionService sessionService, HandlerExceptionResolver exceptionResolver) {
        this.sessionService = sessionService;
        this.exceptionResolver = exceptionResolver;
    }

    /**
     * Sets the user of the request, if it has a good token, and passes the request on. If the session
     * cannot be looked up, the answer is a server error: it must not look like an ended session, which
     * would make the app forget its token.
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
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER)) {
            String token = header.substring(BEARER.length());
            try {
                sessionService.use(token).ifPresent(userId -> logIn(userId, token));
            } catch (RuntimeException failure) {
                exceptionResolver.resolveException(request, response, null, failure);
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    /**
     * Makes a user the user of the running request.
     *
     * @param userId the user
     * @param token  the token of the session, which logout needs
     *
     * Throws no exceptions.
     */
    private static void logIn(UUID userId, String token) {
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(userId, token, List.of()));
        SecurityContextHolder.setContext(securityContext);
    }
}
