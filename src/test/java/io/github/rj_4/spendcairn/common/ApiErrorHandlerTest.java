package io.github.rj_4.spendcairn.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** What an exception that nothing else handles puts into the answer and into the log. */
@ExtendWith(OutputCaptureExtension.class)
class ApiErrorHandlerTest {

    /**
     * Checks that neither the answer nor the log repeats the message of an exception or of its
     * causes, which can hold personal data, and that the log still names the exceptions.
     *
     * @param output what the test writes to the console
     * @throws AssertionError if a message appears, or the exceptions are not named
     */
    @Test
    void sec6AnUnexpectedErrorLogsItsTypesButNoMessages(CapturedOutput output) {
        Exception failure = new IllegalStateException("failed for person@example.com",
                new IllegalArgumentException("Failing row contains (Test Person)"));

        ResponseEntity<ProblemDetail> answer = new ApiErrorHandler().handleUnexpected(failure);

        assertThat(answer.getStatusCode().value()).isEqualTo(500);
        assertThat(answer.getBody().getProperties()).containsEntry("code", "INTERNAL_SERVER_ERROR");
        assertThat(answer.getBody().getDetail()).doesNotContain("person@example.com", "Test Person");
        assertThat(output.getAll())
                .contains("java.lang.IllegalStateException", "Caused by: java.lang.IllegalArgumentException",
                        "at " + ApiErrorHandlerTest.class.getName())
                .doesNotContain("person@example.com", "Test Person");
    }

    /**
     * Checks the message that the Spring class we extend logs when an answer fails after part of it was
     * sent. It joins in the exception's message, and uses a logger named after our class.
     *
     * @param output what the test writes to the console
     * @throws Exception if the handler refuses the exception
     * @throws AssertionError if the message appears, or the place that logged it is not named
     */
    @Test
    void sec6SpringsMessageUnderOurLoggerIsNotWritten(CapturedOutput output) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setCommitted(true);

        new ApiErrorHandler().handleException(new HttpMessageNotWritableException("planted-value"),
                new ServletWebRequest(new MockHttpServletRequest(), response));

        assertThat(output.getAll())
                .contains(ApiErrorHandler.class.getName() + " at "
                        + ResponseEntityExceptionHandler.class.getName() + ".handleExceptionInternal(")
                .doesNotContain("planted", "already committed");
    }
}
