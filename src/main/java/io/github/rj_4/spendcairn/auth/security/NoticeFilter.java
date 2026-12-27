package io.github.rj_4.spendcairn.auth.security;

import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.user.service.AccountService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Refuses the requests of a user who has not accepted the current privacy notice (AUTH-5, PRIV-2). It
 * runs after {@link BlockedUserFilter} (design section 5.3).
 *
 * <p>Every endpoint needs the acceptance, except those listed here, so that a new endpoint is covered
 * without anyone having to remember it. Each is named with its method, so that another method on the
 * same path is covered too.
 */
class NoticeFilter extends ApiFilter {

    private static final PathPatternRequestMatcher.Builder ADDRESS = PathPatternRequestMatcher.withDefaults();

    /**
     * The login, the notice, its acceptance, the own profile, logout and account deletion. The login
     * endpoints are here for a request that still carries a session.
     */
    private static final RequestMatcher EXEMPT = new OrRequestMatcher(
            ADDRESS.matcher(HttpMethod.POST, "/api/v1/auth/nonce"),
            ADDRESS.matcher(HttpMethod.POST, "/api/v1/auth/google"),
            ADDRESS.matcher(HttpMethod.POST, "/api/v1/auth/logout"),
            ADDRESS.matcher(HttpMethod.GET, "/api/v1/notice"),
            ADDRESS.matcher(HttpMethod.POST, "/api/v1/me/notice-acceptance"),
            ADDRESS.matcher(HttpMethod.GET, "/api/v1/me"),
            ADDRESS.matcher(HttpMethod.DELETE, "/api/v1/me"));

    private final AccountService accountService;

    /**
     * Creates the check.
     *
     * @param accountService    knows who accepted the notice
     * @param exceptionResolver gives an error the API's format
     *
     * Throws no exceptions.
     */
    NoticeFilter(AccountService accountService, HandlerExceptionResolver exceptionResolver) {
        super(exceptionResolver);
        this.accountService = accountService;
    }

    /**
     * Tells whether a request is left unchecked.
     *
     * @param request the request
     * @return true if it is not under {@code /api}, or is one of those that need no acceptance
     *
     * Throws no exceptions.
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return super.shouldNotFilter(request) || EXEMPT.matches(request);
    }

    /**
     * Passes the request on if its user has accepted the current notice. Otherwise the answer is 403
     * {@code NOTICE_REQUIRED}. A request without a session goes on: {@link SecurityConfig} decides
     * whether that is allowed. If the acceptance cannot be looked up, the answer is a server error.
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
        if (user != null) {
            try {
                if (!accountService.hasAcceptedNotice((UUID) user.getPrincipal())) {
                    refuse(request, response, new ApiException(HttpStatus.FORBIDDEN, "NOTICE_REQUIRED",
                            "Accept the privacy notice first."));
                    return;
                }
            } catch (RuntimeException failure) {
                refuse(request, response, failure);
                return;
            }
        }
        filterChain.doFilter(request, response);
    }
}
