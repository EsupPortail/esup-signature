package org.esupportail.esupsignature.dssclient.dto;

public class DssClientDocumentDto {
    private final String name;
    private final String sha256;

    public DssClientDocumentDto(String name, String sha256) {
        this.name = name;
        this.sha256 = sha256;
    }

    public String getName() {
        return name;
    }

    public String getSha256() {
        return sha256;
    }
}
