package org.esupportail.esupsignature.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;

@Entity
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Table(name = "sign_request_params")
public class SignRequestParams {

	@Id
	@GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "hibernate_sequence")
    @SequenceGenerator(name = "hibernate_sequence", allocationSize = 1)
    private Long id;

	private String pdSignatureFieldName;

    transient private String imageBase64;

    transient private Integer stepNumber;

    @Transient
    private Long recipientId;

    @Transient
    private Boolean constrainToSignatureField = false;

	private Integer signImageNumber = 0;

	private Integer signPageNumber = 1;

    private Integer signDocumentNumber = 0;

    private Integer signWidth = 100;

    private Integer signHeight = 50;

	private Integer xPos = 0;

	private Integer yPos = 0;

    private Integer rotate = 0;

	private String extraText;

    private Boolean isExtraText = false;

    private Boolean addWatermark = false;

    private Boolean allPages = false;

    private Boolean addImage = true;

    private Boolean addExtra = false;

    private Boolean extraType = false;

    private Boolean extraName = false;

    private Boolean extraDate = false;

    private Boolean extraOnTop = true;

    private String textPart = null;

	private Float signScale = 1f;

	private Integer red = 0;

    private Integer green = 0;

    private Integer blue = 0;

    private Integer fontSize = 16;

    private Float strokeWidth;

    private Boolean restoreExtra = false;

    @ManyToOne
    private Recipient recipient;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sign_request_id")
    private SignRequest signRequest;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getPdSignatureFieldName() {
        return pdSignatureFieldName;
    }

    public void setPdSignatureFieldName(String pdSignatureFieldName) {
        this.pdSignatureFieldName = pdSignatureFieldName;
    }

    public String getImageBase64() {
        return imageBase64;
    }

    public void setImageBase64(String imageBase64) {
        this.imageBase64 = imageBase64;
    }

    public Integer getStepNumber() {
        if(stepNumber == null) return 1;
        return stepNumber;
    }

    public void setStepNumber(Integer stepNumber) {
        this.stepNumber = stepNumber;
    }

    public Integer getSignImageNumber() {
        return signImageNumber;
    }

    public void setSignImageNumber(Integer signImageNumber) {
        this.signImageNumber = signImageNumber;
    }

    public Integer getSignPageNumber() {
        return signPageNumber;
    }

    public void setSignPageNumber(Integer signPageNumber) {
        if(signPageNumber == null || signPageNumber < 1) {
            signPageNumber = 1;
        }
        this.signPageNumber = signPageNumber;
    }

    public Integer getSignDocumentNumber() {
        return signDocumentNumber;
    }

    public void setSignDocumentNumber(Integer signDocumentNumber) {
        if(signDocumentNumber == null || signDocumentNumber < 0) {
            signDocumentNumber = 0;
        }
        this.signDocumentNumber = signDocumentNumber;
    }

    public Integer getSignWidth() {
        if(signWidth == null) return 200;
        return signWidth;
    }

    public void setSignWidth(Integer signWidth) {
        if(signWidth == null || signWidth < 1) {
            signWidth = 1;
        }
        this.signWidth = signWidth;
    }

    public Integer getSignHeight() {
        if(signHeight == null) return 100;
        return signHeight;
    }

    public void setSignHeight(Integer signHeight) {
        if(signHeight == null || signHeight < 1) {
            signHeight = 1;
        }
        this.signHeight = signHeight;
    }

    @JsonProperty("xPos")
    public Integer getxPos() {
        return xPos;
    }

    @JsonProperty("xPos")
    public void setxPos(Integer xPos) {
        if(xPos == null) {
            xPos = 0;
        }
        if(xPos < 0) {
            xPos = 0;
        }
        this.xPos = xPos;
    }
    
    @JsonProperty("yPos")
    public Integer getyPos() {
        if(yPos < 0) {
            yPos = 0;
        }
        return yPos;
    }

    @JsonProperty("yPos")
    public void setyPos(Integer yPos) {
        if(yPos == null) {
            yPos = 0;
        }
        if(yPos < 0) {
            yPos = 0;
        }
        this.yPos = yPos;
    }

    public Integer getRotate() {
        if(rotate == null) return 0;
        return rotate;
    }

    public void setRotate(Integer rotate) {
        this.rotate = rotate;
    }

    public String getExtraText() {
        return extraText;
    }

    public void setExtraText(String extraText) {
        this.extraText = extraText;
    }

    public Boolean getIsExtraText() {
        return isExtraText;
    }

    public void setIsExtraText(Boolean isExtraText) {
        this.isExtraText = isExtraText;
    }

    public Boolean getAddWatermark() {
        return addWatermark;
    }

    public void setAddWatermark(Boolean addWatermark) {
        this.addWatermark = addWatermark;
    }

    public Boolean getAllPages() {
        return allPages;
    }

    public void setAllPages(Boolean allPages) {
        this.allPages = allPages;
    }

    public Boolean getAddImage() {
        return addImage;
    }

    public void setAddImage(Boolean addImage) {
        this.addImage = addImage;
    }

    public Boolean getAddExtra() {
        return addExtra;
    }

    public void setAddExtra(Boolean addExtra) {
        this.addExtra = addExtra;
    }

    public Boolean getExtraType() {
        return extraType;
    }

    public void setExtraType(Boolean extraType) {
        this.extraType = extraType;
    }

    public Boolean getExtraName() {
        return extraName;
    }

    public void setExtraName(Boolean extraName) {
        this.extraName = extraName;
    }

    public Boolean getExtraDate() {
        return extraDate;
    }

    public void setExtraDate(Boolean extraDate) {
        this.extraDate = extraDate;
    }

    public Boolean getExtraOnTop() {
        return extraOnTop;
    }

    public void setExtraOnTop(Boolean extraOnTop) {
        this.extraOnTop = extraOnTop;
    }

    public String getTextPart() {
        return textPart;
    }

    public void setTextPart(String textPart) {
        this.textPart = textPart;
    }

    public Float getSignScale() {
        if(signScale == null) return 1f;
        return signScale;
    }

    public void setSignScale(Float signScale) {
        if(signScale == null || !Float.isFinite(signScale) || signScale <= 0) {
            signScale = 1f;
        }
        this.signScale = signScale;
    }

    public Integer getRed() {
        return red;
    }

    public void setRed(Integer red) {
        this.red = red;
    }

    public Integer getGreen() {
        return green;
    }

    public void setGreen(Integer green) {
        this.green = green;
    }

    public Integer getBlue() {
        return blue;
    }

    public void setBlue(Integer blue) {
        this.blue = blue;
    }

    public Integer getFontSize() {
        return fontSize;
    }

    public void setFontSize(Integer fontSize) {
        if(fontSize == null || fontSize < 1) {
            fontSize = 16;
        }
        this.fontSize = fontSize;
    }

    public Float getStrokeWidth() {
        return strokeWidth;
    }

    public void setStrokeWidth(Float strokeWidth) {
        if (strokeWidth != null && (!Float.isFinite(strokeWidth) || strokeWidth <= 0 || strokeWidth > 64)) {
            strokeWidth = null;
        }
        this.strokeWidth = strokeWidth;
    }

    public Recipient getRecipient() {
        return recipient;
    }

    public void setRecipient(Recipient recipient) {
        this.recipient = recipient;
        this.recipientId = recipient != null ? recipient.getId() : null;
    }

    public SignRequest getSignRequest() {
        return signRequest;
    }

    public void setSignRequest(SignRequest signRequest) {
        this.signRequest = signRequest;
    }

    public Long getRecipientId() {
        return recipient != null ? recipient.getId() : recipientId;
    }

    public void setRecipientId(Long recipientId) {
        this.recipientId = recipientId;
    }

    public Boolean getConstrainToSignatureField() {
        return constrainToSignatureField;
    }

    public void setConstrainToSignatureField(Boolean constrainToSignatureField) {
        this.constrainToSignatureField = constrainToSignatureField;
    }
}
