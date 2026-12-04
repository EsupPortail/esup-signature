package org.esupportail.esupsignature.web.wssecure;

import eu.europa.esig.dss.enumerations.Indication;
import eu.europa.esig.dss.simplereport.SimpleReport;
import eu.europa.esig.dss.validation.reports.Reports;
import org.esupportail.esupsignature.service.validation.DssSignatureValidationService;
import org.esupportail.esupsignature.service.validation.SimpleSignatureValidationService;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationResult;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationStatus;
import org.esupportail.esupsignature.dss.service.XSLTService;
import org.esupportail.esupsignature.service.SignRequestService;
import org.junit.jupiter.api.Test;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

class ShortSignatureReportTest {
    private final SignRequestService signRequestService = mock(SignRequestService.class);
    private final SimpleSignatureValidationService simpleValidation = mock(SimpleSignatureValidationService.class);
    private final DssSignatureValidationService validationService = mock(DssSignatureValidationService.class);
    private final XSLTService xsltService = mock(XSLTService.class);
    private final byte[] bytes = "%PDF-1.7".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

    @Test
    void rendersASimpleOnlyDocumentWithoutDssReport() throws Exception {
        setupPdf();
        when(simpleValidation.validate(bytes)).thenReturn(List.of(simpleSignature(SimpleSignatureValidationStatus.VERIFIED)));

        String html = controller().shortValidateDocument(1L, "viewer", "viewer");

        assertThat(html).contains("Alice Martin", "alice@example.org", "02/10/2026",
                "data-signature-count=\"1\"", "data-signature-issue=\"false\"", "text-bg-success")
                .doesNotContain("<html");
        verify(signRequestService, never()).isToValidateFilePdf(1L);
        verify(signRequestService, never()).getById(1L);
    }

    @Test
    void keepsTheDigitalReportAndDoesNotShowGreenForAnUntrustedSimpleProof() throws Exception {
        setupPdf();
        when(simpleValidation.validate(bytes)).thenReturn(List.of(simpleSignature(SimpleSignatureValidationStatus.EMBEDDED_ONLY)));
        Reports reports = mock(Reports.class);
        SimpleReport report = mock(SimpleReport.class);
        when(validationService.validate(any(InputStream.class), isNull())).thenReturn(reports);
        when(reports.getSimpleReport()).thenReturn(report);
        when(report.getSignatureIdList()).thenReturn(List.of("S-1"));
        when(report.getIndication("S-1")).thenReturn(Indication.TOTAL_PASSED);
        when(reports.getXmlSimpleReport()).thenReturn("xml-report");
        when(xsltService.generateShortReport("xml-report")).thenReturn("<p>Digital signature report</p>");

        String html = controller().shortValidateDocument(1L, "viewer", "viewer");

        assertThat(html).contains("Alice Martin", "Digital signature report", "data-signature-count=\"2\"",
                "data-signature-issue=\"true\"", "text-bg-warning").doesNotContain("text-bg-success");
    }

    @Test
    void doesNotAppendAnEmptyDssReportToSimpleSignatures() throws Exception {
        setupPdf();
        when(simpleValidation.validate(bytes)).thenReturn(List.of(simpleSignature(SimpleSignatureValidationStatus.VERIFIED)));
        Reports reports = mock(Reports.class);
        SimpleReport report = mock(SimpleReport.class);
        when(validationService.validate(any(InputStream.class), isNull())).thenReturn(reports);
        when(reports.getSimpleReport()).thenReturn(report);
        when(report.getSignatureIdList()).thenReturn(List.of());

        assertThat(controller().shortValidateDocument(1L, "viewer", "viewer")).contains("Alice Martin", "data-signature-count=\"1\"");
        verifyNoInteractions(xsltService);
    }

    @Test
    void returnsNoReportForAnUnsignedDocument() throws Exception {
        setupPdf();
        when(simpleValidation.validate(bytes)).thenReturn(List.of());

        assertThat(controller().shortValidateDocument(1L, "viewer", "viewer")).isNull();
    }

    @Test
    void doesNotReadPdfProofsForANonPdfDocument() throws Exception {
        when(signRequestService.getToValidateFile(1L)).thenReturn(new ByteArrayInputStream(new byte[]{1, 2, 3}));
        when(signRequestService.isToValidateFilePdf(1L)).thenReturn(false);

        assertThat(controller().shortValidateDocument(1L, "viewer", "viewer")).isNull();
        verifyNoInteractions(simpleValidation);
    }

    private void setupPdf() throws Exception {
        when(signRequestService.getToValidateFile(1L)).thenReturn(new ByteArrayInputStream(bytes));
        when(signRequestService.isToValidateFilePdf(1L)).thenReturn(true);
    }

    private SimpleSignatureValidationResult simpleSignature(SimpleSignatureValidationStatus status) {
        SimpleSignatureProof proof = new SimpleSignatureProof();
        proof.setProofId("proof-1");
        proof.setCreatedAt(Date.from(java.time.Instant.parse("2026-10-02T12:00:00Z")));
        SimpleSignatureValidationResult result = new SimpleSignatureValidationResult();
        result.setProof(proof);
        result.setSigner("Alice Martin");
        result.setEmail("alice@example.org");
        result.setStatus(status);
        return result;
    }

    private ValidationWsSecureController controller() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        return new ValidationWsSecureController(xsltService, null,
                new org.esupportail.esupsignature.service.validation.DocumentValidationService(validationService, simpleValidation,
                        mock(org.esupportail.esupsignature.service.utils.pdf.PdfService.class)), signRequestService, engine);
    }
}
