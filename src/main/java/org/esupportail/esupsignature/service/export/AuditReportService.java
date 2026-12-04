package org.esupportail.esupsignature.service.export;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import eu.europa.esig.dss.diagnostic.CertificateWrapper;
import eu.europa.esig.dss.diagnostic.CertificateRevocationWrapper;
import eu.europa.esig.dss.diagnostic.DiagnosticData;
import eu.europa.esig.dss.diagnostic.SignatureWrapper;
import eu.europa.esig.dss.diagnostic.TimestampWrapper;
import eu.europa.esig.dss.diagnostic.TrustServiceWrapper;
import eu.europa.esig.dss.diagnostic.jaxb.XmlDigestMatcher;
import eu.europa.esig.dss.validation.reports.Reports;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary;
import org.apache.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile;
import org.esupportail.esupsignature.service.validation.DocumentValidationService;
import org.esupportail.esupsignature.service.validation.SimpleSignatureValidationService;
import org.esupportail.esupsignature.dto.validation.DocumentValidationResult;
import org.esupportail.esupsignature.dto.audit.ProofDossierDto;
import org.esupportail.esupsignature.dto.audit.ProofDossierDto.Block;
import org.esupportail.esupsignature.dto.audit.ProofDossierDto.Field;
import org.esupportail.esupsignature.dto.audit.ProofDossierDto.Section;
import org.esupportail.esupsignature.dto.audit.SignatureEvidenceViewDto;
import org.esupportail.esupsignature.dto.validation.ValidationSignatureViewDto;
import org.esupportail.esupsignature.dto.mapper.SignatureEvidenceViewMapper;
import org.esupportail.esupsignature.entity.AuditTrail;
import org.esupportail.esupsignature.entity.AuditStep;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationResult;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.Log;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.service.AuditTrailService;
import org.esupportail.esupsignature.service.LogService;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Service
public class AuditReportService {

    private static final Logger logger = LoggerFactory.getLogger(AuditReportService.class);
    private final AuditTrailService auditTrailService;
    private final LogService logService;
    private final DocumentValidationService documentValidationService;
    private final TemplateEngine templateEngine;
    private final ObjectMapper objectMapper;
    private final GlobalProperties globalProperties;

    public AuditReportService(AuditTrailService auditTrailService, LogService logService,
                                  DocumentValidationService documentValidationService,
                                  TemplateEngine templateEngine, ObjectMapper objectMapper, GlobalProperties globalProperties) {
        this.auditTrailService = auditTrailService;
        this.logService = logService;
        this.documentValidationService = documentValidationService;
        this.templateEngine = templateEngine;
        this.objectMapper = objectMapper;
        this.globalProperties = globalProperties;
    }

    @Transactional(readOnly = true)
    public byte[] generatePdf(SignRequest signRequest, String fileName, String mediaType, byte[] document) throws IOException {
        return export(signRequest, fileName, mediaType, document, false);
    }

    @Transactional(readOnly = true)
    public byte[] generateZip(SignRequest signRequest, String fileName, String mediaType, byte[] document) throws IOException {
        return export(signRequest, fileName, mediaType, document, true);
    }

    private byte[] export(SignRequest signRequest, String fileName, String mediaType, byte[] document, boolean archive) throws IOException {
        AuditTrail audit = auditTrailService.getAuditTrailByToken(signRequest.getToken());
        List<Log> logs = logService.getFullBySignRequest(signRequest.getId()).stream()
                .sorted(Comparator.comparing(AuditReportService::eventDate, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Log::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        DocumentValidationResult validation = documentValidationService.validate(document, null, audit, false);
        Map<String, byte[]> annexes = new LinkedHashMap<>();
        annexes.put("document/" + safeName(fileName), document);
        String originalDigest = addOriginal(signRequest, annexes);
        int index = 1;
        for (Document attachment : signRequest.getAttachments()) {
            try (InputStream input = attachment.getInputStream()) {
                annexes.put("attachments/" + index++ + "-" + safeName(attachment.getFileName()), input.readAllBytes());
            }
        }
        Reports reports = validation.getReports();
        if (reports != null) {
            addXml(annexes, "dss/simple-report.xml", reports.getXmlSimpleReport());
            addXml(annexes, "dss/detailed-report.xml", reports.getXmlDetailedReport());
            addXml(annexes, "dss/diagnostic-data.xml", reports.getXmlDiagnosticData());
            addXml(annexes, "dss/etsi-validation-report.xml", reports.getXmlValidationReport());
            if (reports.getDiagnosticData() != null) {
                for (CertificateWrapper certificate : reports.getDiagnosticData().getUsedCertificates()) {
                    addBinary(annexes, "certificates/" + safeName(certificate.getId()) + ".cer", certificate.getBinaries());
                }
                for (TimestampWrapper timestamp : reports.getDiagnosticData().getTimestampList()) {
                    addBinary(annexes, "timestamps/" + safeName(timestamp.getId()) + ".tst", timestamp.getBinaries());
                }
                reports.getDiagnosticData().getAllRevocationData().forEach(revocation ->
                        addBinary(annexes, "revocation/" + safeName(revocation.getId()) + ".der", revocation.getBinaries()));
            }
        }
        try (InputStream input = new ClassPathResource("export/proof-dossier.schema.json").getInputStream()) {
            annexes.put("audit/schema.json", input.readAllBytes());
        }
        ProofDossierDto dossier = build(signRequest, audit, logs, validation, fileName, mediaType, document, originalDigest);
        dossier.setEvidence(annexes.entrySet().stream().map(entry -> new ProofDossierDto.Evidence(
                entry.getKey(), contentType(entry.getKey()), entry.getValue().length,
                DigestUtils.sha3_256Hex(entry.getValue()))).toList());
        annexes.put("audit/dossier.json", objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(dossier));
        byte[] pdf = embed(render(dossier), annexes);
        if (!archive) return pdf;
        annexes.put("audit/dossier-de-preuve.pdf", pdf);
        return zip(signRequest, audit, fileName, SignatureEvidenceViewMapper.map(audit, logs), annexes);
    }


    private byte[] zip(SignRequest signRequest, AuditTrail audit, String fileName,
                       List<SignatureEvidenceViewDto> recorded, Map<String, byte[]> annexes) throws IOException {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("requestToken", signRequest.getToken());
        metadata.put("evidenceVersion", audit != null ? audit.getEvidenceVersion() : null);
        metadata.put("documentName", fileName);
        metadata.put("expectedDocumentDigest", audit != null ? audit.getDocumentCheckSum() : null);
        metadata.put("signatures", recorded);
        List<Map<String, Object>> entries = new ArrayList<>();
        for (Map.Entry<String, byte[]> entry : annexes.entrySet()) {
            entries.add(Map.of("path", entry.getKey(), "size", entry.getValue().length,
                    "sha3_256", DigestUtils.sha3_256Hex(entry.getValue())));
        }
        annexes.put("audit/manifest.json", objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(
                Map.of("version", 2, "request", metadata, "entries", entries)));
        try (ByteArrayOutputStream output = new ByteArrayOutputStream(); ZipOutputStream zip = new ZipOutputStream(output)) {
            for (Map.Entry<String, byte[]> entry : annexes.entrySet()) {
                ZipEntry zipEntry = new ZipEntry(entry.getKey());
                zipEntry.setTime(0L);
                zip.putNextEntry(zipEntry);
                zip.write(entry.getValue());
                zip.closeEntry();
            }
            zip.finish();
            return output.toByteArray();
        }
    }

    ProofDossierDto build(SignRequest signRequest, AuditTrail audit, List<Log> logs, DocumentValidationResult validation,
                           String fileName, String mediaType, byte[] bytes, String originalDigest) {
        List<ValidationSignatureViewDto> signatures = validation.getSignatures();
        Reports reports = validation.getReports();
        DiagnosticData diagnostic;
        if (reports != null) {
            diagnostic = reports.getDiagnosticData();
        } else {
            diagnostic = null;
        }
        ProofDossierDto dossier = new ProofDossierDto(signRequest.getToken(), Instant.now().truncatedTo(ChronoUnit.MILLIS).toString(),
                fileName, bytes.length, signatures.size(), logs.size(), status(validation),
                new ArrayList<>(), new ArrayList<>(), List.of());
        List<String> reservations = dossier.getReservations();
        reservations.add("proofDossier.reservation.unsealed");
        reservations.add("proofDossier.reservation.retention");
        if (!validation.isValidationAvailable()) reservations.add("proofDossier.reservation.validation");
        if (originalDigest == null) reservations.add("proofDossier.reservation.original");
        if (audit == null || audit.isLegacy()) reservations.add("proofDossier.reservation.legacy");

        Section identification = section(dossier, 1);
        block(identification, null, field("proofDossier.field.dossierId", dossier.getId(), "system", "mandatory"),
                field("proofDossier.field.requestId", string(signRequest.getId()), "system", "mandatory"),
                field("proofDossier.field.templateVersion", "1.2.0", "system", "mandatory"),
                field("proofDossier.field.generatedAt", dossier.getGeneratedAt(), "system", "mandatory"),
                field("proofDossier.field.issuingInstance", globalProperties.getRootUrl(), "system", "mandatory"),
                field("proofDossier.field.timeZone", "UTC", "system", "mandatory"));

        Section document = section(dossier, 2);
        Field documentFormats = field("proofDossier.field.signatureFormats", null, "validation", "conditional");
        List<String> formats = new ArrayList<>();
        String finalDigest = DigestUtils.sha3_256Hex(bytes);
        block(document, null, field("proofDossier.field.documentName", fileName, "system", "mandatory"),
                field("proofDossier.field.documentId", audit != null ? audit.getDocumentId() : null, "audit", "mandatory"),
                field("proofDossier.field.size", string(bytes.length), "system", "mandatory"),
                field("proofDossier.field.mediaType", mediaType, "system", "mandatory"),
                field("proofDossier.field.digestAlgorithm", "SHA3-256", "system", "mandatory"),
                field("proofDossier.field.beforeDigest", originalDigest, "system", "mandatory"),
                field("proofDossier.field.afterDigest", finalDigest, "system", "mandatory"),
                field("proofDossier.field.digestScope", "proofDossier.value.wholeFile", "system", "mandatory"),
                field("proofDossier.field.recordedDigest", audit != null ? audit.getDocumentCheckSum() : null, "audit", "optional"),
                documentFormats);
        if (audit != null && audit.getDocumentCheckSum() != null && !audit.getDocumentCheckSum().equalsIgnoreCase(finalDigest)) {
            reservations.add("proofDossier.reservation.digestMismatch");
            dossier.setValidationStatus("FAILED");
        }

        Section signers = section(dossier, 3);
        List<String> signingCertificateIds = new ArrayList<>();
        for (ValidationSignatureViewDto signature : signatures) {
            AuditStep step;
            if (audit != null) {
                step = audit.getAuditSteps().stream()
                        .filter(candidate -> signature.getIdentifier() != null && (signature.getIdentifier().equals(candidate.getSignId())
                                || signature.getIdentifier().equals(candidate.getEventId())))
                        .findFirst().orElse(null);
            } else {
                step = null;
            }
            String signatureSource = "AUDIT_ONLY".equals(signature.getStatusDetail()) ? "audit" : "validation";
            String format = signature.getFormat() != null && !signature.getFormat().isBlank() ? signature.getFormat()
                    : step != null && step.getSignatureFormat() != null && !step.getSignatureFormat().isBlank() ? step.getSignatureFormat()
                    : "SIMPLE".equals(signature.getType()) ? "ESUP_SIMPLE" : null;
            if (format != null && !formats.contains(format)) formats.add(format);
            List<Field> fields = new ArrayList<>(List.of(
                    field("proofDossier.field.identity", signature.getSigner(), step != null ? "audit" : "validation", "mandatory"),
                    field("proofDossier.field.login", step != null ? step.getLogin() : null, "audit", "optional"),
                    field("proofDossier.field.email", signature.getEmail(), step != null ? "audit" : "validation", "optional"),
                    field("proofDossier.field.signatureType", signatureLabel(signature), signatureSource, "mandatory"),
                    field("proofDossier.field.signatureFormat", format, signatureSource, "conditional"),
                    field("proofDossier.field.qualification", signature.getQualification(), signatureSource, "conditional"),
                    field("proofDossier.field.authentication", step != null && step.getAuthenticationDetails() != null && !step.getAuthenticationDetails().isEmpty()
                            ? step.getPettyPrintAuthenticationDetails() : null, "audit", "optional"),
                    field("proofDossier.field.recordedLevel", step != null ? step.getSignLevel() : null, "audit", "optional"),
                    field("proofDossier.field.recordedAt", step != null ? date(step.getTimeStampDate()) : null, "audit", "optional"),
                    field("proofDossier.field.signatureDate", date(signature.getDate()), "SIMPLE".equals(signature.getType()) && step != null ? "audit" : signatureSource, "mandatory"),
                    field("proofDossier.field.allScrolled", step != null && step.getAllScrolled() != null
                            ? (step.getAllScrolled() ? "proofDossier.scrolled.true" : "proofDossier.scrolled.false") : null, "audit", "optional")));
            if ("SIMPLE".equals(signature.getType())) {
                SimpleSignatureValidationResult simple = validation.getSimpleSignatures().stream()
                        .filter(candidate -> candidate.getProof() != null
                                && signature.getIdentifier() != null && signature.getIdentifier().equals(candidate.getProof().getProofId()))
                        .findFirst().orElse(null);
                SimpleSignatureProof proof = simple != null ? simple.getProof() : null;
                String source = signatureSource;
                fields.addAll(List.of(
                        field("proofDossier.field.proofIssuer", signature.getIssuer(), source, "mandatory"),
                        field("proofDossier.field.proofUrl", string(SimpleSignatureValidationService.verificationUri(signature.getIssuer(), signature.getIdentifier())), "system", "conditional"),
                        field("proofDossier.field.proofVersion", proof != null ? string(proof.getProofVersion()) : (step != null ? string(step.getProofVersion()) : null), source, "optional"),
                        field("proofDossier.field.proofCreatedAt", proof != null ? date(proof.getCreatedAt()) : null, source, "conditional"),
                        field("proofDossier.field.digestAlgorithm", signature.getDigestAlgorithm(), source, "mandatory"),
                        field("proofDossier.field.proofDigest", signature.getDocumentDigest(), source, "mandatory"),
                        field("proofDossier.field.proofScope", proof != null ? proof.getDigestScope() : (step != null ? step.getDigestScope() : null), source, "mandatory"),
                        field("proofDossier.field.revisionLength", string(signature.getRevisionLength()), source, "conditional")));
            } else if (diagnostic != null) {
                SignatureWrapper diagnosticSignature = diagnostic.getSignatureById(signature.getIdentifier());
                CertificateWrapper certificate;
                if (diagnosticSignature != null) {
                    certificate = diagnosticSignature.getSigningCertificate();
                } else {
                    certificate = null;
                }
                if (certificate == null && step != null && step.getSignCertificat() != null) {
                    certificate = diagnostic.getUsedCertificates().stream()
                            .filter(candidate -> step.getSignCertificat().equals(candidate.getId())).findFirst().orElse(null);
                }
                if (certificate != null) {
                    signingCertificateIds.add(certificate.getId());
                    fields.addAll(certificateFields(certificate));
                } else {
                    fields.add(field("proofDossier.field.certificateRef", step != null ? step.getSignCertificat() : null, "audit", "conditional"));
                }
            } else if (step != null) {
                fields.add(field("proofDossier.field.certificateRef", step.getSignCertificat(), "audit", "conditional"));
            }
            signers.getBlocks().add(new Block(signature.getIdentifier(), fields));
        }
        if (!formats.isEmpty()) {
            documentFormats.setValue(List.copyOf(formats));
            documentFormats.setStatus("available");
        }
        if (signers.getBlocks().isEmpty()) block(signers, null, field("proofDossier.field.identity", null, "audit", "mandatory"));

        Section certificates = section(dossier, 4);
        if (diagnostic != null) for (CertificateWrapper certificate : diagnostic.getUsedCertificates()) {
            if (signingCertificateIds.contains(certificate.getId())) {
                block(certificates, certificate.getId(), field("proofDossier.field.certificateLocation", "proofDossier.value.certificateInSignature", "validation", "conditional"));
            } else {
                certificates.getBlocks().add(new Block(certificate.getId(), certificateFields(certificate)));
            }
        }
        if (certificates.getBlocks().isEmpty()) block(certificates, null, field("proofDossier.field.certificate", "proofDossier.value.noCertificate", "validation", "conditional"));

        Section timestamps = section(dossier, 5);
        if (diagnostic != null) for (TimestampWrapper timestamp : diagnostic.getTimestampList()) {
            block(timestamps, timestamp.getId(), field("proofDossier.field.timestampScope", string(timestamp.getType()), "validation", "conditional"),
                    field("proofDossier.field.timestampDate", date(timestamp.getProductionTime()), "validation", "conditional"),
                    field("proofDossier.field.timestampImprint", timestampImprint(timestamp), "validation", "conditional"),
                    field("proofDossier.field.authority", reports.getSimpleReport() != null ? reports.getSimpleReport().getProducedBy(timestamp.getId()) : null, "validation", "conditional"),
                    field("proofDossier.field.timestampCertificate", diagnostic.getTimestampSigningCertificateId(timestamp.getId()), "validation", "conditional"),
                    field("proofDossier.field.timestampQualification", reports.getSimpleReport() != null ? string(reports.getSimpleReport().getTimestampQualification(timestamp.getId())) : null, "validation", "conditional"),
                    field("proofDossier.field.timestampValidation", reports.getSimpleReport() != null ? indication(reports.getSimpleReport().getIndication(timestamp.getId())) : null, "validation", "conditional"));
        }
        if (timestamps.getBlocks().isEmpty()) block(timestamps, null, field("proofDossier.field.timestamp", "proofDossier.value.noTimestamp", "validation", "conditional"));

        Section chronology = section(dossier, 6);
        for (Log log : logs) {
            block(chronology, log.getEventId(), field("proofDossier.field.eventDate", date(eventDate(log)), "audit", "mandatory"),
                    field("proofDossier.field.event", log.getActionMessageKey() != null ? log.getActionMessageKey() : log.getAction(), "audit", "mandatory"),
                    field("proofDossier.field.actor", log.getEppn(), "audit", "mandatory"), field("proofDossier.field.principal", log.getEppnFor(), "audit", "conditional"),
                    field("proofDossier.field.outcome", log.getOutcome() != null ? log.getOutcome() : log.getFinalStatus(), "audit", "mandatory"),
                    field("proofDossier.field.ip", log.getIp(), "audit", "optional"), field("proofDossier.field.correlation", log.getOperationId(), "audit", "optional"),
                    field("proofDossier.field.recordedAt", date(log.getRecordedAt()), "audit", "optional"),
                    field("proofDossier.field.comment", log.getComment(), "declared", "optional"));
        }
        if (logs.isEmpty()) block(chronology, null, field("proofDossier.field.event", null, "audit", "mandatory"));

        Section providers = section(dossier, 7);
        Map<List<Object>, Block> services = new LinkedHashMap<>();
        if (diagnostic != null) for (CertificateWrapper certificate : diagnostic.getUsedCertificates()) {
            for (TrustServiceWrapper trust : certificate.getTrustServices()) {
                String serviceCertificateId = trust.getServiceDigitalIdentifier() != null ? trust.getServiceDigitalIdentifier().getId() : null;
                List<Field> fields = List.of(field("proofDossier.field.provider", names(trust.getTspNames()), "validation", "conditional"),
                        field("proofDossier.field.service", names(trust.getServiceNames()), "validation", "conditional"),
                        field("proofDossier.field.serviceCountry", trust.getCountryCode(), "validation", "conditional"),
                        field("proofDossier.field.serviceType", trust.getType(), "validation", "conditional"),
                        field("proofDossier.field.trustedList", trust.getTrustedList() != null ? trust.getTrustedList().getUrl() : null, "validation", "conditional"),
                        field("proofDossier.field.trustData", "dss/diagnostic-data.xml", "validation", "conditional"));
                // A service is independent of the certificates and status periods referring to it.
                List<Object> key = fields.stream().map(Field::getValue).toList();
                Block service = services.get(key);
                if (service == null) {
                    service = new Block(null, new ArrayList<>(fields));
                    services.put(key, service);
                }
                appendValue(service, "proofDossier.field.serviceCertificates", serviceCertificateId);
                appendValue(service, "proofDossier.field.relatedCertificates", certificate.getId());
                if (trust.getStatus() != null || trust.getStartDate() != null || trust.getEndDate() != null) {
                    Map<String, String> period = new LinkedHashMap<>();
                    period.put("status", trust.getStatus());
                    period.put("start", date(trust.getStartDate()));
                    period.put("end", date(trust.getEndDate()));
                    appendValue(service, "proofDossier.field.servicePeriods", period);
                }
            }
        }
        providers.getBlocks().addAll(services.values());
        if (providers.getBlocks().isEmpty()) block(providers, null, field("proofDossier.field.provider", "proofDossier.value.noProvider", "validation", "conditional"));

        Section results = section(dossier, 8);
        for (ValidationSignatureViewDto signature : signatures) {
            block(results, signature.getIdentifier(), field("proofDossier.field.identity", signature.getSigner(), "validation", "mandatory"),
                    field("proofDossier.field.signatureFormat", signature.getFormat(), "validation", "conditional"),
                    field("proofDossier.field.qualification", signature.getQualification(), "validation", "conditional"),
                    field("proofDossier.field.mainIndication", indication(signature.getIndication()), "validation", "conditional"),
                    field("proofDossier.field.subIndication", signature.getSubIndication(), "validation", "conditional"),
                    field("proofDossier.field.simpleResult", "SIMPLE".equals(signature.getType()) ? simpleResult(signature.getStatusDetail()) : null, "validation", "conditional"),
                    field("proofDossier.field.calculatedDigest", signature.getCalculatedDigest(), "validation", "conditional"),
                    field("proofDossier.field.evaluatedAt", date(signature.getDate()), "validation", "conditional"),
                    field("proofDossier.field.validationAt", reports != null && reports.getSimpleReport() != null ? date(reports.getSimpleReport().getValidationTime()) : null, "validation", "conditional"),
                    field("proofDossier.field.errors", join(signature.getErrors()), "validation", "optional"),
                    field("proofDossier.field.warnings", join(signature.getWarnings()), "validation", "optional"),
                    field("proofDossier.field.constraints", reports != null ? "dss/detailed-report.xml" : null, "validation", "conditional"));
        }
        if (results.getBlocks().isEmpty()) block(results, null, field("proofDossier.field.mainIndication", null, "validation", "conditional"));

        Section preservation = section(dossier, 9);
        block(preservation, null, field("proofDossier.field.profile", join(signatures.stream().map(ValidationSignatureViewDto::getFormat).toList()), "validation", "conditional"),
                field("proofDossier.field.verification", "proofDossier.value.verification", "system", "mandatory"));
        Section sealing = section(dossier, 10);
        block(sealing, null, field("proofDossier.field.seal", "proofDossier.value.unsealed", "system", "mandatory"));
        return dossier;
    }

    byte[] render(ProofDossierDto dossier) throws IOException {
        Context context = new Context(Locale.FRENCH);
        context.setVariable("dossier", dossier);
        context.setVariable("sectionTitles", List.of(
                "proofDossier.section.1",
                "proofDossier.section.2",
                "proofDossier.section.3",
                "proofDossier.section.4",
                "proofDossier.section.5",
                "proofDossier.section.6",
                "proofDossier.section.7",
                "proofDossier.section.8",
                "proofDossier.section.9",
                "proofDossier.section.10"));
        context.setVariable("sectionDescriptions", List.of(
                "proofDossier.description.1",
                "proofDossier.description.2",
                "proofDossier.description.3",
                "proofDossier.description.4",
                "proofDossier.description.5",
                "proofDossier.description.6",
                "proofDossier.description.7",
                "proofDossier.description.8",
                "proofDossier.description.9",
                "proofDossier.description.10"));
        context.setVariable("sectionReferences", List.of(
                "proofDossier.reference.1",
                "proofDossier.reference.2",
                "proofDossier.reference.3",
                "proofDossier.reference.4",
                "proofDossier.reference.5",
                "proofDossier.reference.6",
                "proofDossier.reference.7",
                "proofDossier.reference.8",
                "proofDossier.reference.9",
                "proofDossier.reference.10"));
        context.setVariable("sectionIdentifiers", Map.of(
                3, "proofDossier.identifier.3", 4, "proofDossier.identifier.4",
                5, "proofDossier.identifier.5", 6, "proofDossier.identifier.6",
                8, "proofDossier.identifier.8"));
        context.setVariable("validationStatuses", Map.of(
                "WARNING", "proofDossier.status.WARNING", "FAILED", "proofDossier.status.FAILED",
                "UNAVAILABLE", "proofDossier.status.UNAVAILABLE"));
        context.setVariable("sources", Map.of(
                "system", "proofDossier.source.system", "audit", "proofDossier.source.audit",
                "validation", "proofDossier.source.validation", "declared", "proofDossier.source.declared"));
        context.setVariable("revocationStatuses", Map.of(
                "GOOD", "proofDossier.revocation.GOOD", "REVOKED", "proofDossier.revocation.REVOKED",
                "UNKNOWN", "proofDossier.revocation.UNKNOWN"));
        context.setVariable("signatureLevels", Map.of(
                "simple", "signlevel.simple", "advanced", "signlevel.advanced", "qualified", "signlevel.qualified"));
        context.setVariable("issuedAt", DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")
                .withZone(ZoneOffset.UTC).format(Instant.parse(dossier.getGeneratedAt())));
        String html = templateEngine.process("export/proof-dossier", context);
        PdfRendererBuilder builder = new PdfRendererBuilder();
        builder.useFastMode();
        // Classpath fonts make the export independent of HTTP access, authentication and server-installed fonts.
        builder.useFont(() -> font("Lexend-Regular.ttf"), "Lexend", 400,
                PdfRendererBuilder.FontStyle.NORMAL, true);
        builder.useFont(() -> font("Lexend-SemiBold.ttf"), "Lexend", 600,
                PdfRendererBuilder.FontStyle.NORMAL, true);
        builder.withHtmlContent(html, null);
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            builder.toStream(output);
            builder.run();
            return output.toByteArray();
        }
    }

    static byte[] embed(byte[] pdf, Map<String, byte[]> annexes) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Map<String, PDComplexFileSpecification> files = new TreeMap<>();
            for (Map.Entry<String, byte[]> entry : annexes.entrySet()) {
                PDComplexFileSpecification specification = new PDComplexFileSpecification();
                specification.setFile(entry.getKey());
                specification.setFileUnicode(entry.getKey());
                PDEmbeddedFile file = new PDEmbeddedFile(document, new ByteArrayInputStream(entry.getValue()));
                file.setSubtype(contentType(entry.getKey()));
                file.setSize(entry.getValue().length);
                specification.setEmbeddedFile(file);
                specification.setEmbeddedFileUnicode(file);
                files.put(entry.getKey(), specification);
            }
            PDEmbeddedFilesNameTreeNode tree = new PDEmbeddedFilesNameTreeNode();
            tree.setNames(files);
            PDDocumentNameDictionary names = new PDDocumentNameDictionary(document.getDocumentCatalog());
            names.setEmbeddedFiles(tree);
            document.getDocumentCatalog().setNames(names);
            document.save(output);
            return output.toByteArray();
        }
    }

    private String addOriginal(SignRequest signRequest, Map<String, byte[]> annexes) {
        if (signRequest.getOriginalDocuments().size() != 1) return null;
        Document original = signRequest.getOriginalDocuments().get(0);
        try (InputStream input = original.getInputStream()) {
            byte[] bytes = input.readAllBytes();
            annexes.put("original/" + safeName(original.getFileName()), bytes);
            return DigestUtils.sha3_256Hex(bytes);
        } catch (IOException | RuntimeException exception) {
            logger.warn("Original document unavailable for evidence export of request {}", signRequest.getId(), exception);
            return null;
        }
    }

    private static InputStream font(String name) {
        try {
            return new ClassPathResource("static/fonts/" + name).getInputStream();
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static Section section(ProofDossierDto dossier, int number) {
        Section section = new Section(number, new ArrayList<>());
        dossier.getSections().add(section);
        return section;
    }

    private static void block(Section section, String identifier, Field... fields) {
        section.getBlocks().add(new Block(identifier, List.of(fields)));
    }

    private static Field field(String messageKey, String value, String source, String requirement) {
        String key = messageKey.substring(messageKey.lastIndexOf('.') + 1);
        Field field = new Field(key, value != null && !value.isBlank() ? value : null, source,
                "declared".equals(source) || "identity".equals(key) || "email".equals(key) ? "declared" : "measured", requirement,
                value != null && !value.isBlank() ? "available" : "missing");
        field.setMessageKey(messageKey);
        return field;
    }

    private static List<Field> certificateFields(CertificateWrapper certificate) {
        List<Field> fields = new ArrayList<>(List.of(
                field("proofDossier.field.certificateRef", certificate.getId(), "validation", "conditional"),
                field("proofDossier.field.subject", certificate.getCertificateDN(), "validation", "conditional"),
                field("proofDossier.field.issuer", certificate.getCertificateIssuerDN(), "validation", "conditional"),
                field("proofDossier.field.serialNumber", certificate.getSerialNumber(), "validation", "conditional"),
                field("proofDossier.field.notBefore", date(certificate.getNotBefore()), "validation", "conditional"),
                field("proofDossier.field.notAfter", date(certificate.getNotAfter()), "validation", "conditional"),
                field("proofDossier.field.policy", join(certificate.getPolicyIds()), "validation", "conditional"),
                field("proofDossier.field.revocation", certificate.isRevocationDataAvailable() ? "dss/detailed-report.xml" : null, "validation", "conditional")));
        for (CertificateRevocationWrapper revocation : certificate.getCertificateRevocationData()) {
            fields.addAll(List.of(
                    field("proofDossier.field.revocationRef", revocation.getId(), "validation", "conditional"),
                    field("proofDossier.field.revocationMethod", string(revocation.getRevocationType()), "validation", "conditional"),
                    field("proofDossier.field.revocationStatus", string(revocation.getStatus()), "validation", "conditional"),
                    field("proofDossier.field.revocationProducedAt", date(revocation.getProductionDate()), "validation", "conditional"),
                    field("proofDossier.field.thisUpdate", date(revocation.getThisUpdate()), "validation", "conditional"),
                    field("proofDossier.field.nextUpdate", date(revocation.getNextUpdate()), "validation", "optional"),
                    field("proofDossier.field.revocationDate", date(revocation.getRevocationDate()), "validation", "conditional")));
        }
        return fields;
    }

    private static String signatureLabel(ValidationSignatureViewDto signature) {
        if ("SIMPLE".equals(signature.getType())) return "signlevel.simple";
        return switch (signature.getQualification() != null ? signature.getQualification() : "") {
            case "QESIG", "QESEAL" -> "proofDossier.signature.qualified";
            case "ADESIG", "ADESEAL", "ADESIG_QC", "ADESEAL_QC" -> "proofDossier.signature.advanced";
            default -> "proofDossier.signature.advancedUnqualified";
        };
    }

    private static void appendValue(Block block, String messageKey, Object value) {
        if (value == null) return;
        String key = messageKey.substring(messageKey.lastIndexOf('.') + 1);
        Field existing = block.getFields().stream().filter(candidate -> key.equals(candidate.getKey())).findFirst().orElse(null);
        List<Object> values;
        if (existing != null && existing.getValue() instanceof List<?> list) {
            values = new ArrayList<>(list);
        } else {
            values = new ArrayList<>();
        }
        if (values.contains(value)) return;
        values.add(value);
        if (existing == null) {
            Field field = field(messageKey, null, "validation", "conditional");
            field.setValue(values);
            field.setStatus("available");
            block.getFields().add(field);
        } else {
            existing.setValue(values);
        }
    }

    private static String names(List<String> names) {
        return names == null ? null : join(names.stream().filter(name -> name != null && !name.isBlank())
                .map(String::strip).distinct().sorted().toList());
    }

    private static String status(DocumentValidationResult validation) {
        if (validation.getSignatures().stream().anyMatch(signature -> "DANGER".equals(signature.getStatus()))) return "FAILED";
        if (!validation.isValidationAvailable() || validation.getSignatures().isEmpty()) return "UNAVAILABLE";
        if (validation.getSignatures().stream().anyMatch(signature -> !"SUCCESS".equals(signature.getStatus()))) return "WARNING";
        return "PASSED";
    }

    private static String simpleResult(String status) {
        return switch (status == null ? "" : status) {
            case "VERIFIED" -> "validation.simpleProof.verified";
            case "EMBEDDED_ONLY" -> "validation.simpleProof.embeddedOnly";
            case "ALTERED" -> "validation.simpleProof.altered";
            case "HISTORY_UNAVAILABLE" -> "validation.simpleProof.historyUnavailable";
            case "UNKNOWN_PROOF" -> "validation.simpleProof.unknown";
            case "AUDIT_ONLY" -> "validation.simpleProof.auditOnly";
            default -> "validation.simpleProof.unsupported";
        };
    }

    private static String timestampImprint(TimestampWrapper timestamp) {
        XmlDigestMatcher imprint = timestamp.getMessageImprint();
        if (imprint == null || imprint.getDigestMethod() == null || imprint.getDigestValue() == null) return null;
        return imprint.getDigestMethod().name() + " / base64: " + Base64.getEncoder().encodeToString(imprint.getDigestValue());
    }

    private static Date eventDate(Log log) { return log.getOccurredAt() != null ? log.getOccurredAt() : log.getLogDate(); }
    private static String date(Date value) { return value != null ? DateTimeFormatter.ISO_INSTANT.format(value.toInstant()) : null; }
    private static String string(Object value) { return value != null ? value.toString() : null; }
    private static String indication(Object value) { return value != null ? value.toString().replace('_', '-') : null; }
    private static String join(List<String> values) { return values == null ? null : String.join(" · ", values.stream().filter(value -> value != null && !value.isBlank()).distinct().toList()); }
    private static String safeName(String name) {
        String safe = name != null ? name.replaceAll("[\\p{Cntrl}/\\\\]", "_") : "";
        return safe.isBlank() || ".".equals(safe) || "..".equals(safe) ? "document" : safe;
    }
    private static String contentType(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".xml")) return "application/xml";
        if (lower.endsWith(".pdf")) return "application/pdf";
        return "application/octet-stream";
    }
    private static void addXml(Map<String, byte[]> annexes, String name, String xml) {
        if (xml != null && !xml.isBlank()) annexes.put(name, xml.getBytes(StandardCharsets.UTF_8));
    }

    private static void addBinary(Map<String, byte[]> annexes, String name, byte[] bytes) {
        if (bytes != null && bytes.length > 0) annexes.put(name, bytes);
    }
}
