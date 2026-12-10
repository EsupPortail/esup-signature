package org.esupportail.esupsignature.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpSession;
import org.esupportail.esupsignature.exception.EsupSignatureRestException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SignBookSigningServiceTest {
    private final SignBookService signBookService = mock(SignBookService.class);
    private final MessageSource messageSource = mock(MessageSource.class);
    private final HttpSession httpSession = mock(HttpSession.class);
    private final SignBookSigningService signBookSigningService = new SignBookSigningService(
            signBookService, new ObjectMapper(), messageSource);
    private final Logger logger = (Logger) LoggerFactory.getLogger(SignBookSigningService.class);
    private final ListAppender<ILoggingEvent> listAppender = new ListAppender<>();
    private Level previousLevel;

    @BeforeEach
    void captureLogs() {
        previousLevel = logger.getLevel();
        logger.setLevel(Level.INFO);
        listAppender.start();
        logger.addAppender(listAppender);
    }

    @AfterEach
    void restoreLogger() {
        logger.detachAppender(listAppender);
        listAppender.stop();
        logger.setLevel(previousLevel);
    }

    @Test
    void logsRedirectAsInformation() throws Exception {
        checkResult("initNexu", Level.INFO);
    }

    @Test
    void logsBusinessFailureAsWarning() throws Exception {
        checkResult("Signature failed", Level.WARN);
    }

    private void checkResult(String result, Level level) throws Exception {
        when(signBookService.initMassSign("user", "user", "[\"42\"]", httpSession,
                "secret-password", "nexuCert", null)).thenReturn(result);
        assertThat(signBookSigningService.initMassSign("user", "user", "[\"42\"]", httpSession,
                "secret-password", "nexuCert", null)).isEqualTo(result);
        assertThat(listAppender.list).hasSize(1);
        assertThat(listAppender.list.get(0).getLevel()).isEqualTo(level);
        assertThat(listAppender.list.get(0).getFormattedMessage()).contains("nexuCert").doesNotContain("secret-password");
    }

    @Test
    void logsRestFailureWithStackTrace() throws Exception {
        EsupSignatureRestException exception = new EsupSignatureRestException("Client disconnected");
        when(signBookService.initMassSign(anyString(), anyString(), anyString(), eq(httpSession),
                anyString(), anyString(), isNull())).thenThrow(exception);
        when(messageSource.getMessage(eq("signature.rest.cancelled"), isNull(), any())).thenReturn("Cancelled");
        assertThat(signBookSigningService.initMassSign("user", "user", "[\"42\"]", httpSession,
                "secret-password", "nexuCert", null)).isEqualTo("Cancelled");
        assertThat(listAppender.list).hasSize(1);
        ILoggingEvent event = listAppender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.ERROR);
        assertThat(event.getThrowableProxy().getMessage()).isEqualTo("Client disconnected");
        assertThat(event.getFormattedMessage()).doesNotContain("secret-password");
    }
}
