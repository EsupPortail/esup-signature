package org.esupportail.esupsignature.web.log;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.esupportail.esupsignature.dto.ui.global.UiErrorDto;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class ClientLoggerControllerTest {

    @Test
    void logsClientErrorsAtErrorLevelIncludingOversizedPayloads() {
        Logger logger = (Logger) LoggerFactory.getLogger(ClientLoggerController.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            ClientLoggerController controller = new ClientLoggerController();
            UiErrorDto error = new UiErrorDto();
            error.setMsg("$ is not defined");
            error.setUrl("/user/signrequests/1/form-action.js");
            error.setLineNumber("12");
            MockHttpServletRequest request = new MockHttpServletRequest();

            assertThat(controller.log(error, request).getBody()).isTrue();
            assertThat(appender.list).hasSize(1);
            assertThat(appender.list.get(0).getLevel()).isEqualTo(Level.ERROR);
            assertThat(appender.list.get(0).getFormattedMessage())
                    .contains("$ is not defined", "form-action.js", "12");

            request.setContent(new byte[1001]);
            assertThat(controller.log(error, request).getBody()).isTrue();
            assertThat(appender.list).hasSize(2);
            assertThat(appender.list.get(1).getLevel()).isEqualTo(Level.ERROR);
            assertThat(appender.list.get(1).getFormattedMessage())
                    .contains("1001", "details omitted")
                    .doesNotContain("$ is not defined");
            error.setMsg("ResizeObserver loop completed with undelivered notifications. | ResizeObserverDiagnostics: observer-1");
            request.setContent(new byte[60000]);
            controller.log(error, request);
            assertThat(appender.list.get(2).getFormattedMessage()).contains("ResizeObserverDiagnostics", "observer-1");
            request.setContent(new byte[65537]);
            controller.log(error, request);
            assertThat(appender.list.get(3).getFormattedMessage()).contains("details omitted");
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
