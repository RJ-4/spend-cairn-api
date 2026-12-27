package io.github.rj_4.spendcairn.auth.security;

import io.github.rj_4.spendcairn.common.ApiException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Refuses an app that is too old for this server (APP-2). Every request states its version in the
 * header {@code X-App-Version}.
 */
class AppVersionFilter extends ApiFilter {

    private static final String HEADER = "X-App-Version";

    private final AppVersion minimum;

    /**
     * Creates the check.
     *
     * @param minimum           the oldest version that may use the server
     * @param exceptionResolver gives an error the API's format
     *
     * Throws no exceptions.
     */
    AppVersionFilter(AppVersion minimum, HandlerExceptionResolver exceptionResolver) {
        super(exceptionResolver);
        this.minimum = minimum;
    }

    /**
     * Passes the request on if the app is new enough. Otherwise, also without a version that can be
     * read, the answer is 426 {@code UPDATE_REQUIRED} with the field {@code minimumVersion}.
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
        boolean newEnough = AppVersion.parse(request.getHeader(HEADER))
                .filter(version -> version.compareTo(minimum) >= 0)
                .isPresent();
        if (!newEnough) {
            refuse(request, response, new ApiException(HttpStatus.UPGRADE_REQUIRED, "UPDATE_REQUIRED",
                    "Install the new version of SpendCairn to go on.",
                    Map.of("minimumVersion", minimum.toString())));
            return;
        }
        filterChain.doFilter(request, response);
    }
}
