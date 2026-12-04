package org.esupportail.esupsignature.dto.ui.global;

import org.esupportail.esupsignature.entity.SignRequestParams;

public class VisaSignatureParamsDto {

    private Integer signImageNumber;
    private Boolean isExtraText;
    private Boolean addWatermark;
    private Boolean allPages;
    private Boolean addImage;
    private Boolean addExtra;
    private Boolean extraType;
    private Boolean extraName;
    private Boolean extraDate;
    private Boolean extraOnTop;
    private String extraText;

    public Integer getSignImageNumber() { return signImageNumber; }
    public void setSignImageNumber(Integer signImageNumber) { this.signImageNumber = signImageNumber; }
    public Boolean getIsExtraText() { return isExtraText; }
    public void setIsExtraText(Boolean isExtraText) { this.isExtraText = isExtraText; }
    public Boolean getAddWatermark() { return addWatermark; }
    public void setAddWatermark(Boolean addWatermark) { this.addWatermark = addWatermark; }
    public Boolean getAllPages() { return allPages; }
    public void setAllPages(Boolean allPages) { this.allPages = allPages; }
    public Boolean getAddImage() { return addImage; }
    public void setAddImage(Boolean addImage) { this.addImage = addImage; }
    public Boolean getAddExtra() { return addExtra; }
    public void setAddExtra(Boolean addExtra) { this.addExtra = addExtra; }
    public Boolean getExtraType() { return extraType; }
    public void setExtraType(Boolean extraType) { this.extraType = extraType; }
    public Boolean getExtraName() { return extraName; }
    public void setExtraName(Boolean extraName) { this.extraName = extraName; }
    public Boolean getExtraDate() { return extraDate; }
    public void setExtraDate(Boolean extraDate) { this.extraDate = extraDate; }
    public Boolean getExtraOnTop() { return extraOnTop; }
    public void setExtraOnTop(Boolean extraOnTop) { this.extraOnTop = extraOnTop; }
    public String getExtraText() { return extraText; }
    public void setExtraText(String extraText) { this.extraText = extraText; }

    public static VisaSignatureParamsDto fromSignRequestParams(SignRequestParams params) {
        if (params == null) {
            return null;
        }
        VisaSignatureParamsDto dto = new VisaSignatureParamsDto();
        dto.setSignImageNumber(params.getSignImageNumber());
        dto.setIsExtraText(params.getIsExtraText());
        dto.setAddWatermark(params.getAddWatermark());
        dto.setAllPages(params.getAllPages());
        dto.setAddImage(params.getAddImage());
        dto.setAddExtra(params.getAddExtra());
        dto.setExtraType(params.getExtraType());
        dto.setExtraName(params.getExtraName());
        dto.setExtraDate(params.getExtraDate());
        dto.setExtraOnTop(params.getExtraOnTop());
        dto.setExtraText(params.getExtraText());
        return dto;
    }
}
