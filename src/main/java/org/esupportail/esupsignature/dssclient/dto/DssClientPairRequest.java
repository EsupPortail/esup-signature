package org.esupportail.esupsignature.dssclient.dto;

public class DssClientPairRequest extends DssClientMetadata {
    private String pairingUrlOrCode;

    public String getPairingUrlOrCode() {
        return pairingUrlOrCode;
    }

    public void setPairingUrlOrCode(String pairingUrlOrCode) {
        this.pairingUrlOrCode = pairingUrlOrCode;
    }
}
