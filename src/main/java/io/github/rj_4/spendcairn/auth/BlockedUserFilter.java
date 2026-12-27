package io.github.rj_4.spendcairn.auth;

import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.user.AccountService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** Refuses the requests of a blocked user. It runs after {@link SessionFilter}, which names the user. */
class BlockedUserFilter extends ApiFilter {

    private final AccountService accounts;

    /**
     * Creates the check.
     *
     * @param accounts knows the accounts
     * @param errors   gives an error the API's format
     *
     * Throws no exceptions.
     */
    BlockedUserFilter(AccountService accounts, HandlerExceptionResolver errors) {
        super(errors);
        this.accounts = accounts;
    }

    /**
     * Passes the request on unless its user is blocked, who gets 403 {@code BLOCKED}. A request without
     * a session goes on: {@link SecurityConfig} decides whether that is allowed. If the account cannot
     * be looked up, the answer is a server error.
     *
     * @param request  the request
     * @param response the answer
     * @param chain    what comes after this check
     * @throws ServletException if a later filter or the endpoint throws it
     * @throws IOException      if the request or the answer cannot be read or written
     */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication user = SecurityContextHolder.getContext().getAuthentication();
        if (user != null) {
            try {
                if (accounts.isBlocked((UUID) user.getPrincipal())) {
                    refuse(request, response, new ApiException(HttpStatus.FORBIDDEN, "BLOCKED",
                            "Your account is blocked."));
                    return;
                }
            } catch (RuntimeException failure) {
                refuse(request, response, failure);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
