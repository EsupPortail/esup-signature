package org.esupportail.esupsignature.service.ui;

import eu.europa.esig.dss.enumerations.Indication;
import eu.europa.esig.dss.enumerations.SignatureQualification;
import eu.europa.esig.dss.simplereport.SimpleReport;
import eu.europa.esig.dss.validation.reports.Reports;
import org.esupportail.esupsignature.service.validation.DssSignatureValidationService;
import org.esupportail.esupsignature.service.validation.DocumentValidationService;
import org.esupportail.esupsignature.service.validation.SimpleSignatureValidationService;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureIdentity;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.dto.validation.ValidationSignatureViewDto;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

class OriginalDocumentSignaturesTest {
    private final PdfService pdfService = mock(PdfService.class);
    private final DssSignatureValidationService validationService = mock(DssSignatureValidationService.class);
    private final SimpleSignatureValidationService simple = mock(SimpleSignatureValidationService.class);
    private final DocumentValidationService documentValidationService = new DocumentValidationService(
            validationService, simple, pdfService);
    private final UiFetchSignRequestService service = new UiFetchSignRequestService(
            null, null, null, null, null, null, null, null, null, null,
            pdfService, documentValidationService, new GlobalProperties());

    @Test
    void listsSimpleAndQualifiedSignaturesFromTheOriginalInsteadOfTheCurrentDocument() {
        byte[] bytes = new byte[]{1, 2, 3, 4};
        Document original = pdfDocument(1L, bytes);
        Document current = pdfDocument(2L, new byte[]{5});
        SignRequest request = new SignRequest();
        request.setOriginalDocuments(List.of(original));
        SimpleSignatureProof proof = new SimpleSignatureProof();
        proof.setProofId("simple-1");
        proof.setCreatedAt(new Date(1000));
        proof.setRevisionLength(2L);
        SimpleSignatureIdentity identity = new SimpleSignatureIdentity();
        identity.setSigner("Alice Martin");
        when(pdfService.readSimpleSignatureProofs(bytes)).thenReturn(List.of(proof));
        when(pdfService.readSimpleSignatureIdentity(new byte[]{1, 2}, "simple-1")).thenReturn(identity);
        Reports reports = digitalReport();
        when(validationService.validate(any(InputStream.class), isNull())).thenReturn(reports);

        List<ValidationSignatureViewDto> signatures = service.readOriginalSignatures(request, current, mock(Reports.class));

        assertThat(signatures).extracting(ValidationSignatureViewDto::getSigner)
                .containsExactly("Alice Martin", "Bob Dupont");
        assertThat(signatures.get(0).getType()).isEqualTo("SIMPLE");
        assertThat(signatures.get(1).getQualification()).isEqualTo("QESIG");
        assertThat(signatures.get(1).getDate()).isEqualTo(new Date(2000));
        verify(validationService).validate(any(InputStream.class), isNull());
        verifyNoInteractions(simple);
    }

    @Test
    void reusesTheCurrentReportWhenItAlreadyDescribesTheOriginal() {
        byte[] bytes = new byte[]{1};
        Document original = pdfDocument(1L, bytes);
        SignRequest request = new SignRequest();
        request.setOriginalDocuments(List.of(original));
        when(pdfService.readSimpleSignatureProofs(bytes)).thenReturn(List.of());

        assertThat(service.readOriginalSignatures(request, original, digitalReport()))
                .extracting(ValidationSignatureViewDto::getSigner).containsExactly("Bob Dupont");
        verifyNoInteractions(validationService, simple);
    }

    @Test
    void skipsNonPdfDocuments() {
        Document original = mock(Document.class);
        SignRequest request = new SignRequest();
        request.setOriginalDocuments(List.of(original));

        assertThat(service.readOriginalSignatures(request, null, null)).isEmpty();
        verifyNoInteractions(pdfService, validationService, simple);
    }

    @Test
    void reusesANullCurrentReportWithoutValidatingAgain() {
        byte[] bytes = new byte[]{1};
        Document original = pdfDocument(1L, bytes);
        SignRequest request = new SignRequest();
        request.setOriginalDocuments(List.of(original));
        when(pdfService.readSimpleSignatureProofs(bytes)).thenReturn(List.of());

        assertThat(service.readOriginalSignatures(request, original, null)).isEmpty();

        verifyNoInteractions(validationService, simple);
    }

    private Document pdfDocument(Long id, byte[] bytes) {
        Document document = mock(Document.class);
        when(document.getId()).thenReturn(id);
        when(document.isPdf()).thenReturn(true);
        when(document.getInputStream()).thenAnswer(invocation -> new ByteArrayInputStream(bytes));
        return document;
    }

    private Reports digitalReport() {
        Reports reports = mock(Reports.class);
        SimpleReport report = mock(SimpleReport.class);
        when(reports.getSimpleReport()).thenReturn(report);
        when(report.getSignatureIdList()).thenReturn(List.of("S-1"));
        when(report.getSignedBy("S-1")).thenReturn("Bob Dupont");
        when(report.getBestSignatureTime("S-1")).thenReturn(new Date(2000));
        when(report.getIndication("S-1")).thenReturn(Indication.TOTAL_PASSED);
        when(report.getSignatureQualification("S-1")).thenReturn(SignatureQualification.QESIG);
        return reports;
    }
}
