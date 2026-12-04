package org.esupportail.esupsignature.dto.mapper;

import eu.europa.esig.dss.diagnostic.DiagnosticData;
import eu.europa.esig.dss.diagnostic.SignatureWrapper;
import eu.europa.esig.dss.diagnostic.TimestampWrapper;
import eu.europa.esig.dss.enumerations.SignatureQualification;
import eu.europa.esig.dss.simplereport.SimpleReport;
import eu.europa.esig.dss.validation.reports.Reports;
import org.esupportail.esupsignature.dto.audit.SignatureEvidenceDto;
import org.esupportail.esupsignature.entity.enums.SignLevel;

import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Extracts a signature evidence DTO from DSS validation reports. */
public final class SignatureEvidenceMapper {

    private SignatureEvidenceMapper() {
    }

    public static SignatureEvidenceDto simple(Date date, String documentDigest) {
        return new SignatureEvidenceDto(null, null, null, null, date, SignLevel.simple,
                null, null, null, null, documentDigest);
    }

    public static SignatureEvidenceDto fromReports(Reports reports, Set<String> previousSignatureIds,
                                                   String documentDigest) {
        SimpleReport simpleReport = reports.getSimpleReport();
        DiagnosticData diagnosticData = reports.getDiagnosticData();
        Set<String> newIds = new LinkedHashSet<>(simpleReport.getSignatureIdList());
        newIds.removeAll(previousSignatureIds == null ? Set.of() : previousSignatureIds);
        if (newIds.size() != 1) {
            throw new IllegalStateException("Expected exactly one new signature, found " + newIds.size());
        }
        String signatureId = newIds.iterator().next();
        SignatureWrapper signature = diagnosticData.getSignatureById(signatureId);
        String certificateId = signature != null && signature.getSigningCertificate() != null
                ? signature.getSigningCertificate().getId() : null;
        List<TimestampWrapper> timestamps = signature != null ? signature.getTimestampList() : List.of();
        TimestampWrapper timestamp = timestamps.isEmpty() ? null : timestamps.get(0);
        SignatureQualification qualification = simpleReport.getSignatureQualification(signatureId);

        return new SignatureEvidenceDto(signatureId,
                timestamp != null ? timestamp.getId() : null,
                certificateId,
                timestamp != null && timestamp.getSigningCertificate() != null
                        ? timestamp.getSigningCertificate().getId() : null,
                simpleReport.getBestSignatureTime(signatureId), toSignLevel(qualification),
                qualification != null ? qualification.name() : null,
                simpleReport.getIndication(signatureId) != null ? simpleReport.getIndication(signatureId).name() : null,
                simpleReport.getSubIndication(signatureId) != null ? simpleReport.getSubIndication(signatureId).name() : null,
                simpleReport.getSignatureFormat(signatureId) != null ? simpleReport.getSignatureFormat(signatureId).name() : null,
                documentDigest);
    }

    /** Reporting classification; preserves the separately recorded DSS qualification. */
    public static String reportedSignLevel(String signLevel, boolean withCertificate) {
        if ("qualified".equals(signLevel)) {
            return "qualified";
        }
        if (withCertificate || "advanced".equals(signLevel) || "digital".equals(signLevel)) {
            return "advanced";
        }
        if ("simple".equals(signLevel)) {
            return "simple";
        }
        return "unknown";
    }

    public static SignLevel toSignLevel(SignatureQualification qualification) {
        if (qualification == SignatureQualification.QESIG || qualification == SignatureQualification.QESEAL) {
            return SignLevel.qualified;
        }
        if (qualification == SignatureQualification.ADESIG_QC
                || qualification == SignatureQualification.ADESEAL_QC
                || qualification == SignatureQualification.ADESIG
                || qualification == SignatureQualification.ADESEAL) {
            return SignLevel.advanced;
        }
        return null;
    }
}
