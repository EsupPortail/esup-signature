package org.esupportail.esupsignature.dto.page.user.signrequest;

import com.fasterxml.jackson.annotation.JsonProperty;

public class SignRequestParamsFrontDto {

    private Long id;
    private String pdSignatureFieldName;
    private Integer stepNumber;
    private Integer signImageNumber;
    private Integer signPageNumber;
    private Integer signDocumentNumber;
    private Integer signWidth;
    private Integer signHeight;
    private Integer xPos;
    private Integer yPos;
    private String extraText;
    private Boolean isExtraText;
    private Boolean addWatermark;
    private Boolean allPages;
    private Boolean addImage;
    private Boolean addExtra;
    private Boolean extraType;
    private Boolean extraName;
    private Boolean extraDate;
    private Boolean extraOnTop;
    private String textPart;
    private Float signScale;
    private Integer red;
    private Integer green;
    private Integer blue;
    private Integer fontSize;
    private Float strokeWidth;
    private Long recipientId;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getPdSignatureFieldName() { return pdSignatureFieldName; }
    public void setPdSignatureFieldName(String pdSignatureFieldName) { this.pdSignatureFieldName = pdSignatureFieldName; }
    public Integer getStepNumber() { return stepNumber; }
    public void setStepNumber(Integer stepNumber) { this.stepNumber = stepNumber; }
    public Integer getSignImageNumber() { return signImageNumber; }
    public void setSignImageNumber(Integer signImageNumber) { this.signImageNumber = signImageNumber; }
    public Integer getSignPageNumber() { return signPageNumber; }
    public void setSignPageNumber(Integer signPageNumber) { this.signPageNumber = signPageNumber; }
    public Integer getSignDocumentNumber() { return signDocumentNumber; }
    public void setSignDocumentNumber(Integer signDocumentNumber) { this.signDocumentNumber = signDocumentNumber; }
    public Integer getSignWidth() { return signWidth; }
    public void setSignWidth(Integer signWidth) { this.signWidth = signWidth; }
    public Integer getSignHeight() { return signHeight; }
    public void setSignHeight(Integer signHeight) { this.signHeight = signHeight; }
    @JsonProperty("xPos")
    public Integer getXPos() { return xPos; }
    @JsonProperty("xPos")
    public void setXPos(Integer xPos) { this.xPos = xPos; }
    @JsonProperty("yPos")
    public Integer getYPos() { return yPos; }
    @JsonProperty("yPos")
    public void setYPos(Integer yPos) { this.yPos = yPos; }
    public String getExtraText() { return extraText; }
    public void setExtraText(String extraText) { this.extraText = extraText; }
    public Boolean getIsExtraText() { return isExtraText; }
    public void setIsExtraText(Boolean extraText) { isExtraText = extraText; }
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
    public String getTextPart() { return textPart; }
    public void setTextPart(String textPart) { this.textPart = textPart; }
    public Float getSignScale() { return signScale; }
    public void setSignScale(Float signScale) { this.signScale = signScale; }
    public Integer getRed() { return red; }
    public void setRed(Integer red) { this.red = red; }
    public Integer getGreen() { return green; }
    public void setGreen(Integer green) { this.green = green; }
    public Integer getBlue() { return blue; }
    public void setBlue(Integer blue) { this.blue = blue; }
    public Float getStrokeWidth() { return strokeWidth; }
    public void setStrokeWidth(Float strokeWidth) { this.strokeWidth = strokeWidth; }
    public Integer getFontSize() { return fontSize; }
    public void setFontSize(Integer fontSize) { this.fontSize = fontSize; }
    public Long getRecipientId() { return recipientId; }
    public void setRecipientId(Long recipientId) { this.recipientId = recipientId; }

    public Long id() { return id; }
    public String pdSignatureFieldName() { return pdSignatureFieldName; }
    public Integer stepNumber() { return stepNumber; }
    public Integer signImageNumber() { return signImageNumber; }
    public Integer signPageNumber() { return signPageNumber; }
    public Integer signDocumentNumber() { return signDocumentNumber; }
    public Integer signWidth() { return signWidth; }
    public Integer signHeight() { return signHeight; }
    public Integer xPos() { return xPos; }
    public Integer yPos() { return yPos; }
    public String extraText() { return extraText; }
    public Boolean isExtraText() { return isExtraText; }
    public Boolean addWatermark() { return addWatermark; }
    public Boolean allPages() { return allPages; }
    public Boolean addImage() { return addImage; }
    public Boolean addExtra() { return addExtra; }
    public Boolean extraType() { return extraType; }
    public Boolean extraName() { return extraName; }
    public Boolean extraDate() { return extraDate; }
    public Boolean extraOnTop() { return extraOnTop; }
    public String textPart() { return textPart; }
    public Float signScale() { return signScale; }
    public Integer red() { return red; }
    public Integer green() { return green; }
    public Integer blue() { return blue; }
    public Integer fontSize() { return fontSize; }
    public Float strokeWidth() { return strokeWidth; }
    public Long recipientId() { return recipientId; }
}
