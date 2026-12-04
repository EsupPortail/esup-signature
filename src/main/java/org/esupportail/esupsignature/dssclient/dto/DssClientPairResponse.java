package org.esupportail.esupsignature.dssclient.dto;

public class DssClientPairResponse {
    private String deviceId;
    private String secret;
    private String websocketUrl;

    public DssClientPairResponse(String deviceId, String secret, String websocketUrl) {
        this.deviceId = deviceId;
        this.secret = secret;
        this.websocketUrl = websocketUrl;
    }

    public String getDeviceId() {
        return deviceId;
    }

    public String getSecret() {
        return secret;
    }

    public String getWebsocketUrl() {
        return websocketUrl;
    }
}
