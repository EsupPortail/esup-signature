package org.esupportail.esupsignature.dto.ui.global;

import org.esupportail.esupsignature.config.GlobalProperties;

public class SignatureUiConfigDto {

    private Integer defaultFontSize;
    private Float signatureExtraLineHeightFactor;
    private UiGlobalPropertiesDto.ExternalSignatureParamsDto externalSignatureParams;
    private Boolean returnToHomeAfterSign;
    private VisaSignatureParamsDto visaSignatureParams;
    private UiGlobalPropertiesDto.ExternalSignatureParamsDto forceSignRequestParams;

    public SignatureUiConfigDto() {
    }

    public SignatureUiConfigDto(Integer defaultFontSize,
                                Float signatureExtraLineHeightFactor,
                                UiGlobalPropertiesDto.ExternalSignatureParamsDto externalSignatureParams,
                                Boolean returnToHomeAfterSign) {
        this.defaultFontSize = defaultFontSize;
        this.signatureExtraLineHeightFactor = signatureExtraLineHeightFactor;
        this.externalSignatureParams = externalSignatureParams;
        this.returnToHomeAfterSign = returnToHomeAfterSign;
    }

    public Integer getDefaultFontSize() {
        return defaultFontSize;
    }

    public void setDefaultFontSize(Integer defaultFontSize) {
        this.defaultFontSize = defaultFontSize;
    }

    public Float getSignatureExtraLineHeightFactor() {
        return signatureExtraLineHeightFactor;
    }

    public void setSignatureExtraLineHeightFactor(Float signatureExtraLineHeightFactor) {
        this.signatureExtraLineHeightFactor = signatureExtraLineHeightFactor;
    }

    public UiGlobalPropertiesDto.ExternalSignatureParamsDto getExternalSignatureParams() {
        return externalSignatureParams;
    }

    public void setExternalSignatureParams(UiGlobalPropertiesDto.ExternalSignatureParamsDto externalSignatureParams) {
        this.externalSignatureParams = externalSignatureParams;
    }

    public VisaSignatureParamsDto getVisaSignatureParams() { return visaSignatureParams; }
    public void setVisaSignatureParams(VisaSignatureParamsDto visaSignatureParams) { this.visaSignatureParams = visaSignatureParams; }

    public UiGlobalPropertiesDto.ExternalSignatureParamsDto getForceSignRequestParams() { return forceSignRequestParams; }
    public void setForceSignRequestParams(UiGlobalPropertiesDto.ExternalSignatureParamsDto forceSignRequestParams) { this.forceSignRequestParams = forceSignRequestParams; }

    public Boolean getReturnToHomeAfterSign() {
        return returnToHomeAfterSign;
    }

    public void setReturnToHomeAfterSign(Boolean returnToHomeAfterSign) {
        this.returnToHomeAfterSign = returnToHomeAfterSign;
    }

    public Integer defaultFontSize() { return defaultFontSize; }
    public Float signatureExtraLineHeightFactor() { return signatureExtraLineHeightFactor; }
    public UiGlobalPropertiesDto.ExternalSignatureParamsDto externalSignatureParams() { return externalSignatureParams; }
    public Boolean returnToHomeAfterSign() { return returnToHomeAfterSign; }

    public static SignatureUiConfigDto fromGlobalProperties(GlobalProperties props) {
        if (props == null) {
            return null;
        }
        SignatureUiConfigDto dto = new SignatureUiConfigDto(
                props.getDefaultFontSize(),
                props.getSignatureExtraLineHeightFactor(),
                UiGlobalPropertiesDto.ExternalSignatureParamsDto.fromSignRequestParams(props.getExternalSignatureParams()),
                props.getReturnToHomeAfterSign()
        );
        dto.setVisaSignatureParams(VisaSignatureParamsDto.fromSignRequestParams(props.getVisaSignatureParams()));
        return dto;
    }
}
