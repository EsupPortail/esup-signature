package org.esupportail.esupsignature.web.log;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.esupportail.esupsignature.dto.ui.global.UiErrorDto;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class ClientLoggerControllerTest {

    @Test
    void deserializesAndLogsClientStackWithoutSerializingItBack() throws Exception {
        com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
        UiErrorDto error = objectMapper.readValue(
                "{\"msg\":\"TypeError\",\"error\":\"rectPad at filepond.js:167:632\"}", UiErrorDto.class);
        assertThat(error.toString()).contains("rectPad at filepond.js:167:632");
        assertThat(objectMapper.writeValueAsString(error)).doesNotContain("rectPad");
        error.setError("x".repeat(9000));
        assertThat(error.toString()).doesNotContain("x".repeat(8193));
    }

    @Test
    void logsClientErrorsAtErrorLevelWithinPayloadLimit() {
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

            request.setContent(new byte[1780]);
            assertThat(controller.log(error, request).getBody()).isTrue();
            assertThat(appender.list.get(1).getFormattedMessage())
                    .contains("$ is not defined", "form-action.js", "12")
                    .doesNotContain("details omitted");

            request.setContent(new byte[65536]);
            assertThat(controller.log(error, request).getBody()).isTrue();
            assertThat(appender.list.get(2).getFormattedMessage())
                    .contains("$ is not defined", "form-action.js", "12")
                    .doesNotContain("details omitted");

            assertThat(appender.list).hasSize(3);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
    @Test
    void logsFirstOversizedPayloadAndSuppressesRepeatedErrors() {
        Logger logger = (Logger) LoggerFactory.getLogger(ClientLoggerController.class);
        Level previousLevel = logger.getLevel();
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.ERROR);
        try {
            ClientLoggerController controller = new ClientLoggerController();
            UiErrorDto error = new UiErrorDto();
            error.setMsg("Oversized client error");
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.setContent(new byte[65537]);

            for (int attempt = 0; attempt < 3; attempt++) {
                ResponseEntity<Boolean> response = controller.log(error, request);
                assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
                assertThat(response.getBody()).isTrue();
            }
            assertThat(appender.list).hasSize(1);
            assertThat(appender.list.get(0).getLevel()).isEqualTo(Level.ERROR);
            assertThat(appender.list.get(0).getFormattedMessage()).contains("65537", "details omitted");
            appender.list.clear();

            logger.setLevel(Level.DEBUG);
            controller.log(error, request);
            assertThat(appender.list).hasSize(1);
            assertThat(appender.list.get(0).getLevel()).isEqualTo(Level.DEBUG);
            assertThat(appender.list.get(0).getFormattedMessage())
                    .contains("65537", "details omitted")
                    .doesNotContain("Oversized client error");
        } finally {
            logger.setLevel(previousLevel);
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
