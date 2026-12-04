package org.esupportail.esupsignature.dto.validation;

public class SimpleSignatureValidationResult {

    private SimpleSignatureProof proof;
    private SimpleSignatureValidationStatus status;
    private String calculatedDigest;
    private String signer;
    private String email;
    private boolean signatureTokenPresent;

    public SimpleSignatureProof getProof() {
        return proof;
    }

    public void setProof(SimpleSignatureProof proof) {
        this.proof = proof;
    }

    public SimpleSignatureValidationStatus getStatus() {
        return status;
    }

    public void setStatus(SimpleSignatureValidationStatus status) {
        this.status = status;
    }

    public String getCalculatedDigest() {
        return calculatedDigest;
    }

    public void setCalculatedDigest(String calculatedDigest) {
        this.calculatedDigest = calculatedDigest;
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

    public boolean isSignatureTokenPresent() {
        return signatureTokenPresent;
    }

    public void setSignatureTokenPresent(boolean signatureTokenPresent) {
        this.signatureTokenPresent = signatureTokenPresent;
    }

}
