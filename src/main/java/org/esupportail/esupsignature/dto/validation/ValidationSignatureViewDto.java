package org.esupportail.esupsignature.dto.validation;

import java.util.Date;
import java.util.List;

public class ValidationSignatureViewDto {

    private final String type;
    private final String identifier;
    private final String signer;
    private final String email;
    private final Date date;
    private final String status;
    private final String statusDetail;
    private final String issuer;
    private final String format;
    private final String qualification;
    private final String indication;
    private final String subIndication;
    private final String digestAlgorithm;
    private final String documentDigest;
    private final String calculatedDigest;
    private final Long revisionLength;
    private final List<String> errors;
    private final List<String> warnings;

    public ValidationSignatureViewDto(String type, String identifier, String signer, String email, Date date,
                                      String status, String statusDetail, String issuer, String format,
                                      String qualification, String indication, String subIndication,
                                      String digestAlgorithm, String documentDigest, String calculatedDigest,
                                      Long revisionLength, List<String> errors, List<String> warnings) {
        this.type = type;
        this.identifier = identifier;
        this.signer = signer;
        this.email = email;
        this.date = date;
        this.status = status;
        this.statusDetail = statusDetail;
        this.issuer = issuer;
        this.format = format;
        this.qualification = qualification;
        this.indication = indication;
        this.subIndication = subIndication;
        this.digestAlgorithm = digestAlgorithm;
        this.documentDigest = documentDigest;
        this.calculatedDigest = calculatedDigest;
        this.revisionLength = revisionLength;
        this.errors = errors;
        this.warnings = warnings;
    }

    public String getType() { return type; }
    public String getIdentifier() { return identifier; }
    public String getSigner() { return signer; }
    public String getEmail() { return email; }
    public Date getDate() { return date; }
    public String getStatus() { return status; }
    public String getStatusDetail() { return statusDetail; }
    public String getIssuer() { return issuer; }
    public String getFormat() { return format; }
    public String getQualification() { return qualification; }
    public String getIndication() { return indication; }
    public String getSubIndication() { return subIndication; }
    public String getDigestAlgorithm() { return digestAlgorithm; }
    public String getDocumentDigest() { return documentDigest; }
    public String getCalculatedDigest() { return calculatedDigest; }
    public Long getRevisionLength() { return revisionLength; }
    public List<String> getErrors() { return errors; }
    public List<String> getWarnings() { return warnings; }
}
