package org.esupportail.esupsignature.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.DynamicUpdate;

import java.util.HashMap;
import java.util.Map;

@Entity
@DynamicUpdate
public class Config {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "hibernate_sequence")
    @SequenceGenerator(name = "hibernate_sequence", allocationSize = 1)
    private Long id;

    @ElementCollection
    @Column(columnDefinition = "TEXT")
    private Map<String, String> mappingFiltersGroups = new HashMap<>();

    @ElementCollection
    @Column(columnDefinition = "TEXT")
    private Map<String, String> mappingGroupsRoles = new HashMap<>();

    @ElementCollection
    @Column(columnDefinition = "TEXT")
    private Map<String, String> groupMappingSpel = new HashMap<>();

    private Boolean hideAutoSign;

    private Boolean hideWizardWorkflow;

    private Boolean hideWizard;
    private Boolean hideSendSignRequest;

    private Boolean pdfOnly;
    private Integer hoursBeforeRefreshNotif;
    // Null inherits configuration, while an empty string overrides the list with no roles.
    @Column(columnDefinition = "TEXT")
    private String hideWizardExceptRoles;

    @Column(columnDefinition = "TEXT")
    private String hideAutoSignExceptRoles;

    @Column(columnDefinition = "TEXT")
    private String hideSendSignExceptRoles;

    @Column(columnDefinition = "TEXT")
    private String applicationEmail;
    @Column(columnDefinition = "TEXT")
    private String namingTemplate;
    @Column(columnDefinition = "TEXT")
    private String namingTemplateArchive;
    @Column(columnDefinition = "TEXT")
    private String signedSuffix;
    @Column(columnDefinition = "TEXT")
    private String fileNameSpacesReplaceBy;
    private Integer defaultFontSize;
    private Float signatureExtraLineHeightFactor;

    @Column(columnDefinition = "TEXT")
    private String archiveUri;
    private Integer delayBeforeCleaning;
    private Integer delayBeforeAnonymization;
    private Integer trashKeepDelay;
    private Integer documentsHistoryDelay;

    private Boolean sealAllDocs;
    private Boolean sealAuthorizedForSignedFiles;
    private Boolean smsRequired;
    private Boolean userCanChangePhone;
    private Integer otpValidity;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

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

    public Boolean getHideAutoSign() {
        return hideAutoSign;
    }

    public void setHideAutoSign(Boolean hideAutoSign) {
        this.hideAutoSign = hideAutoSign;
    }

    public Boolean getHideWizardWorkflow() {
        return hideWizardWorkflow;
    }

    public void setHideWizardWorkflow(Boolean hideWizardWorkflow) {
        this.hideWizardWorkflow = hideWizardWorkflow;
    }

    public Boolean getHideWizard() {
        return hideWizard;
    }

    public void setHideWizard(Boolean hideWizard) {
        this.hideWizard = hideWizard;
    }

    public Boolean getHideSendSignRequest() {
        return hideSendSignRequest;
    }

    public void setHideSendSignRequest(Boolean hideSendSignRequest) {
        this.hideSendSignRequest = hideSendSignRequest;
    }

    public String getHideWizardExceptRoles() {
        return hideWizardExceptRoles;
    }

    public void setHideWizardExceptRoles(String hideWizardExceptRoles) {
        this.hideWizardExceptRoles = hideWizardExceptRoles;
    }

    public String getHideAutoSignExceptRoles() {
        return hideAutoSignExceptRoles;
    }

    public void setHideAutoSignExceptRoles(String hideAutoSignExceptRoles) {
        this.hideAutoSignExceptRoles = hideAutoSignExceptRoles;
    }

    public String getHideSendSignExceptRoles() {
        return hideSendSignExceptRoles;
    }

    public void setHideSendSignExceptRoles(String hideSendSignExceptRoles) {
        this.hideSendSignExceptRoles = hideSendSignExceptRoles;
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
}
