package org.esupportail.esupsignature.web.wssecure;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;

import jakarta.servlet.http.HttpSession;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.SignBookSigningService;
import org.esupportail.esupsignature.service.SignRequestService;
import org.esupportail.esupsignature.service.export.SedaExportService;
import org.esupportail.esupsignature.service.utils.StepStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.apache.catalina.connector.ClientAbortException;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import ch.qos.logback.classic.Level;
import java.io.IOException;
import java.util.stream.Stream;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class GlobalWsSecureControllerTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(GlobalWsSecureController.class);

    static Stream<IOException> disconnectedResponses() {
        return Stream.of(new ClientAbortException("Connection reset"),
                new AsyncRequestNotUsableException("Write failed", new ClientAbortException("Connection reset")));
    }

    @ParameterizedTest
    @MethodSource("disconnectedResponses")
    void logsOnlyWarnWithoutReturningAResponseOnClientDisconnect(IOException failure) throws Exception {
        SignRequestService signRequestService = mock(SignRequestService.class);
        GlobalWsSecureController controller = new GlobalWsSecureController(null, signRequestService, null, null, null, null, null, null);
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.getOutputStream().write(1);
        response.flushBuffer();
        doThrow(failure).when(signRequestService).getToSignFileResponseWithCode(42L, response);
        Logger logger = (Logger) LoggerFactory.getLogger(GlobalWsSecureController.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertNull(controller.printWithCode("user", "user", 42L, response));

            assertEquals(200, response.getStatus());
            assertEquals(1, appender.list.size());
            ILoggingEvent event = appender.list.get(0);
            assertEquals(Level.WARN, event.getLevel());
            assertEquals(failure.getMessage(), event.getFormattedMessage());
            assertNull(event.getThrowableProxy());
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void preservesErrorLoggingForPrintFailures() throws Exception {
        SignRequestService signRequestService = mock(SignRequestService.class);
        GlobalWsSecureController controller = new GlobalWsSecureController(null, signRequestService, null, null, null, null, null, null);
        MockHttpServletResponse response = new MockHttpServletResponse();
        IOException failure = new IOException("PDF processing failed");
        doThrow(failure).when(signRequestService).getToSignFileResponseWithCode(42L, response);
        Logger logger = (Logger) LoggerFactory.getLogger(GlobalWsSecureController.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            ResponseEntity<Void> result = controller.printWithCode("user", "user", 42L, response);

            assertEquals(404, result.getStatusCode().value());
            assertEquals(1, appender.list.size());
            ILoggingEvent event = appender.list.get(0);
            assertEquals(Level.ERROR, event.getLevel());
            assertEquals(failure.getMessage(), event.getThrowableProxy().getMessage());
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void returnsAndLogsTheUploadFailure() throws Exception {
        GlobalProperties properties = mock(GlobalProperties.class);
        SignBookService service = mock(SignBookService.class);
        MultipartFile[] files = {new MockMultipartFile("multipartFiles", "locked.pdf", "application/pdf", new byte[]{1})};
        EsupSignatureRuntimeException failure = new EsupSignatureRuntimeException("PDF upload rejected");
        when(service.addDocumentsToSignBook(6421L, files, "user", null, false, false, null)).thenThrow(failure);
        GlobalWsSecureController controller = new GlobalWsSecureController(properties, null, service, null, null, null, null, null);
        Logger logger = (Logger) LoggerFactory.getLogger(GlobalWsSecureController.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            ResponseEntity<?> response = controller.addDocumentToNewSignRequest(6421L, "user", "user", files, false, null);

            assertEquals(400, response.getStatusCode().value());
            assertEquals(failure.getMessage(), response.getBody());
            ILoggingEvent event = appender.list.stream()
                    .filter(entry -> entry.getThrowableProxy() != null).findFirst().orElseThrow();
            assertEquals("Failed to add documents to signbook 6421", event.getFormattedMessage());
            assertEquals(failure.getMessage(), event.getThrowableProxy().getMessage());
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void signalsPasswordFailuresAndForwardsThePasswordForUnlocking() throws Exception {
        SignBookService service = mock(SignBookService.class);
        MultipartFile[] files = {new MockMultipartFile("multipartFiles", "locked.pdf", "application/pdf", new byte[]{1})};
        when(service.addDocumentsToSignBook(6421L, files, "user", null, false, false, "wrong"))
                .thenThrow(new EsupSignatureRuntimeException("Incorrect password",
                        mock(org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException.class)));
        GlobalWsSecureController controller = new GlobalWsSecureController(mock(GlobalProperties.class), null, service, null, null, null, null, null);

        ResponseEntity<?> failure = controller.addDocumentToNewSignRequest(6421L, "user", "user", files, false, "wrong");
        assertEquals(400, failure.getStatusCode().value());
        assertEquals(Map.of("code", "PDF_PASSWORD_REQUIRED", "message", "Incorrect password"), failure.getBody());

        when(service.addDocumentsToSignBook(6421L, files, "user", null, false, false, "correct")).thenReturn(List.of());
        ResponseEntity<?> success = controller.addDocumentToNewSignRequest(6421L, "user", "user", files, false, "correct");
        assertEquals(200, success.getStatusCode().value());
        verify(service).addDocumentsToSignBook(6421L, files, "user", null, false, false, "correct");
    }

    @Test
    void preservesForbiddenStatusForDownloadRoutes() throws Exception {
        SignRequestService service = mock(SignRequestService.class);
        GlobalWsSecureController controller = new GlobalWsSecureController(null, service, null, null, null, null, null, null);
        MockHttpServletResponse response = new MockHttpServletResponse();
        ResponseStatusException forbidden = new ResponseStatusException(HttpStatus.FORBIDDEN);
        doThrow(forbidden).when(service).getToSignFileResponse(42L, "attachment", response, false);
        doThrow(forbidden).when(service).getToSignFileResponse(42L, "inline", response, false);
        doThrow(forbidden).when(service).getProofDossierResponse(42L, response, false);

        org.junit.jupiter.api.Assertions.assertThrows(ResponseStatusException.class,
                () -> controller.getLastFile("user", "user", 42L, response));
        org.junit.jupiter.api.Assertions.assertThrows(ResponseStatusException.class,
                () -> controller.getLastFileFromSignRequestInLine("user", "user", 42L, response));
        org.junit.jupiter.api.Assertions.assertThrows(ResponseStatusException.class,
                () -> controller.getLastFileReport("user", "user", 42L, new MockHttpServletRequest(), response));
    }

    @Test
    void downloadsThePdfDossierThroughTheReportRoute() throws Exception {
        SignRequestService service = mock(SignRequestService.class);
        GlobalWsSecureController controller = new GlobalWsSecureController(null, service, null, null, null, null, null, null);
        MockHttpServletResponse response = new MockHttpServletResponse();

        ResponseEntity<Void> result = controller.getLastFileReport("user", "user", 42L, new MockHttpServletRequest(), response);

        assertEquals(200, result.getStatusCode().value());
        verify(service).getProofDossierResponse(42L, response, false);
        verify(service, never()).getSignedFileAndReportResponse(anyLong(), any(), anyBoolean());
    }

    @Test
    void showsAnErrorToastWhenSedaExporterIsDown() throws Exception {
        SignRequestService signRequestService = mock(SignRequestService.class);
        SignRequest signRequest = mock(SignRequest.class);
        when(signRequestService.getById(12L)).thenReturn(signRequest);
        SedaExportService sedaExportService = mock(SedaExportService.class);
        when(sedaExportService.generateSip(12L))
                .thenThrow(new EsupSignatureRuntimeException("Le service d'export SEDA est indisponible"));
        GlobalWsSecureController controller = new GlobalWsSecureController(
                null, signRequestService, null, null, null, sedaExportService, null, null);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Referer", "http://localhost/user/signrequests/12");
        RedirectAttributesModelMap redirectAttributes = new RedirectAttributesModelMap();

        ModelAndView modelAndView = controller.getSeda(
                "user", "user", 12L, request, new MockHttpServletResponse(), redirectAttributes);

        assertEquals("redirect:http://localhost/user/signrequests/12", modelAndView.getViewName());
        UiMessageDto message = (UiMessageDto) redirectAttributes.getFlashAttributes().get("message");
        assertEquals("error", message.getType());
        assertEquals("Le service d'export SEDA est indisponible", message.getText());
    }

    @Test
    void initializesEveryRequestAndReturnsOrderedNexuIdsWhenSignAllIsSelected() throws Exception {
        SignRequestService signRequestService = mock(SignRequestService.class);
        SignBookService signBookService = mock(SignBookService.class);
        SignBookSigningService signBookSigningService = mock(SignBookSigningService.class);
        HttpSession session = mock(HttpSession.class);
        SignRequest first = mock(SignRequest.class);
        SignRequest second = mock(SignRequest.class);
        when(first.getId()).thenReturn(11L);
        when(second.getId()).thenReturn(12L);
        when(signRequestService.getSignRequests(12L)).thenReturn(List.of(first, second));
        when(signBookSigningService.initSign(anyLong(), anyString(), nullable(String.class), nullable(String.class),
                nullable(String.class), eq("nexuCert"), nullable(String.class), nullable(Long.class),
                eq("user@example.org"), eq("user@example.org"), eq(false)))
                .thenReturn(StepStatus.nexu_redirect);
        GlobalWsSecureController controller = new GlobalWsSecureController(
                null, signRequestService, signBookService, signBookSigningService, null, null, null, null);

        String formData = "{\"Nom\":\"Claire\"}";
        ResponseEntity<String> response = controller.sign(
                "user@example.org", "user@example.org", 12L, "[]", null, formData, null,
                "nexuCert", true, null, session);

        assertEquals("initNexu:11,12", response.getBody());
        verify(signBookSigningService).initSign(11L, "[]", null, "{}", null, "nexuCert",
                null, null, "user@example.org", "user@example.org", false);
        verify(signBookSigningService).initSign(12L, "[]", null, formData, null, "nexuCert",
                null, null, "user@example.org", "user@example.org", false);
    }
}
