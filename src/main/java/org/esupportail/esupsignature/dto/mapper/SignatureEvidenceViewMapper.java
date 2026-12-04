package org.esupportail.esupsignature.dto.mapper;

import org.esupportail.esupsignature.dto.audit.SignatureEvidenceViewDto;
import org.esupportail.esupsignature.entity.AuditStep;
import org.esupportail.esupsignature.entity.AuditTrail;
import org.esupportail.esupsignature.entity.Log;
import org.esupportail.esupsignature.entity.SignRequest;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public final class SignatureEvidenceViewMapper {

    private SignatureEvidenceViewMapper() {
    }

    public static List<SignatureEvidenceViewDto> map(AuditTrail auditTrail, List<Log> logs) {
        if (auditTrail == null || auditTrail.getAuditSteps() == null) {
            return List.of();
        }
        Map<String, Log> logsByEventId = logs == null ? Collections.emptyMap() : logs.stream()
                .filter(log -> log.getEventId() != null)
                .collect(Collectors.toMap(Log::getEventId, Function.identity(), (first, ignored) -> first));
        return IntStream.range(0, auditTrail.getAuditSteps().size())
                .mapToObj(index -> map(index + 1, auditTrail.getAuditSteps().get(index), logsByEventId))
                .filter(Objects::nonNull)
                .toList();
    }

    private static SignatureEvidenceViewDto map(int sequence, AuditStep step, Map<String, Log> logsByEventId) {
        if (step == null) {
            return null;
        }
        boolean legacy = step.getEventVersion() == null
                || step.getEventVersion() < SignRequest.CURRENT_BUSINESS_LOG_VERSION;
        String signLevel = legacy && "Signature simple".equals(step.getSignId()) ? "simple" : step.getSignLevel();
        boolean seal = step.getSignatureQualification() != null
                && step.getSignatureQualification().contains("SEAL");
        String signLevelLabel = switch (signLevel == null ? "" : signLevel) {
            case "simple" -> legacy ? "Simple (legacy)" : "Simple";
            case "advanced" -> seal ? "Avancé (cachet)" : "Avancée";
            case "qualified" -> seal ? "Qualifié (cachet)" : "Qualifiée";
            default -> legacy ? "Non déterminé (legacy)" : "Non déterminé";
        };
        String signatureId = step.getSignId() != null && step.getSignId().startsWith("S-")
                ? step.getSignId() : null;
        Log correlatedLog = step.getEventId() != null ? logsByEventId.get(step.getEventId()) : null;
        return new SignatureEvidenceViewDto(sequence,
                correlatedLog != null ? correlatedLog.getStepNumber() : null,
                legacy, step.getEventId(), signLevel, signLevelLabel, signatureId,
                step.getSignatureQualification(), step.getValidationIndication(),
                step.getValidationSubIndication(), step.getSignatureFormat(), step.getSignCertificat(),
                normalizeLegacyPlaceholder(step.getTimeStampId()),
                normalizeLegacyPlaceholder(step.getTimeStampCertificat()), step.getDocumentDigest(),
                step.getTimeStampDate(), step.getLogin(), step.getFirstname(), step.getName(), step.getEmail(),
                step.getPettyPrintAuthenticationDetails(),
                step.getAllScrolled(), step.getPage(), step.getPosX(), step.getPosY());
    }

    private static String normalizeLegacyPlaceholder(String value) {
        String normalized = value != null ? value.toLowerCase(Locale.ROOT) : "";
        if (value == null || value.isBlank() || normalized.contains("no timestamp")
                || normalized.contains("pas de timestamp")) {
            return null;
        }
        return value;
    }
}
