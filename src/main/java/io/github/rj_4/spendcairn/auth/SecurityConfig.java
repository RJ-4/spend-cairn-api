package io.github.rj_4.spendcairn.auth;

import io.github.rj_4.spendcairn.common.ApiException;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.firewall.RequestRejectedHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Who may call what (AUTH-6, design section 5.3). Every request needs a session, except those listed
 * here, so that a new endpoint is protected without anyone having to remember it.
 */
@Configuration
class SecurityConfig {

    /** All that can be called without a session: logging in, and the health check. */
    private static final String[] OPEN_PATHS = {"/api/v1/auth/nonce", "/api/v1/auth/google", "/actuator/health"};

    /**
     * Builds the checks that every request passes.
     *
     * <p>CSRF protection is off. It stops another web site from using a login that the browser sends
     * by itself, such as a cookie. This API has no cookies: a request is logged in only by the header
     * that the app adds itself. For the same reason no server-side web session is made.
     *
     * @param http     Spring Security's settings
     * @param sessions knows the sessions
     * @param errors   gives an error the API's format
     * @return the checks
     * @throws org.springframework.beans.factory.BeanCreationException if they cannot be built
     */
    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, SessionService sessions,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors) {
        return http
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
                        .anyRequest().authenticated())
                .exceptionHandling(failures -> failures.authenticationEntryPoint((request, response, failure) ->
                        errors.resolveException(request, response, null, new ApiException(HttpStatus.UNAUTHORIZED,
                                "UNAUTHENTICATED", "Log in first."))))
                .addFilterBefore(new SessionFilter(sessions, errors), AnonymousAuthenticationFilter.class)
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
     * @param errors gives an error the API's format
     * @return the handler of refused requests
     *
     * Throws no exceptions.
     */
    @Bean
    RequestRejectedHandler refusedRequests(
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors) {
        return (request, response, failure) -> errors.resolveException(request, response, null,
                new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "The request cannot be read."));
    }
}
