package io.github.rj_4.spendcairn.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.ServletException;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** The line of a request in the cases that no request to the running application reaches. */
@ExtendWith(OutputCaptureExtension.class)
class RequestLogFilterTest {

    /**
     * Checks that a method that a caller made up is not written, and that a request whose failure
     * nothing answered is logged with status 500, and its failure goes on.
     *
     * @param output what is written to the console
     * @throws AssertionError if the line is different
     */
    @Test
    void sec6AnUnknownMethodAndAnUnansweredFailureAreLoggedSafely(CapturedOutput output) {
        MockHttpServletRequest request = new MockHttpServletRequest("PLANTED", "/api/v1/planted");

        assertThatThrownBy(() -> new RequestLogFilter().doFilter(request, new MockHttpServletResponse(),
                (ignored, alsoIgnored) -> {
                    throw new ServletException("planted-failure");
                })).isInstanceOf(ServletException.class);

        assertThat(output.getAll())
                .contains("method=OTHER route=none status=500 durationMs=")
                .doesNotContainIgnoringCase("planted");
    }

    /**
     * Checks that a request outside {@code /api}, such as the health check, is not logged.
     *
     * @param output what is written to the console
     * @throws ServletException if the filter fails
     * @throws IOException      if the filter fails
     * @throws AssertionError   if a line is written
     */
    @Test
    void sec6TheHealthCheckIsNotLogged(CapturedOutput output) throws ServletException, IOException {
        new RequestLogFilter().doFilter(new MockHttpServletRequest("GET", "/actuator/health"),
                new MockHttpServletResponse(), (ignored, alsoIgnored) -> {
                });

        assertThat(output.getAll()).doesNotContain("route=");
    }
}
