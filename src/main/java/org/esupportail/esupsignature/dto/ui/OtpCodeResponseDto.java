package org.esupportail.esupsignature.dto.ui;

public class OtpCodeResponseDto {
    private String message;
    private String prefix;

    public OtpCodeResponseDto(String message, String prefix) {
        this.message = message;
        this.prefix = prefix;
    }

    public String getMessage() {
        return message;
    }
    public void setMessage(String message) {
        this.message = message;
    }
    public String getPrefix() {
        return prefix;
    }
    public void setPrefix(String prefix) {
        this.prefix = prefix;
    }
}
