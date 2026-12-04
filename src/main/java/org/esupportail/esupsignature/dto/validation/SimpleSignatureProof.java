package org.esupportail.esupsignature.dto.validation;

import java.util.Date;

public class SimpleSignatureProof {

    private Integer proofVersion;
    private String proofId;
    private String issuer;
    private String digestAlgorithm;
    private String digestScope;
    private Long revisionLength;
    private String documentDigest;
    private Date createdAt;
    private String signer;
    private String email;

    public Integer getProofVersion() {
        return proofVersion;
    }

    public void setProofVersion(Integer proofVersion) {
        this.proofVersion = proofVersion;
    }

    public String getProofId() {
        return proofId;
    }

    public void setProofId(String proofId) {
        this.proofId = proofId;
    }

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public String getDigestAlgorithm() {
        return digestAlgorithm;
    }

    public void setDigestAlgorithm(String digestAlgorithm) {
        this.digestAlgorithm = digestAlgorithm;
    }

    public String getDigestScope() {
        return digestScope;
    }

    public void setDigestScope(String digestScope) {
        this.digestScope = digestScope;
    }

    public Long getRevisionLength() {
        return revisionLength;
    }

    public void setRevisionLength(Long revisionLength) {
        this.revisionLength = revisionLength;
    }

    public String getDocumentDigest() {
        return documentDigest;
    }

    public void setDocumentDigest(String documentDigest) {
        this.documentDigest = documentDigest;
    }

    public Date getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Date createdAt) {
        this.createdAt = createdAt;
    }

    public String getSigner() {
        return signer;
    }

    public void setSigner(String signer) {
        this.signer = signer;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }
}
