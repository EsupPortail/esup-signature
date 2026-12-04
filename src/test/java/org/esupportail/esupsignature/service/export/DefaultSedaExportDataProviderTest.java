package org.esupportail.esupsignature.service.export;

import eu.europa.esig.dss.simplereport.SimpleReport;
import eu.europa.esig.dss.validation.reports.Reports;
import org.esupportail.esupsignature.service.validation.DssSignatureValidationService;
import org.esupportail.esupsignature.dto.ws.SedaExportDataWsDto;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.Log;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.repository.LogRepository;
import org.esupportail.esupsignature.service.SignRequestService;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DefaultSedaExportDataProviderTest {

    @Test
    void buildsVersionedExportDataFromTheLastSignedDocument() {
        Instant generatedAt = Instant.parse("2026-09-09T12:00:00Z");
        Instant eventDate = Instant.parse("2026-09-08T10:15:30Z");
        Instant signatureDate = Instant.parse("2026-09-08T10:10:00Z");

        Document document = mock(Document.class);
        when(document.getId()).thenReturn(42L);
        when(document.getFileName()).thenReturn("décision signée.pdf");
        when(document.getContentType()).thenReturn("application/pdf");
        when(document.getSize()).thenReturn(1234L);
        when(document.getInputStream()).thenReturn(new ByteArrayInputStream(new byte[]{1, 2, 3}));

        SignRequest signRequest = new SignRequest();
        signRequest.setId(12L);
        signRequest.setTitle("Décision UTF-8");
        signRequest.setSignedDocuments(List.of(document));

        Log log = new Log();
        log.setId(7L);
        log.setFinalStatus("signed");
        log.setLogDate(Date.from(eventDate));
        log.setReturnCode("OK");
        log.setEppn("signataire@example.org");
        log.setComment("Document signé");

        SimpleReport simpleReport = mock(SimpleReport.class);
        when(simpleReport.getSignatureIdList()).thenReturn(List.of("signature-1", "signature-2"));
        when(simpleReport.getSignedBy("signature-1")).thenReturn("Alice Martin");
        when(simpleReport.getBestSignatureTime("signature-1")).thenReturn(Date.from(signatureDate));
        when(simpleReport.getSignedBy("signature-2")).thenReturn("Bob Durand");
        when(simpleReport.getBestSignatureTime("signature-2")).thenReturn(Date.from(signatureDate.plusSeconds(60)));

        Reports reports = mock(Reports.class);
        when(reports.getXmlSimpleReport()).thenReturn("<SimpleReport/>");
        when(reports.getSimpleReport()).thenReturn(simpleReport);
        when(reports.getXmlDiagnosticData()).thenReturn("<DiagnosticData/>");

        SignRequestService signRequestService = mock(SignRequestService.class);
        when(signRequestService.getById(12L)).thenReturn(signRequest);
        LogRepository logRepository = mock(LogRepository.class);
        when(logRepository.findBySignRequestId(12L)).thenReturn(List.of(log));
        DssSignatureValidationService validationService = mock(DssSignatureValidationService.class);
        when(validationService.validate(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.isNull()))
                .thenReturn(reports);

        DefaultSedaExportDataProvider provider = new DefaultSedaExportDataProvider(
                signRequestService,
                logRepository,
                validationService,
                Clock.fixed(generatedAt, ZoneOffset.UTC)
        );

        SedaExportDataWsDto data = provider.buildExportData(12L);

        assertEquals("1.0", data.contractVersion());
        assertEquals("2.3", data.sedaVersion());
        assertEquals(generatedAt, data.generatedAt());
        assertEquals("Décision UTF-8", data.title());
        assertEquals(1, data.documents().size());
        assertEquals("décision signée.pdf", data.documents().getFirst().fileName());
        assertEquals("/ws/signrequests/get-last-file/12", data.documents().getFirst().contentPath());
        assertEquals(eventDate, data.events().getFirst().date());
        assertNotNull(data.validation());
        assertEquals("<DiagnosticData/>", data.validation().diagnosticData());
        assertEquals(2, data.validation().signers().size());
        assertEquals("Alice Martin", data.validation().signers().getFirst().signedBy());
        assertEquals(signatureDate, data.validation().signers().getFirst().bestSignatureTime());
    }
}
