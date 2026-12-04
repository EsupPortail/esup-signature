package org.esupportail.esupsignature.service.validation;

import eu.europa.esig.dss.enumerations.Indication;
import eu.europa.esig.dss.simplereport.SimpleReport;
import eu.europa.esig.dss.validation.reports.Reports;
import org.esupportail.esupsignature.dto.validation.DocumentValidationResult;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationResult;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationStatus;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DocumentValidationServiceTest {
    private final DssSignatureValidationService dss = mock(DssSignatureValidationService.class);
    private final SimpleSignatureValidationService simple = mock(SimpleSignatureValidationService.class);
    private final PdfService pdf = mock(PdfService.class);
    private final DocumentValidationService service = new DocumentValidationService(dss, simple, pdf);
    private final byte[] bytes = "%PDF-1.7 current document".getBytes(StandardCharsets.US_ASCII);

    @Test
    void computesBothKindsOfSignatureOnceAndReusesAnExistingDssReport() throws Exception {
        Reports reports = mock(Reports.class);
        SimpleReport report = mock(SimpleReport.class);
        when(reports.getSimpleReport()).thenReturn(report);
        when(report.getSignatureIdList()).thenReturn(List.of("S-1"));
        when(report.getIndication("S-1")).thenReturn(Indication.INDETERMINATE);
        SimpleSignatureProof proof = new SimpleSignatureProof();
        proof.setProofId("proof-1");
        SimpleSignatureValidationResult verified = new SimpleSignatureValidationResult();
        verified.setProof(proof);
        verified.setStatus(SimpleSignatureValidationStatus.VERIFIED);
        when(simple.validate(bytes)).thenReturn(List.of(verified));

        DocumentValidationResult result = service.complete(bytes, reports, null, true, false);

        assertThat(result.getSimpleSignatures()).containsExactly(verified);
        assertThat(result.getSignatures()).hasSize(2);
        assertThat(result.getSignatures()).anySatisfy(signature -> {
            assertThat(signature.getIdentifier()).isEqualTo("proof-1");
            assertThat(signature.getStatus()).isEqualTo("SUCCESS");
        });
        assertThat(result.getSignatures()).anySatisfy(signature -> {
            assertThat(signature.getIdentifier()).isEqualTo("S-1");
            assertThat(signature.getStatus()).isEqualTo("WARNING");
        });
        verify(simple, times(1)).validate(bytes);
        verifyNoInteractions(dss, pdf);
    }

    @Test
    void validatesTheProvidedBytesOnceIncludingPdfA() throws Exception {
        List<String> pdfaReport = List.of("secondary", "PDF/A report");
        when(pdf.checkPDFA(bytes, true)).thenReturn(pdfaReport);

        DocumentValidationResult result = service.validate(bytes, null, null, true);

        org.mockito.ArgumentCaptor<InputStream> input = org.mockito.ArgumentCaptor.forClass(InputStream.class);
        verify(dss, times(1)).validate(input.capture(), isNull());
        assertThat(input.getValue().readAllBytes()).isEqualTo(bytes);
        verify(simple, times(1)).validate(bytes);
        verify(pdf, times(1)).checkPDFA(bytes, true);
        assertThat(result.getPdfaReport()).isSameAs(pdfaReport);
    }

    @Test
    void doesNotAttemptPdfChecksOnOtherFormats() throws Exception {
        service.validate("non PDF".getBytes(StandardCharsets.US_ASCII), null, null, true);
        verify(dss).validate(any(InputStream.class), isNull());
        verifyNoInteractions(simple, pdf);
    }

}
