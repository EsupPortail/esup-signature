package org.esupportail.esupsignature.dto.validation;

public class SimpleSignatureIdentity {

    private String signer;
    private String email;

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
