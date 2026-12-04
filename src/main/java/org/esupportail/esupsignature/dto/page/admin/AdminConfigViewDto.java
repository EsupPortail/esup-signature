package org.esupportail.esupsignature.dto.page.admin;

import java.util.Map;

public class AdminConfigViewDto {

    private Map<String, String> mappingFiltersGroups;
    private Map<String, String> mappingGroupsRoles;
    private Map<String, String> groupMappingSpel;
    private Map<String, String> runtimeLdapFiltersGroups;
    private Map<String, String> runtimeMappingGroupsRoles;
    private Map<String, String> runtimeGroupMappingSpel;
    private Boolean hideAutoSign;
    private Boolean hideWizardWorkflow;
    private Boolean activeHideAutoSign;
    private Boolean activeHideWizardWorkflow;

    private Boolean hideWizard;
    private Boolean activeHideWizard;
    private Boolean hideSendSignRequest;
    private Boolean activeHideSendSignRequest;
    private String hideWizardExceptRoles;
    private String activeHideWizardExceptRoles;
    private String hideAutoSignExceptRoles;
    private String activeHideAutoSignExceptRoles;
    private String hideSendSignExceptRoles;
    private String activeHideSendSignExceptRoles;

    private Boolean pdfOnly;
    private Integer hoursBeforeRefreshNotif;
    private Boolean activePdfOnly;
    private Integer activeHoursBeforeRefreshNotif;
    private String applicationEmail;
    private String namingTemplate;
    private String namingTemplateArchive;
    private String signedSuffix;
    private String fileNameSpacesReplaceBy;
    private Integer defaultFontSize;
    private Float signatureExtraLineHeightFactor;
    private String activeApplicationEmail;
    private String activeNamingTemplate;
    private String activeNamingTemplateArchive;
    private String activeSignedSuffix;
    private String activeFileNameSpacesReplaceBy;
    private Integer activeDefaultFontSize;
    private Float activeSignatureExtraLineHeightFactor;

    private String archiveUri;
    private Integer delayBeforeCleaning;
    private Integer delayBeforeAnonymization;
    private Integer trashKeepDelay;
    private Integer documentsHistoryDelay;
    private String activeArchiveUri;
    private Integer activeDelayBeforeCleaning;
    private Integer activeDelayBeforeAnonymization;
    private Integer activeTrashKeepDelay;
    private Integer activeDocumentsHistoryDelay;

    private Boolean sealAllDocs;
    private Boolean sealAuthorizedForSignedFiles;
    private Boolean smsRequired;
    private Boolean userCanChangePhone;
    private Integer otpValidity;
    private Boolean activeSealAllDocs;
    private Boolean activeSealAuthorizedForSignedFiles;
    private Boolean activeSmsRequired;
    private Boolean activeUserCanChangePhone;
    private Integer activeOtpValidity;

    public Map<String, String> getMappingFiltersGroups() {
        return mappingFiltersGroups;
    }

    public void setMappingFiltersGroups(Map<String, String> mappingFiltersGroups) {
        this.mappingFiltersGroups = mappingFiltersGroups;
    }

    public Map<String, String> getMappingGroupsRoles() {
        return mappingGroupsRoles;
    }

    public void setMappingGroupsRoles(Map<String, String> mappingGroupsRoles) {
        this.mappingGroupsRoles = mappingGroupsRoles;
    }

    public Map<String, String> getGroupMappingSpel() {
        return groupMappingSpel;
    }

    public void setGroupMappingSpel(Map<String, String> groupMappingSpel) {
        this.groupMappingSpel = groupMappingSpel;
    }

    public Map<String, String> getRuntimeLdapFiltersGroups() {
        return runtimeLdapFiltersGroups;
    }

    public void setRuntimeLdapFiltersGroups(Map<String, String> runtimeLdapFiltersGroups) {
        this.runtimeLdapFiltersGroups = runtimeLdapFiltersGroups;
    }

    public Map<String, String> getRuntimeMappingGroupsRoles() {
        return runtimeMappingGroupsRoles;
    }

    public void setRuntimeMappingGroupsRoles(Map<String, String> runtimeMappingGroupsRoles) {
        this.runtimeMappingGroupsRoles = runtimeMappingGroupsRoles;
    }

    public Map<String, String> getRuntimeGroupMappingSpel() {
        return runtimeGroupMappingSpel;
    }

    public void setRuntimeGroupMappingSpel(Map<String, String> runtimeGroupMappingSpel) {
        this.runtimeGroupMappingSpel = runtimeGroupMappingSpel;
    }

    public Boolean getHideAutoSign() {
        return hideAutoSign;
    }

    public void setHideAutoSign(Boolean hideAutoSign) {
        this.hideAutoSign = hideAutoSign;
    }

    public Map<String, String> mappingFiltersGroups() {
        return mappingFiltersGroups;
    }

    public Map<String, String> mappingGroupsRoles() {
        return mappingGroupsRoles;
    }

    public Map<String, String> groupMappingSpel() {
        return groupMappingSpel;
    }

    public Boolean hideAutoSign() {
        return hideAutoSign;
    }

    public Boolean getHideWizardWorkflow() {
        return hideWizardWorkflow;
    }

    public void setHideWizardWorkflow(Boolean hideWizardWorkflow) {
        this.hideWizardWorkflow = hideWizardWorkflow;
    }

    public Boolean getActiveHideAutoSign() {
        return activeHideAutoSign;
    }

    public void setActiveHideAutoSign(Boolean activeHideAutoSign) {
        this.activeHideAutoSign = activeHideAutoSign;
    }

    public Boolean getActiveHideWizardWorkflow() {
        return activeHideWizardWorkflow;
    }

    public void setActiveHideWizardWorkflow(Boolean activeHideWizardWorkflow) {
        this.activeHideWizardWorkflow = activeHideWizardWorkflow;
    }

    public Boolean getHideWizard() {
        return hideWizard;
    }

    public void setHideWizard(Boolean hideWizard) {
        this.hideWizard = hideWizard;
    }

    public Boolean getActiveHideWizard() {
        return activeHideWizard;
    }

    public void setActiveHideWizard(Boolean activeHideWizard) {
        this.activeHideWizard = activeHideWizard;
    }

    public Boolean getHideSendSignRequest() {
        return hideSendSignRequest;
    }

    public void setHideSendSignRequest(Boolean hideSendSignRequest) {
        this.hideSendSignRequest = hideSendSignRequest;
    }

    public Boolean getActiveHideSendSignRequest() {
        return activeHideSendSignRequest;
    }

    public void setActiveHideSendSignRequest(Boolean activeHideSendSignRequest) {
        this.activeHideSendSignRequest = activeHideSendSignRequest;
    }

    public String getHideWizardExceptRoles() {
        return hideWizardExceptRoles;
    }

    public void setHideWizardExceptRoles(String hideWizardExceptRoles) {
        this.hideWizardExceptRoles = hideWizardExceptRoles;
    }

    public String getActiveHideWizardExceptRoles() {
        return activeHideWizardExceptRoles;
    }

    public void setActiveHideWizardExceptRoles(String activeHideWizardExceptRoles) {
        this.activeHideWizardExceptRoles = activeHideWizardExceptRoles;
    }

    public String getHideAutoSignExceptRoles() {
        return hideAutoSignExceptRoles;
    }

    public void setHideAutoSignExceptRoles(String hideAutoSignExceptRoles) {
        this.hideAutoSignExceptRoles = hideAutoSignExceptRoles;
    }

    public String getActiveHideAutoSignExceptRoles() {
        return activeHideAutoSignExceptRoles;
    }

    public void setActiveHideAutoSignExceptRoles(String activeHideAutoSignExceptRoles) {
        this.activeHideAutoSignExceptRoles = activeHideAutoSignExceptRoles;
    }

    public String getHideSendSignExceptRoles() {
        return hideSendSignExceptRoles;
    }

    public void setHideSendSignExceptRoles(String hideSendSignExceptRoles) {
        this.hideSendSignExceptRoles = hideSendSignExceptRoles;
    }

    public String getActiveHideSendSignExceptRoles() {
        return activeHideSendSignExceptRoles;
    }

    public void setActiveHideSendSignExceptRoles(String activeHideSendSignExceptRoles) {
        this.activeHideSendSignExceptRoles = activeHideSendSignExceptRoles;
    }

    public Boolean getPdfOnly() {
        return pdfOnly;
    }

    public void setPdfOnly(Boolean pdfOnly) {
        this.pdfOnly = pdfOnly;
    }

    public Integer getHoursBeforeRefreshNotif() {
        return hoursBeforeRefreshNotif;
    }

    public void setHoursBeforeRefreshNotif(Integer hoursBeforeRefreshNotif) {
        this.hoursBeforeRefreshNotif = hoursBeforeRefreshNotif;
    }

    public Boolean getActivePdfOnly() {
        return activePdfOnly;
    }

    public void setActivePdfOnly(Boolean activePdfOnly) {
        this.activePdfOnly = activePdfOnly;
    }

    public Integer getActiveHoursBeforeRefreshNotif() {
        return activeHoursBeforeRefreshNotif;
    }

    public void setActiveHoursBeforeRefreshNotif(Integer activeHoursBeforeRefreshNotif) {
        this.activeHoursBeforeRefreshNotif = activeHoursBeforeRefreshNotif;
    }

    public String getApplicationEmail() {
        return applicationEmail;
    }

    public void setApplicationEmail(String applicationEmail) {
        this.applicationEmail = applicationEmail;
    }

    public String getNamingTemplate() {
        return namingTemplate;
    }

    public void setNamingTemplate(String namingTemplate) {
        this.namingTemplate = namingTemplate;
    }

    public String getNamingTemplateArchive() {
        return namingTemplateArchive;
    }

    public void setNamingTemplateArchive(String namingTemplateArchive) {
        this.namingTemplateArchive = namingTemplateArchive;
    }

    public String getSignedSuffix() {
        return signedSuffix;
    }

    public void setSignedSuffix(String signedSuffix) {
        this.signedSuffix = signedSuffix;
    }

    public String getFileNameSpacesReplaceBy() {
        return fileNameSpacesReplaceBy;
    }

    public void setFileNameSpacesReplaceBy(String fileNameSpacesReplaceBy) {
        this.fileNameSpacesReplaceBy = fileNameSpacesReplaceBy;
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

    public String getActiveApplicationEmail() {
        return activeApplicationEmail;
    }

    public void setActiveApplicationEmail(String activeApplicationEmail) {
        this.activeApplicationEmail = activeApplicationEmail;
    }

    public String getActiveNamingTemplate() {
        return activeNamingTemplate;
    }

    public void setActiveNamingTemplate(String activeNamingTemplate) {
        this.activeNamingTemplate = activeNamingTemplate;
    }

    public String getActiveNamingTemplateArchive() {
        return activeNamingTemplateArchive;
    }

    public void setActiveNamingTemplateArchive(String activeNamingTemplateArchive) {
        this.activeNamingTemplateArchive = activeNamingTemplateArchive;
    }

    public String getActiveSignedSuffix() {
        return activeSignedSuffix;
    }

    public void setActiveSignedSuffix(String activeSignedSuffix) {
        this.activeSignedSuffix = activeSignedSuffix;
    }

    public String getActiveFileNameSpacesReplaceBy() {
        return activeFileNameSpacesReplaceBy;
    }

    public void setActiveFileNameSpacesReplaceBy(String activeFileNameSpacesReplaceBy) {
        this.activeFileNameSpacesReplaceBy = activeFileNameSpacesReplaceBy;
    }

    public Integer getActiveDefaultFontSize() {
        return activeDefaultFontSize;
    }

    public void setActiveDefaultFontSize(Integer activeDefaultFontSize) {
        this.activeDefaultFontSize = activeDefaultFontSize;
    }

    public Float getActiveSignatureExtraLineHeightFactor() {
        return activeSignatureExtraLineHeightFactor;
    }

    public void setActiveSignatureExtraLineHeightFactor(Float activeSignatureExtraLineHeightFactor) {
        this.activeSignatureExtraLineHeightFactor = activeSignatureExtraLineHeightFactor;
    }

    public String getArchiveUri() {
        return archiveUri;
    }

    public void setArchiveUri(String archiveUri) {
        this.archiveUri = archiveUri;
    }

    public Integer getDelayBeforeCleaning() {
        return delayBeforeCleaning;
    }

    public void setDelayBeforeCleaning(Integer delayBeforeCleaning) {
        this.delayBeforeCleaning = delayBeforeCleaning;
    }

    public Integer getDelayBeforeAnonymization() {
        return delayBeforeAnonymization;
    }

    public void setDelayBeforeAnonymization(Integer delayBeforeAnonymization) {
        this.delayBeforeAnonymization = delayBeforeAnonymization;
    }

    public Integer getTrashKeepDelay() {
        return trashKeepDelay;
    }

    public void setTrashKeepDelay(Integer trashKeepDelay) {
        this.trashKeepDelay = trashKeepDelay;
    }

    public Integer getDocumentsHistoryDelay() {
        return documentsHistoryDelay;
    }

    public void setDocumentsHistoryDelay(Integer documentsHistoryDelay) {
        this.documentsHistoryDelay = documentsHistoryDelay;
    }

    public String getActiveArchiveUri() {
        return activeArchiveUri;
    }

    public void setActiveArchiveUri(String activeArchiveUri) {
        this.activeArchiveUri = activeArchiveUri;
    }

    public Integer getActiveDelayBeforeCleaning() {
        return activeDelayBeforeCleaning;
    }

    public void setActiveDelayBeforeCleaning(Integer activeDelayBeforeCleaning) {
        this.activeDelayBeforeCleaning = activeDelayBeforeCleaning;
    }

    public Integer getActiveDelayBeforeAnonymization() {
        return activeDelayBeforeAnonymization;
    }

    public void setActiveDelayBeforeAnonymization(Integer activeDelayBeforeAnonymization) {
        this.activeDelayBeforeAnonymization = activeDelayBeforeAnonymization;
    }

    public Integer getActiveTrashKeepDelay() {
        return activeTrashKeepDelay;
    }

    public void setActiveTrashKeepDelay(Integer activeTrashKeepDelay) {
        this.activeTrashKeepDelay = activeTrashKeepDelay;
    }

    public Integer getActiveDocumentsHistoryDelay() {
        return activeDocumentsHistoryDelay;
    }

    public void setActiveDocumentsHistoryDelay(Integer activeDocumentsHistoryDelay) {
        this.activeDocumentsHistoryDelay = activeDocumentsHistoryDelay;
    }

    public Boolean getSealAllDocs() {
        return sealAllDocs;
    }

    public void setSealAllDocs(Boolean sealAllDocs) {
        this.sealAllDocs = sealAllDocs;
    }

    public Boolean getSealAuthorizedForSignedFiles() {
        return sealAuthorizedForSignedFiles;
    }

    public void setSealAuthorizedForSignedFiles(Boolean sealAuthorizedForSignedFiles) {
        this.sealAuthorizedForSignedFiles = sealAuthorizedForSignedFiles;
    }

    public Boolean getSmsRequired() {
        return smsRequired;
    }

    public void setSmsRequired(Boolean smsRequired) {
        this.smsRequired = smsRequired;
    }

    public Boolean getUserCanChangePhone() {
        return userCanChangePhone;
    }

    public void setUserCanChangePhone(Boolean userCanChangePhone) {
        this.userCanChangePhone = userCanChangePhone;
    }

    public Integer getOtpValidity() {
        return otpValidity;
    }

    public void setOtpValidity(Integer otpValidity) {
        this.otpValidity = otpValidity;
    }

    public Boolean getActiveSealAllDocs() {
        return activeSealAllDocs;
    }

    public void setActiveSealAllDocs(Boolean activeSealAllDocs) {
        this.activeSealAllDocs = activeSealAllDocs;
    }

    public Boolean getActiveSealAuthorizedForSignedFiles() {
        return activeSealAuthorizedForSignedFiles;
    }

    public void setActiveSealAuthorizedForSignedFiles(Boolean activeSealAuthorizedForSignedFiles) {
        this.activeSealAuthorizedForSignedFiles = activeSealAuthorizedForSignedFiles;
    }

    public Boolean getActiveSmsRequired() {
        return activeSmsRequired;
    }

    public void setActiveSmsRequired(Boolean activeSmsRequired) {
        this.activeSmsRequired = activeSmsRequired;
    }

    public Boolean getActiveUserCanChangePhone() {
        return activeUserCanChangePhone;
    }

    public void setActiveUserCanChangePhone(Boolean activeUserCanChangePhone) {
        this.activeUserCanChangePhone = activeUserCanChangePhone;
    }

    public Integer getActiveOtpValidity() {
        return activeOtpValidity;
    }

    public void setActiveOtpValidity(Integer activeOtpValidity) {
        this.activeOtpValidity = activeOtpValidity;
    }
}
