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
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
    @Test
    void logsOnlyKnownResizeObserverNotificationsAtDebugLevel() {
        Logger logger = (Logger) LoggerFactory.getLogger(ClientLoggerController.class);
        Level previousLevel = logger.getLevel();
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.DEBUG);
        try {
            ClientLoggerController controller = new ClientLoggerController();
            UiErrorDto error = new UiErrorDto();
            MockHttpServletRequest request = new MockHttpServletRequest();
            error.setMsg("ResizeObserver loop completed with undelivered notifications. | ResizeObserverDiagnostics: observer-1");
            request.setContent(new byte[60000]);
            assertThat(controller.log(error, request).getBody()).isTrue();
            assertThat(appender.list.get(0).getLevel()).isEqualTo(Level.DEBUG);
            assertThat(appender.list.get(0).getFormattedMessage()).contains("observer-1");
            request.setContent(new byte[65537]);
            controller.log(error, request);
            assertThat(appender.list.get(1).getLevel()).isEqualTo(Level.DEBUG);
            assertThat(appender.list.get(1).getFormattedMessage()).contains("details omitted");

            request.setContent(new byte[0]);
            error.setMsg("ResizeObserver loop limit exceeded");
            controller.log(error, request);
            assertThat(appender.list.get(2).getLevel()).isEqualTo(Level.DEBUG);
            logger.setLevel(Level.ERROR);
            controller.log(error, request);
            assertThat(appender.list).hasSize(3);

            error.setMsg("ResizeObserver loop unexpected failure");
            controller.log(error, request);
            assertThat(appender.list.get(3).getLevel()).isEqualTo(Level.ERROR);
            error.setMsg(null);
            controller.log(error, request);
            assertThat(appender.list.get(4).getLevel()).isEqualTo(Level.ERROR);
        } finally {
            logger.setLevel(previousLevel);
            logger.detachAppender(appender);
            appender.stop();
        }
    }

}
