package org.esupportail.esupsignature.dto.audit;

import org.esupportail.esupsignature.entity.enums.SignLevel;

import java.util.Date;

/** Technical evidence extracted for one signature of a document. */
public class SignatureEvidenceDto {

    private String signatureId;
    private String timestampId;
    private String certificateId;
    private String timestampCertificateId;
    private Date signatureDate;
    private SignLevel signLevel;
    private String qualification;
    private String indication;
    private String subIndication;
    private String signatureFormat;
    private String documentDigest;
    private String proofIssuer;
    private String digestAlgorithm;
    private String digestScope;
    private Long revisionLength;
    private Integer proofVersion;

    public SignatureEvidenceDto() {
    }

    public SignatureEvidenceDto(String signatureId, String timestampId, String certificateId,
                                String timestampCertificateId, Date signatureDate, SignLevel signLevel,
                                String qualification, String indication, String subIndication,
                                String signatureFormat, String documentDigest) {
        this.signatureId = signatureId;
        this.timestampId = timestampId;
        this.certificateId = certificateId;
        this.timestampCertificateId = timestampCertificateId;
        this.signatureDate = signatureDate;
        this.signLevel = signLevel;
        this.qualification = qualification;
        this.indication = indication;
        this.subIndication = subIndication;
        this.signatureFormat = signatureFormat;
        this.documentDigest = documentDigest;
    }

    public String getSignatureId() { return signatureId; }
    public void setSignatureId(String signatureId) { this.signatureId = signatureId; }
    public String getTimestampId() { return timestampId; }
    public void setTimestampId(String timestampId) { this.timestampId = timestampId; }
    public String getCertificateId() { return certificateId; }
    public void setCertificateId(String certificateId) { this.certificateId = certificateId; }
    public String getTimestampCertificateId() { return timestampCertificateId; }
    public void setTimestampCertificateId(String timestampCertificateId) { this.timestampCertificateId = timestampCertificateId; }
    public Date getSignatureDate() { return signatureDate; }
    public void setSignatureDate(Date signatureDate) { this.signatureDate = signatureDate; }
    public SignLevel getSignLevel() { return signLevel; }
    public void setSignLevel(SignLevel signLevel) { this.signLevel = signLevel; }
    public String getQualification() { return qualification; }
    public void setQualification(String qualification) { this.qualification = qualification; }
    public String getIndication() { return indication; }
    public void setIndication(String indication) { this.indication = indication; }
    public String getSubIndication() { return subIndication; }
    public void setSubIndication(String subIndication) { this.subIndication = subIndication; }
    public String getSignatureFormat() { return signatureFormat; }
    public void setSignatureFormat(String signatureFormat) { this.signatureFormat = signatureFormat; }
    public String getDocumentDigest() { return documentDigest; }
    public void setDocumentDigest(String documentDigest) { this.documentDigest = documentDigest; }
    public String getProofIssuer() { return proofIssuer; }
    public void setProofIssuer(String proofIssuer) { this.proofIssuer = proofIssuer; }
    public String getDigestAlgorithm() { return digestAlgorithm; }
    public void setDigestAlgorithm(String digestAlgorithm) { this.digestAlgorithm = digestAlgorithm; }
    public String getDigestScope() { return digestScope; }
    public void setDigestScope(String digestScope) { this.digestScope = digestScope; }
    public Long getRevisionLength() { return revisionLength; }
    public void setRevisionLength(Long revisionLength) { this.revisionLength = revisionLength; }
    public Integer getProofVersion() { return proofVersion; }
    public void setProofVersion(Integer proofVersion) { this.proofVersion = proofVersion; }
}
