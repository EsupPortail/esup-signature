package org.esupportail.esupsignature.dto.mapper;

import eu.europa.esig.dss.enumerations.Indication;
import eu.europa.esig.dss.jaxb.object.Message;
import eu.europa.esig.dss.simplereport.SimpleReport;
import eu.europa.esig.dss.validation.reports.Reports;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationResult;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationStatus;
import org.esupportail.esupsignature.dto.validation.ValidationSignatureViewDto;
import org.esupportail.esupsignature.entity.AuditStep;
import org.esupportail.esupsignature.entity.AuditTrail;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public final class ValidationSignatureViewMapper {

    private ValidationSignatureViewMapper() {
    }

    public static List<ValidationSignatureViewDto> map(Reports reports,
                                                        List<SimpleSignatureValidationResult> simpleValidations,
                                                        AuditTrail auditTrail) {
        Map<String, AuditStep> auditStepsByIdentifier = indexAuditSteps(auditTrail);
        List<ValidationSignatureViewDto> signatures = new ArrayList<>();
        addDigitalSignatures(signatures, reports, auditStepsByIdentifier);
        addSimpleSignatures(signatures, simpleValidations, auditStepsByIdentifier);
        addUnverifiedLocalSimpleSignatures(signatures, auditTrail);
        addUnverifiedLocalDigitalSignatures(signatures, auditTrail);
        signatures.sort(Comparator.comparing(ValidationSignatureViewDto::getDate,
                Comparator.nullsLast(Comparator.naturalOrder())));
        return signatures;
    }

    private static void addUnverifiedLocalDigitalSignatures(List<ValidationSignatureViewDto> target, AuditTrail auditTrail) {
        if (auditTrail == null || auditTrail.getAuditSteps() == null) {
            return;
        }
        Set<String> representedIdentifiers = target.stream().map(ValidationSignatureViewDto::getIdentifier)
                .filter(identifier -> identifier != null).collect(Collectors.toSet());
        for (AuditStep step : auditTrail.getAuditSteps()) {
            if (step.getSignId() == null || !step.getSignId().startsWith("S-")
                    || !representedIdentifiers.add(step.getSignId())) {
                continue;
            }
            target.add(new ValidationSignatureViewDto("ADVANCED", step.getSignId(), fullName(step),
                    step.getEmail(), step.getTimeStampDate(), "WARNING", "AUDIT_ONLY", null,
                    step.getSignatureFormat(), step.getSignatureQualification(), null, null,
                    null, null, null, null, List.of(), List.of()));
        }
    }

    private static void addUnverifiedLocalSimpleSignatures(List<ValidationSignatureViewDto> target,
                                                            AuditTrail auditTrail) {
        if (auditTrail == null || auditTrail.getAuditSteps() == null) {
            return;
        }
        Set<String> representedIdentifiers = target.stream().map(ValidationSignatureViewDto::getIdentifier)
                .filter(identifier -> identifier != null && !identifier.isBlank()).collect(Collectors.toSet());
        for (AuditStep auditStep : auditTrail.getAuditSteps()) {
            boolean simpleSignature = "simple".equalsIgnoreCase(auditStep.getSignLevel())
                    || "Signature simple".equals(auditStep.getSignId());
            boolean represented = representedIdentifiers.contains(auditStep.getEventId())
                    || representedIdentifiers.contains(auditStep.getSignId());
            if (!simpleSignature || represented) {
                continue;
            }
            String identifier = auditStep.getEventId() != null ? auditStep.getEventId() : auditStep.getSignId();
            if (auditStep.getEventId() != null) {
                representedIdentifiers.add(auditStep.getEventId());
            }
            target.add(new ValidationSignatureViewDto("SIMPLE", identifier, fullName(auditStep),
                    auditStep.getEmail(), auditStep.getTimeStampDate(), "WARNING", "AUDIT_ONLY",
                    auditStep.getProofIssuer(), auditStep.getSignatureFormat(), auditStep.getSignatureQualification(),
                    auditStep.getValidationIndication(), auditStep.getValidationSubIndication(),
                    auditStep.getDigestAlgorithm(), auditStep.getDocumentDigest(), null,
                    auditStep.getRevisionLength(), List.of(), List.of()));
        }
    }

    private static void addDigitalSignatures(List<ValidationSignatureViewDto> target, Reports reports,
                                             Map<String, AuditStep> auditStepsByIdentifier) {
        if (reports == null || reports.getSimpleReport() == null) {
            return;
        }
        SimpleReport report = reports.getSimpleReport();
        for (String signatureId : report.getSignatureIdList()) {
            AuditStep auditStep = auditStepsByIdentifier.get(signatureId);
            Indication indication = report.getIndication(signatureId);
            String status = indication == Indication.TOTAL_PASSED ? "SUCCESS"
                    : indication == Indication.INDETERMINATE ? "WARNING" : "DANGER";
            String signer = auditStep != null ? fullName(auditStep) : report.getSignedBy(signatureId);
            Date date = report.getBestSignatureTime(signatureId);
            if (date == null) {
                date = report.getSigningTime(signatureId);
            }
            target.add(new ValidationSignatureViewDto("ADVANCED", signatureId, signer,
                    auditStep != null ? auditStep.getEmail() : null, date, status,
                    indication != null ? indication.name() : null, null,
                    report.getSignatureFormat(signatureId) != null
                            ? report.getSignatureFormat(signatureId).name() : null,
                    report.getSignatureQualification(signatureId) != null
                            ? report.getSignatureQualification(signatureId).name() : null,
                    indication != null ? indication.name() : null,
                    report.getSubIndication(signatureId) != null
                            ? report.getSubIndication(signatureId).name() : null,
                    null, null, null, null,
                    messages(report.getAdESValidationErrors(signatureId), report.getQualificationErrors(signatureId)),
                    messages(report.getAdESValidationWarnings(signatureId), report.getQualificationWarnings(signatureId))));
        }
    }

    private static void addSimpleSignatures(List<ValidationSignatureViewDto> target,
                                            List<SimpleSignatureValidationResult> validations,
                                            Map<String, AuditStep> auditStepsByIdentifier) {
        if (validations == null) {
            return;
        }
        for (SimpleSignatureValidationResult validation : validations) {
            SimpleSignatureProof proof = validation.getProof();
            if (proof == null) {
                continue;
            }
            AuditStep auditStep = auditStepsByIdentifier.get(proof.getProofId());
            SimpleSignatureValidationStatus validationStatus = validation.getStatus();
            String status = validationStatus == SimpleSignatureValidationStatus.VERIFIED ? "SUCCESS"
                    : validationStatus == SimpleSignatureValidationStatus.EMBEDDED_ONLY ? "WARNING" : "DANGER";
            String signer = auditStep != null ? fullName(auditStep) : validation.getSigner();
            String email = auditStep != null ? auditStep.getEmail() : validation.getEmail();
            target.add(new ValidationSignatureViewDto("SIMPLE", proof.getProofId(), signer,
                    email,
                    auditStep != null && auditStep.getTimeStampDate() != null
                            ? auditStep.getTimeStampDate() : proof.getCreatedAt(),
                    status, validationStatus != null ? validationStatus.name() : null, proof.getIssuer(), null,
                    null, null, null, proof.getDigestAlgorithm(), proof.getDocumentDigest(),
                    validation.getCalculatedDigest(), proof.getRevisionLength(), List.of(), List.of()));
        }
    }

    private static Map<String, AuditStep> indexAuditSteps(AuditTrail auditTrail) {
        Map<String, AuditStep> result = new HashMap<>();
        if (auditTrail == null || auditTrail.getAuditSteps() == null) {
            return result;
        }
        for (AuditStep auditStep : auditTrail.getAuditSteps()) {
            if (auditStep.getEventId() != null) {
                result.put(auditStep.getEventId(), auditStep);
            }
            if (auditStep.getSignId() != null) {
                result.put(auditStep.getSignId(), auditStep);
            }
        }
        return result;
    }

    @SafeVarargs
    private static List<String> messages(List<Message>... messageLists) {
        List<String> result = new ArrayList<>();
        for (List<Message> messageList : messageLists) {
            if (messageList != null) {
                messageList.stream().map(Message::getValue).filter(value -> value != null && !value.isBlank())
                        .forEach(result::add);
            }
        }
        return result;
    }

    private static String fullName(AuditStep auditStep) {
        if (auditStep == null) {
            return null;
        }
        String firstname = auditStep.getFirstname() != null ? auditStep.getFirstname().strip() : "";
        String name = auditStep.getName() != null ? auditStep.getName().strip() : "";
        String fullName = (firstname + " " + name).strip();
        return fullName.isEmpty() ? auditStep.getLogin() : fullName;
    }
}
