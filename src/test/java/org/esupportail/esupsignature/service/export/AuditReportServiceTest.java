package org.esupportail.esupsignature.service.export;

import com.fasterxml.jackson.databind.ObjectMapper;
import eu.europa.esig.dss.diagnostic.CertificateWrapper;
import eu.europa.esig.dss.diagnostic.DiagnosticData;
import eu.europa.esig.dss.diagnostic.SignatureWrapper;
import eu.europa.esig.dss.diagnostic.TrustServiceWrapper;
import eu.europa.esig.dss.diagnostic.CertificateRevocationWrapper;
import eu.europa.esig.dss.enumerations.CertificateStatus;
import eu.europa.esig.dss.enumerations.Indication;
import eu.europa.esig.dss.simplereport.SimpleReport;
import eu.europa.esig.dss.validation.reports.Reports;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.text.PDFTextStripper;
import org.esupportail.esupsignature.service.validation.DocumentValidationService;
import org.esupportail.esupsignature.dto.validation.DocumentValidationResult;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationResult;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationStatus;
import org.esupportail.esupsignature.dto.audit.ProofDossierDto;
import org.esupportail.esupsignature.dto.validation.ValidationSignatureViewDto;
import org.esupportail.esupsignature.entity.AuditTrail;
import org.esupportail.esupsignature.entity.AuditStep;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.Log;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.service.AuditTrailService;
import org.esupportail.esupsignature.service.LogService;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuditReportServiceTest {
    private final AuditTrailService audits = mock(AuditTrailService.class);
    private final LogService logs = mock(LogService.class);
    private final DocumentValidationService validation = mock(DocumentValidationService.class);
    private final GlobalProperties globalProperties = mock(GlobalProperties.class);
    private final AuditReportService service = new AuditReportService(audits, logs, validation, engine(), new ObjectMapper(), globalProperties);

    @Test
    void exportsAPaginatedPdfWithExactOriginalsAndTheActualDssReports() throws Exception {
        when(globalProperties.getRootUrl()).thenReturn("https://signature.example.org");
        byte[] signed;
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(output);
            signed = output.toByteArray();
        }
        byte[] original = "original document bytes".getBytes(StandardCharsets.UTF_8);
        SignRequest request = request(original);
        AuditTrail audit = new AuditTrail();
        audit.setEvidenceVersion(SignRequest.CURRENT_BUSINESS_LOG_VERSION);
        audit.setDocumentId("507");
        audit.setDocumentCheckSum(DigestUtils.sha3_256Hex(signed));
        when(audits.getAuditTrailByToken(request.getToken())).thenReturn(audit);
        List<Log> events = new ArrayList<>();
        for (int index = 0; index < 28; index++) {
            Log event = new Log();
            event.setId((long) index);
            event.setEventId("event-" + index);
            event.setOccurredAt(Date.from(Instant.parse("2026-01-15T10:00:00Z").plusSeconds(index)));
            event.setEppn("alice@example.org");
            event.setAction("Apposition de signature");
            event.setComment(index == 0 ? "<script>alert('unsafe')</script>" : null);
            event.setOperationId(event.getEventId());
            event.setIp("192.0.2.1");
            event.setOutcome("SUCCESS");
            events.add(event);
        }
        when(logs.getFullBySignRequest(request.getId())).thenReturn(events);
        Reports reports = mock(Reports.class);
        DiagnosticData diagnostic = mock(DiagnosticData.class);
        SimpleReport simpleReport = mock(SimpleReport.class);
        CertificateWrapper certificate = mock(CertificateWrapper.class);
        when(certificate.getId()).thenReturn("C-example");
        when(certificate.getCertificateDN()).thenReturn("CN=Alice Martin");
        when(certificate.getCertificateIssuerDN()).thenReturn("CN=Example CA");
        when(certificate.getSerialNumber()).thenReturn("123456789");
        when(certificate.getNotBefore()).thenReturn(Date.from(Instant.parse("2025-01-01T00:00:00Z")));
        when(certificate.getNotAfter()).thenReturn(Date.from(Instant.parse("2027-01-01T00:00:00Z")));
        when(certificate.getPolicyIds()).thenReturn(List.of("1.2.3.4"));
        CertificateRevocationWrapper revocation = mock(CertificateRevocationWrapper.class);
        when(revocation.getId()).thenReturn("R-example");
        when(revocation.getStatus()).thenReturn(CertificateStatus.GOOD);
        when(certificate.getCertificateRevocationData()).thenReturn(List.of(revocation));
        TrustServiceWrapper trust = mock(TrustServiceWrapper.class);
        when(trust.getTspNames()).thenReturn(List.of("Example Trust Provider"));
        when(trust.getServiceNames()).thenReturn(List.of("Example Certificate Service"));
        when(trust.getCountryCode()).thenReturn("FR");
        when(trust.getServiceDigitalIdentifier()).thenReturn(certificate);
        when(trust.getStartDate()).thenReturn(Date.from(Instant.parse("2025-01-01T00:00:00Z")));
        when(trust.getStatus()).thenReturn("http://uri.etsi.org/TrstSvc/TrustedList/Svcstatus/granted");
        CertificateWrapper rootCertificate = mock(CertificateWrapper.class);
        when(rootCertificate.getId()).thenReturn("C-root-example");
        when(rootCertificate.getCertificateDN()).thenReturn("CN=Example Root CA");
        TrustServiceWrapper previousTrust = mock(TrustServiceWrapper.class);
        when(previousTrust.getTspNames()).thenReturn(List.of("Example Trust Provider"));
        when(previousTrust.getServiceNames()).thenReturn(List.of("Example Certificate Service"));
        when(previousTrust.getCountryCode()).thenReturn("FR");
        when(previousTrust.getServiceDigitalIdentifier()).thenReturn(rootCertificate);
        when(previousTrust.getStartDate()).thenReturn(Date.from(Instant.parse("2024-01-01T00:00:00Z")));
        when(previousTrust.getEndDate()).thenReturn(Date.from(Instant.parse("2025-01-01T00:00:00Z")));
        when(previousTrust.getStatus()).thenReturn("http://uri.etsi.org/TrstSvc/TrustedList/Svcstatus/granted");
        when(rootCertificate.getTrustServices()).thenReturn(List.of(previousTrust, trust));
        when(certificate.getTrustServices()).thenReturn(List.of(trust, trust));
        SignatureWrapper digitalSignature = mock(SignatureWrapper.class);
        when(digitalSignature.getSigningCertificate()).thenReturn(certificate);
        when(diagnostic.getSignatureById("S-example")).thenReturn(digitalSignature);
        when(diagnostic.getUsedCertificates()).thenReturn(List.of(certificate, rootCertificate));
        when(reports.getDiagnosticData()).thenReturn(diagnostic);
        when(reports.getSimpleReport()).thenReturn(simpleReport);
        when(simpleReport.getValidationTime()).thenReturn(Date.from(Instant.parse("2026-01-15T10:30:00Z")));
        when(reports.getXmlSimpleReport()).thenReturn("<simple>actual report</simple>");
        when(reports.getXmlDetailedReport()).thenReturn("<detailed>actual constraints</detailed>");
        when(reports.getXmlDiagnosticData()).thenReturn("<diagnostic/>");
        when(reports.getXmlValidationReport()).thenReturn("<etsi-validation-report/>");
        DocumentValidationResult result = new DocumentValidationResult();
        result.setReports(reports);
        SimpleSignatureProof proof = new SimpleSignatureProof();
        proof.setProofId("ef8841f5-4cb9-4f4f-9ecb-f6eb94c41190");
        proof.setIssuer("https://signature.example.org");
        proof.setProofVersion(3);
        proof.setDigestAlgorithm("SHA3-256");
        proof.setDigestScope("PDF_REVISION_WITHOUT_ESUP_AUDIT_INFO");
        proof.setDocumentDigest(DigestUtils.sha3_256Hex("covered revision"));
        proof.setRevisionLength(500L);
        proof.setCreatedAt(Date.from(Instant.parse("2026-01-15T10:00:01Z")));
        AuditStep digitalStep = new AuditStep();
        digitalStep.setSignId("S-example");
        digitalStep.setSignLevel("advanced");
        digitalStep.setAllScrolled(true);
        digitalStep.setTimeStampDate(Date.from(Instant.parse("2026-01-15T10:00:00Z")));
        digitalStep.setAuthenticationDetails(Map.of("registration", "cas"));
        AuditStep simpleStep = new AuditStep();
        simpleStep.setSignId(proof.getProofId());
        simpleStep.setSignLevel("simple");
        simpleStep.setAllScrolled(false);
        simpleStep.setTimeStampDate(proof.getCreatedAt());
        audit.setAuditSteps(List.of(digitalStep, simpleStep));
        SimpleSignatureValidationResult verified = new SimpleSignatureValidationResult();
        verified.setProof(proof);
        verified.setStatus(SimpleSignatureValidationStatus.VERIFIED);
        verified.setCalculatedDigest(proof.getDocumentDigest());
        result.setSimpleSignatures(List.of(verified));
        result.setSignatures(List.of(signature("ADVANCED", "SUCCESS", Indication.TOTAL_PASSED.name()),
                new ValidationSignatureViewDto("SIMPLE", proof.getProofId(), "Bob Durand", "bob@example.org", proof.getCreatedAt(),
                        "SUCCESS", "VERIFIED", proof.getIssuer(), null, null, null, null,
                        proof.getDigestAlgorithm(), proof.getDocumentDigest(), verified.getCalculatedDigest(),
                        proof.getRevisionLength(), List.of(), List.of())));
        when(validation.validate(eq(signed), isNull(), eq(audit), eq(false))).thenReturn(result);

        byte[] pdf = service.generatePdf(request, "Contrat de prestation — édition de contrôle.pdf", "application/pdf", signed);

        try (PDDocument exported = Loader.loadPDF(pdf)) {
            assertThat(exported.getNumberOfPages()).isGreaterThan(5);
            String text = new PDFTextStripper().getText(exported);
            assertThat(text).contains("Dossier de preuve", "NON SCELLÉ", "TOTAL-PASSED", "123456789", "SHA3-256", "192.0.2.1");
            assertThat(text).doesNotContain("??proofDossier", "validation.signature.detail");
            PDFTextStripper coverReader = new PDFTextStripper();
            coverReader.setEndPage(1);
            String cover = coverReader.getText(exported);
            assertThat(cover).contains("request-example", "03 · Signatures", "Alice Martin · Signature avancée",
                            "Bob Durand · Signature simple (calligraphique)", "Instance émettrice", "https://signature.example.org", "Date d’émission (UTC)")
                    .doesNotContain("octets", "Configuration :", "Avancée selon DSS", "Les contrôles techniques exécutés ont abouti");
            assertThat(cover.indexOf("Bob Durand")).isGreaterThan(cover.indexOf("Alice Martin"));
            assertThat(cover.substring(cover.indexOf("Alice Martin"), cover.indexOf("Bob Durand"))).contains("\n");
            PDFTextStripper bodyReader = new PDFTextStripper();
            bodyReader.setStartPage(2);
            String body = bodyReader.getText(exported);
            assertThat(body).contains("https://signature.example.org", proof.getDigestScope(), "Référence de l’événement enregistré")
                    .doesNotContain("Référence d’opération enregistrée : event-", "Nature juridique de l’acte",
                            "Niveau de signature visé", "Preuve du consentement explicite", "Rôle ou qualité du signataire");
            assertThat(body.replaceAll("\\s+", " ")).contains("Type de signature", "Défilement du document jusqu’au bout",
                    "Oui — défilement complet enregistré", "Non — défilement complet non constaté",
                    "Formats de signature constatés", "Non révoqué selon la réponse OCSP/CRL");
            assertThat(body.replaceAll("\\s+", "")).contains(proof.getDocumentDigest(),
                    "https://signature.example.org/public/api/simple-signatures/" + proof.getProofId());
            assertThat(body.substring(body.indexOf("02 Document signé"), body.indexOf("03 Signatures")))
                    .contains("PAdES_BASELINE_LT", "Simple");
            int previous = -1;
            for (String section : List.of("Identification du dossier", "Document signé", "Signatures", "Chaînes de certificats", "Horodatage",
                    "Piste d’audit", "Services de confiance", "Résultat de validation", "Conservation et revalidation", "Scellement du dossier")) {
                int position = body.indexOf(section);
                assertThat(position).isGreaterThan(previous);
                previous = position;
            }
            Map<String, PDComplexFileSpecification> annexes = exported.getDocumentCatalog().getNames().getEmbeddedFiles().getNames();
            assertThat(annexes.get("document/Contrat de prestation — édition de contrôle.pdf").getEmbeddedFileUnicode().toByteArray()).isEqualTo(signed);
            assertThat(annexes.get("original/original.pdf").getEmbeddedFileUnicode().toByteArray()).isEqualTo(original);
            assertThat(new String(annexes.get("dss/etsi-validation-report.xml").getEmbeddedFile().toByteArray(), StandardCharsets.UTF_8))
                    .isEqualTo("<etsi-validation-report/>");
            ProofDossierDto data = new ObjectMapper().readValue(annexes.get("audit/dossier.json").getEmbeddedFile().toByteArray(), ProofDossierDto.class);
            assertThat(data.getEvidence()).allSatisfy(evidence -> assertThat(evidence.getSha3_256())
                    .isEqualTo(DigestUtils.sha3_256Hex(annexes.get(evidence.getName()).getEmbeddedFileUnicode().toByteArray())));
            assertThat(data.getGeneratedAt()).endsWith("Z");
            assertThat(data.getSections().get(0).getBlocks().get(0).getFields())
                    .filteredOn(field -> "issuingInstance".equals(field.getKey())).singleElement()
                    .satisfies(field -> assertThat(field.getValue()).isEqualTo("https://signature.example.org"));
            assertThat(data.getSections()).hasSize(10);
            assertThat(data.getSections().get(1).getBlocks().get(0).getFields())
                    .filteredOn(field -> "signatureFormats".equals(field.getKey())).singleElement()
                    .satisfies(field -> assertThat(field.getValue()).isEqualTo(List.of("PAdES_BASELINE_LT", "ESUP_SIMPLE")));
            assertThat(data.getSections().get(2).getBlocks().get(0).getFields())
                    .filteredOn(field -> "serialNumber".equals(field.getKey())).singleElement()
                    .satisfies(field -> assertThat(field.getValue()).isEqualTo("123456789"));
            assertThat(data.getSections().get(3).getBlocks().get(0).getFields())
                    .extracting(ProofDossierDto.Field::getKey).containsExactly("certificateLocation");
            assertThat(data.getSections().get(6).getBlocks()).hasSize(1);
            assertThat(data.getSections().get(6).getBlocks().get(0).getFields())
                    .filteredOn(field -> "serviceCertificates".equals(field.getKey())).singleElement()
                    .satisfies(field -> assertThat(field.getValue()).isEqualTo(List.of("C-example", "C-root-example")));
            if (System.getProperty("proofDossier.preview") != null) {
                Files.write(Path.of(System.getProperty("proofDossier.preview")), pdf);
            }
        }
        verify(validation).validate(eq(signed), isNull(), eq(audit), eq(false));
    }

    @Test
    void leavesMissingEvidenceEmptyAndDoesNotAssignEtsiResultsToAnAuditOnlyProof() throws Exception {
        DocumentValidationResult result = new DocumentValidationResult();
        result.setSignatures(List.of(signature("SIMPLE", "WARNING", "AUDIT_ONLY")));
        ProofDossierDto dossier = service.build(request(null), null, List.of(), result, "test.txt", "text/plain", new byte[]{1}, null);
        assertThat(dossier.getValidationStatus()).isEqualTo("UNAVAILABLE");
        assertThat(dossier.getReservations()).contains("proofDossier.reservation.original", "proofDossier.reservation.validation");
        assertThat(dossier.getSections().get(7).getBlocks().get(0).getFields())
                .filteredOn(field -> "mainIndication".equals(field.getKey())).singleElement()
                .satisfies(field -> assertThat(field.getValue()).isNull());
        String text;
        try (PDDocument pdf = Loader.loadPDF(service.render(dossier))) {
            text = new PDFTextStripper().getText(pdf);
        }
        assertThat(text).contains("DONNÉE NON DISPONIBLE").doesNotContain("TOTAL-PASSED", "??validation", "validation.signature.detail");
    }

    @Test
    void groupsAServiceAcrossDifferentCertificatesAndStatusPeriods() throws Exception {
        CertificateWrapper first = mock(CertificateWrapper.class);
        CertificateWrapper second = mock(CertificateWrapper.class);
        when(first.getId()).thenReturn("C-first");
        when(second.getId()).thenReturn("C-second");
        TrustServiceWrapper service = mock(TrustServiceWrapper.class);
        TrustServiceWrapper duplicate = mock(TrustServiceWrapper.class);
        TrustServiceWrapper laterPeriod = mock(TrustServiceWrapper.class);
        for (TrustServiceWrapper trust : List.of(service, duplicate, laterPeriod)) {
            when(trust.getTspNames()).thenReturn(List.of("Example Trust Provider"));
            when(trust.getServiceNames()).thenReturn(List.of("Example Certificate Service"));
            when(trust.getServiceDigitalIdentifier()).thenReturn(first);
            when(trust.getCountryCode()).thenReturn("FR");
        }
        Date initialStart = Date.from(Instant.parse("2024-01-01T00:00:00Z"));
        when(service.getStartDate()).thenReturn(initialStart);
        when(duplicate.getStartDate()).thenReturn(initialStart);
        when(laterPeriod.getStartDate()).thenReturn(Date.from(Instant.parse("2025-01-01T00:00:00Z")));
        when(duplicate.getServiceDigitalIdentifier()).thenReturn(second);
        when(laterPeriod.getServiceDigitalIdentifier()).thenReturn(second);
        when(service.getStatus()).thenReturn("granted");
        when(duplicate.getStatus()).thenReturn("granted");
        when(laterPeriod.getStatus()).thenReturn("withdrawn");
        when(first.getTrustServices()).thenReturn(List.of(service, duplicate, laterPeriod));
        when(second.getTrustServices()).thenReturn(List.of(duplicate));
        DiagnosticData diagnostic = mock(DiagnosticData.class);
        when(diagnostic.getUsedCertificates()).thenReturn(List.of(first, second));
        Reports reports = mock(Reports.class);
        when(reports.getDiagnosticData()).thenReturn(diagnostic);
        DocumentValidationResult result = new DocumentValidationResult();
        result.setReports(reports);
        ProofDossierDto dossier = this.service.build(request(null), null, List.of(), result,
                "test.pdf", "application/pdf", new byte[]{1}, null);
        List<ProofDossierDto.Block> services = dossier.getSections().get(6).getBlocks();
        assertThat(services).hasSize(1);
        assertThat(services.get(0).getFields()).filteredOn(field -> "relatedCertificates".equals(field.getKey()))
                .singleElement().satisfies(field -> assertThat(field.getValue()).isEqualTo(List.of("C-first", "C-second")));
        assertThat(services.get(0).getFields()).filteredOn(field -> "serviceCertificates".equals(field.getKey()))
                .singleElement().satisfies(field -> assertThat(field.getValue()).isEqualTo(List.of("C-first", "C-second")));
        Map<String, String> initialPeriod = new LinkedHashMap<>();
        initialPeriod.put("status", "granted");
        initialPeriod.put("start", "2024-01-01T00:00:00Z");
        initialPeriod.put("end", null);
        Map<String, String> nextPeriod = new LinkedHashMap<>(initialPeriod);
        nextPeriod.put("status", "withdrawn");
        nextPeriod.put("start", "2025-01-01T00:00:00Z");
        assertThat(services.get(0).getFields()).filteredOn(field -> "servicePeriods".equals(field.getKey()))
                .singleElement().satisfies(field -> assertThat(field.getValue()).isEqualTo(List.of(initialPeriod, nextPeriod)));
    }

    @Test
    void doesNotPresentAConfiguredLevelAsAValidatedQualification() throws Exception {
        AuditStep step = new AuditStep();
        step.setSignId("S-example");
        step.setSignLevel("qualified");
        AuditTrail audit = new AuditTrail();
        audit.setAuditSteps(List.of(step));
        DocumentValidationResult result = new DocumentValidationResult();
        result.setSignatures(List.of(signature("ADVANCED", "WARNING", "AUDIT_ONLY")));
        ProofDossierDto dossier = service.build(request(null), audit, List.of(), result,
                "test.pdf", "application/pdf", new byte[]{1}, null);
        assertThat(dossier.getSections().get(2).getBlocks().get(0).getFields())
                .filteredOn(field -> "signatureType".equals(field.getKey())).singleElement()
                .satisfies(field -> assertThat(field.getValue()).isEqualTo("proofDossier.signature.advancedUnqualified"));
        assertThat(dossier.getSections().get(2).getBlocks().get(0).getFields())
                .filteredOn(field -> "recordedLevel".equals(field.getKey())).singleElement()
                .satisfies(field -> assertThat(field.getValue()).isEqualTo("qualified"));
        try (PDDocument pdf = Loader.loadPDF(service.render(dossier))) {
            PDFTextStripper reader = new PDFTextStripper();
            reader.setEndPage(1);
            assertThat(reader.getText(pdf).replaceAll("\\s+", " "))
                    .contains("Alice Martin · Signature avancée (Qualification non établie par DSS)")
                    .doesNotContain("Configuration :", "Signature qualifiée");
        }
    }

    @Test
    void showsAQualifiedSignatureWhenDssReportsAQualifiedSignature() throws Exception {
        DocumentValidationResult result = new DocumentValidationResult();
        result.setSignatures(List.of(new ValidationSignatureViewDto("ADVANCED", "S-qualified", "Claire Petit", null,
                Date.from(Instant.parse("2026-01-15T10:00:00Z")), "SUCCESS", "TOTAL_PASSED", null,
                "PAdES_BASELINE_LTA", "QESIG", "TOTAL_PASSED", null, null, null, null, null, List.of(), List.of())));
        ProofDossierDto dossier = service.build(request(null), null, List.of(), result,
                "test.pdf", "application/pdf", new byte[]{1}, null);
        try (PDDocument pdf = Loader.loadPDF(service.render(dossier))) {
            PDFTextStripper reader = new PDFTextStripper();
            reader.setEndPage(1);
            assertThat(reader.getText(pdf)).contains("Claire Petit · Signature qualifiée")
                    .doesNotContain("Configuration :", "Qualification non établie par DSS");
        }
    }

    @Test
    void reportsAMismatchWithTheRecordedClosingDigest() throws Exception {
        AuditTrail audit = new AuditTrail();
        audit.setDocumentCheckSum("different-digest");
        ProofDossierDto dossier = service.build(request(null), audit, List.of(), new DocumentValidationResult(),
                "test.pdf", "application/pdf", new byte[]{1}, null);
        assertThat(dossier.getValidationStatus()).isEqualTo("FAILED");
        assertThat(dossier.getReservations()).contains("proofDossier.reservation.digestMismatch");
    }

    @Test
    void buildsZipAndEmbeddedPdfFromOneEvidenceSnapshotAndOneValidation() throws Exception {
        SignRequest request = request(null);
        byte[] signed = "signed document".getBytes(StandardCharsets.UTF_8);
        when(validation.validate(eq(signed), isNull(), isNull(), eq(false))).thenReturn(new DocumentValidationResult());
        byte[] zipBytes = service.generateZip(request, "../signed.xml", "application/xml", signed);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) entries.put(entry.getName(), zip.readAllBytes());
        }
        assertThat(entries.keySet()).allSatisfy(name -> assertThat(name).doesNotContain("../", "\\"));
        assertThat(entries.get("document/.._signed.xml")).isEqualTo(signed);
        try (PDDocument pdf = Loader.loadPDF(entries.get("audit/dossier-de-preuve.pdf"))) {
            Map<String, PDComplexFileSpecification> embedded = pdf.getDocumentCatalog().getNames().getEmbeddedFiles().getNames();
            assertThat(embedded.get("audit/dossier.json").getEmbeddedFileUnicode().toByteArray()).isEqualTo(entries.get("audit/dossier.json"));
            assertThat(embedded.get("document/.._signed.xml").getEmbeddedFileUnicode().toByteArray()).isEqualTo(signed);
        }
        com.fasterxml.jackson.databind.JsonNode manifest = new ObjectMapper().readTree(entries.get("audit/manifest.json"));
        assertThat(manifest.path("version").asInt()).isEqualTo(2);
        assertThat(manifest.path("request").path("requestToken").asText()).isEqualTo(request.getToken());
        for (com.fasterxml.jackson.databind.JsonNode entry : manifest.path("entries")) {
            assertThat(entry.path("sha3_256").asText()).isEqualTo(DigestUtils.sha3_256Hex(entries.get(entry.path("path").asText())));
        }
        verify(validation, times(1)).validate(eq(signed), isNull(), isNull(), eq(false));
        verify(audits, times(1)).getAuditTrailByToken(request.getToken());
        verify(logs, times(1)).getFullBySignRequest(request.getId());
    }

    private static SignRequest request(byte[] original) throws Exception {
        SignRequest request = new SignRequest();
        request.setId(42L);
        request.setToken("request-example");
        if (original != null) {
            Document document = mock(Document.class);
            when(document.getFileName()).thenReturn("original.pdf");
            when(document.getInputStream()).thenAnswer(invocation -> new ByteArrayInputStream(original));
            request.setOriginalDocuments(List.of(document));
        }
        return request;
    }

    private static ValidationSignatureViewDto signature(String type, String status, String detail) {
        return new ValidationSignatureViewDto(type, "S-example", "Alice Martin", "alice@example.org",
                Date.from(Instant.parse("2026-01-15T10:00:00Z")), status, detail, null,
                "ADVANCED".equals(type) ? "PAdES_BASELINE_LT" : null,
                "ADVANCED".equals(type) && "SUCCESS".equals(status) ? "ADESIG" : null,
                "ADVANCED".equals(type) ? detail : null, null, null, null, null, null, List.of(), List.of());
    }

    private static SpringTemplateEngine engine() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messages);
        return engine;
    }
}
