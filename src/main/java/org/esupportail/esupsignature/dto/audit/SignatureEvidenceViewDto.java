package org.esupportail.esupsignature.dto.audit;

import java.util.Date;

public record SignatureEvidenceViewDto(
        int sequence,
        Integer stepNumber,
        boolean legacy,
        String eventId,
        String signLevel,
        String signLevelLabel,
        String signatureId,
        String qualification,
        String indication,
        String subIndication,
        String signatureFormat,
        String certificateId,
        String timestampId,
        String timestampCertificateId,
        String documentDigest,
        Date date,
        String login,
        String firstname,
        String name,
        String email,
        String authenticationDetails,
        Boolean allScrolled,
        Integer page,
        Integer posX,
        Integer posY
) {
}
