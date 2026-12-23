package org.esupportail.esupsignature.dto.page.user.wiz;

import org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto.ExternalSignatureParamsDto;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignType;

import java.util.ArrayList;
import java.util.List;

public class PersonalWorkflowUpdateDto {
    private boolean generalChanged;
    private String name;
    private List<String> viewers;
    private List<String> sharedToUsers;
    private Boolean sendAlertToAllRecipients = false;
    private Long selectedStepId;
    private List<StepUpdateDto> steps = new ArrayList<>();

    public boolean isGeneralChanged() { return generalChanged; }
    public void setGeneralChanged(boolean generalChanged) { this.generalChanged = generalChanged; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public List<String> getViewers() { return viewers; }
    public void setViewers(List<String> viewers) { this.viewers = viewers; }
    public List<String> getSharedToUsers() { return sharedToUsers; }
    public void setSharedToUsers(List<String> sharedToUsers) { this.sharedToUsers = sharedToUsers; }
    public Boolean getSendAlertToAllRecipients() { return sendAlertToAllRecipients; }
    public void setSendAlertToAllRecipients(Boolean sendAlertToAllRecipients) { this.sendAlertToAllRecipients = sendAlertToAllRecipients; }
    public Long getSelectedStepId() { return selectedStepId; }
    public void setSelectedStepId(Long selectedStepId) { this.selectedStepId = selectedStepId; }
    public List<StepUpdateDto> getSteps() { return steps; }
    public void setSteps(List<StepUpdateDto> steps) { this.steps = steps; }

    public static class StepUpdateDto {
        private Long id;
        private SignType signType;
        private String description;
        private Boolean changeable;
        private Boolean repeatable;
        private Boolean multiSign;
        private Boolean singleSignWithAnnotation;
        private Boolean allSignToComplete;
        private Integer maxRecipients;
        private Boolean attachmentAlert;
        private Boolean attachmentRequire;
        private SignLevel minSignLevel;
        private SignLevel maxSignLevel;
        private Boolean sealVisa;
        private boolean forceSignatureParamsEnabled;
        private ExternalSignatureParamsDto appearance = new ExternalSignatureParamsDto();

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public SignType getSignType() { return signType; }
        public void setSignType(SignType signType) { this.signType = signType; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public Boolean getChangeable() { return changeable; }
        public void setChangeable(Boolean changeable) { this.changeable = changeable; }
        public Boolean getRepeatable() { return repeatable; }
        public void setRepeatable(Boolean repeatable) { this.repeatable = repeatable; }
        public Boolean getMultiSign() { return multiSign; }
        public void setMultiSign(Boolean multiSign) { this.multiSign = multiSign; }
        public Boolean getSingleSignWithAnnotation() { return singleSignWithAnnotation; }
        public void setSingleSignWithAnnotation(Boolean singleSignWithAnnotation) { this.singleSignWithAnnotation = singleSignWithAnnotation; }
        public Boolean getAllSignToComplete() { return allSignToComplete; }
        public void setAllSignToComplete(Boolean allSignToComplete) { this.allSignToComplete = allSignToComplete; }
        public Integer getMaxRecipients() { return maxRecipients; }
        public void setMaxRecipients(Integer maxRecipients) { this.maxRecipients = maxRecipients; }
        public Boolean getAttachmentAlert() { return attachmentAlert; }
        public void setAttachmentAlert(Boolean attachmentAlert) { this.attachmentAlert = attachmentAlert; }
        public Boolean getAttachmentRequire() { return attachmentRequire; }
        public void setAttachmentRequire(Boolean attachmentRequire) { this.attachmentRequire = attachmentRequire; }
        public SignLevel getMinSignLevel() { return minSignLevel; }
        public void setMinSignLevel(SignLevel minSignLevel) { this.minSignLevel = minSignLevel; }
        public SignLevel getMaxSignLevel() { return maxSignLevel; }
        public void setMaxSignLevel(SignLevel maxSignLevel) { this.maxSignLevel = maxSignLevel; }
        public Boolean getSealVisa() { return sealVisa; }
        public void setSealVisa(Boolean sealVisa) { this.sealVisa = sealVisa; }
        public boolean isForceSignatureParamsEnabled() { return forceSignatureParamsEnabled; }
        public void setForceSignatureParamsEnabled(boolean forceSignatureParamsEnabled) { this.forceSignatureParamsEnabled = forceSignatureParamsEnabled; }
        public ExternalSignatureParamsDto getAppearance() { return appearance; }
        public void setAppearance(ExternalSignatureParamsDto appearance) { this.appearance = appearance; }
    }
}
