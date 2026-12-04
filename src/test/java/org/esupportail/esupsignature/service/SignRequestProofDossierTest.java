package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.service.export.AuditReportService;
import org.esupportail.esupsignature.service.utils.WebUtilsService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.io.ByteArrayInputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SignRequestProofDossierTest {
    @Test
    void servesAPdfForANonPdfSignedDocument() throws Exception {
        SignRequest request = request(SignRequestStatus.completed);
        Document document = mock(Document.class);
        byte[] signed = "signed XML bytes".getBytes();
        when(document.getInputStream()).thenReturn(new ByteArrayInputStream(signed));
        when(document.getFileName()).thenReturn("signature.xml");
        when(document.getContentType()).thenReturn("application/xml");
        SignRequestService service = mock(SignRequestService.class, CALLS_REAL_METHODS);
        doReturn(request).when(service).getById(42L);
        doReturn(List.of(document)).when(service).getToSignDocuments(42L);
        AuditReportService reports = mock(AuditReportService.class);
        byte[] pdf = "%PDF-export".getBytes();
        when(reports.generatePdf(request, "signature.xml", "application/xml", signed)).thenReturn(pdf);
        ReflectionTestUtils.setField(service, "auditReportService", reports);
        ReflectionTestUtils.setField(service, "webUtilsService", new WebUtilsService(new MockHttpServletRequest(), mock(GlobalProperties.class)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.getProofDossierResponse(42L, response, false);

        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getHeader("Content-Disposition")).contains("inline", ".pdf").doesNotContain(".zip");
        assertThat(response.getContentAsByteArray()).isEqualTo(pdf);
    }

    @Test
    void keepsTheDownloadRestrictionBeforeWorkflowCompletion() {
        SignRequest request = request(SignRequestStatus.pending);
        Workflow workflow = new Workflow();
        workflow.setForbidDownloadsBeforeEnd(true);
        request.getParentSignBook().getLiveWorkflow().setWorkflow(workflow);
        SignRequestService service = mock(SignRequestService.class, CALLS_REAL_METHODS);
        doReturn(request).when(service).getById(42L);
        AuditReportService reports = mock(AuditReportService.class);
        ReflectionTestUtils.setField(service, "auditReportService", reports);

        assertThatThrownBy(() -> service.getProofDossierResponse(42L, new MockHttpServletResponse(), false))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        verifyNoInteractions(reports);
    }

    private static SignRequest request(SignRequestStatus status) {
        SignRequest request = new SignRequest();
        request.setId(42L);
        request.setStatus(status);
        SignBook book = new SignBook();
        book.setSubject("Contrat");
        book.setLiveWorkflow(new LiveWorkflow());
        request.setParentSignBook(book);
        return request;
    }
}
