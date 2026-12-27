package io.github.rj_4.spendcairn.auth.security;

import io.github.rj_4.spendcairn.auth.service.SessionService;
import io.github.rj_4.spendcairn.common.ApiException;
import io.github.rj_4.spendcairn.user.service.AccountService;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.firewall.RequestRejectedHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Who may call what (AUTH-6), and the checks on every request in the order of design section 5.3. Every
 * request needs a session, except those listed here, so that a new endpoint is protected without anyone
 * having to remember it.
 */
@Configuration
class SecurityConfig {

    /** What can be called without a session, besides reading the notice: logging in, and the health check. */
    private static final String[] OPEN_PATHS = {"/api/v1/auth/nonce", "/api/v1/auth/google", "/actuator/health"};

    /**
     * Builds the checks that every request passes. Those under {@code /api} are, in this order: the
     * app's version, the rate limit, the size of the body, the session, that the user is not blocked,
     * and that the user has accepted the privacy notice. The session is read before the rate limit,
     * which counts by user, but a request without one is refused only after it.
     *
     * <p>CSRF protection is off. It stops another web site from using a login that the browser sends
     * by itself, such as a cookie. This API has no cookies: a request is logged in only by the header
     * that the app adds itself. For the same reason no server-side web session is made.
     *
     * @param httpSecurity      Spring Security's settings
     * @param sessionService    knows the sessions
     * @param rateLimiter       counts the requests
     * @param accountService    knows who is blocked and who accepted the notice
     * @param minimumAppVersion the oldest app version that may use the server, as x.y.z
     * @param exceptionResolver gives an error the API's format
     * @return the checks
     * @throws IllegalArgumentException                                if the minimum version cannot be read
     * @throws org.springframework.beans.factory.BeanCreationException if the checks cannot be built
     */
    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity httpSecurity, SessionService sessionService, RateLimiter rateLimiter,
            AccountService accountService, @Value("${spendcairn.minimum-app-version}") String minimumAppVersion,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
        AppVersion minimum = AppVersion.parse(minimumAppVersion).orElseThrow(() -> new IllegalArgumentException(
                "spendcairn.minimum-app-version must have the form x.y.z"));
        return httpSecurity
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(web -> web.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Spring Security's own logout and its memory of refused requests are for web pages.
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(requests -> requests
                        // The second pass of a request that already failed, which writes its error.
                        // Without this, every such error would turn into 401.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(OPEN_PATHS).permitAll()
                        // The login screen shows the notice, before there is a session.
                        .requestMatchers(HttpMethod.GET, "/api/v1/notice").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(failures -> failures.authenticationEntryPoint((request, response, failure) ->
                        exceptionResolver.resolveException(request, response, null,
                                new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Log in first."))))
                // Filters that are put before the same filter run in the order in which they are added
                // here. All run before Spring Security names a request without a session "anonymous".
                .addFilterBefore(new AppVersionFilter(minimum, exceptionResolver), AnonymousAuthenticationFilter.class)
                .addFilterBefore(new SessionFilter(sessionService, exceptionResolver),
                        AnonymousAuthenticationFilter.class)
                .addFilterBefore(new RateLimitFilter(rateLimiter, exceptionResolver),
                        AnonymousAuthenticationFilter.class)
                .addFilterBefore(new BodyLimitFilter(exceptionResolver), AnonymousAuthenticationFilter.class)
                .addFilterBefore(new BlockedUserFilter(accountService, exceptionResolver),
                        AnonymousAuthenticationFilter.class)
                .addFilterBefore(new NoticeFilter(accountService, exceptionResolver),
                        AnonymousAuthenticationFilter.class)
                .build();
    }

    /**
     * Answers a request that Spring Security refuses as malformed before any check, such as one with a
     * semicolon or a double slash in its address, or with an unknown HTTP method: 400
     * {@code INVALID_REQUEST} in the API's error format (design section 4). Without this the answer
     * would have another format. Spring Security finds the bean by its type.
     *
     * <p>The reason of the refusal is not passed on, because it can quote what was sent.
     *
     * @param exceptionResolver gives an error the API's format
     * @return the handler of refused requests
     *
     * Throws no exceptions.
     */
    @Bean
    RequestRejectedHandler refusedRequests(
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
        return (request, response, failure) -> exceptionResolver.resolveException(request, response, null,
                new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "The request cannot be read."));
    }
}
