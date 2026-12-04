package org.esupportail.esupsignature.dssclient.dto;

import java.util.Date;

public class DssClientPairingCodeResponse {
    private String code;
    private String pairingUrl;
    private Date expiresDate;

    public DssClientPairingCodeResponse(String code, String pairingUrl, Date expiresDate) {
        this.code = code;
        this.pairingUrl = pairingUrl;
        this.expiresDate = expiresDate;
    }

    public String getCode() {
        return code;
    }

    public String getPairingUrl() {
        return pairingUrl;
    }

    public Date getExpiresDate() {
        return expiresDate;
    }
}
