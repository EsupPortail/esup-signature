package org.esupportail.esupsignature.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import org.esupportail.esupsignature.entity.enums.ExternalAuth;
import org.esupportail.esupsignature.entity.enums.ShareType;
import org.springframework.format.annotation.DateTimeFormat;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Entity
@JsonIgnoreProperties(value = {"hibernateLazyInitializer", "handler"}, ignoreUnknown = true)
public class Workflow {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "hibernate_sequence")
    @SequenceGenerator(name = "hibernate_sequence", allocationSize = 1)
    private Long id;

    @Column(unique=true)
    private String token;

    private String name;

    private String description;

    @Column(columnDefinition = "TEXT")
    private String message;

    @Column(columnDefinition = "TEXT")
    private String defaultCommentMessage;

    private Boolean disableEmailAlerts = false;

    private String mailFrom;

    private Integer counter;

    @DateTimeFormat(pattern = "dd/MM/yyyy HH:mm")
    private Date createDate;

    @ManyToOne
    private User createBy;

    @DateTimeFormat(pattern = "dd/MM/yyyy HH:mm")
    private Date updateDate;

    private String updateBy;

    @ElementCollection(targetClass = String.class, fetch = FetchType.EAGER)
    private Set<String> roles = new HashSet<>();

    private String managerRole;

    @ElementCollection(targetClass = String.class, fetch = FetchType.EAGER)
    private Set<String> dashboardRoles = new HashSet<>();

    @ElementCollection(targetClass =  ShareType.class, fetch = FetchType.EAGER)
    private Set<ShareType> authorizedShareTypes = new HashSet<>();

    private Boolean publicUsage = false;

    private Boolean scanPdfMetadatas = false;

    private Boolean sendAlertToAllRecipients = false;

    private String documentsSourceUri;

    private Boolean unzip;

    private Boolean forbidDownloadsBeforeEnd = false;

    private Integer nbDaysBeforeExpire;

    private Integer nbDaysBeforeAutoReplay;

    @ElementCollection(targetClass = String.class, fetch = FetchType.EAGER)
    private Set<String> managers = new HashSet<>();

    @ManyToMany(mappedBy = "workflows")
    private Set<WsAccessToken> wsAccessTokens = new HashSet<>();

    @OrderColumn
    @OneToMany(fetch = FetchType.LAZY, cascade = {CascadeType.REMOVE, CascadeType.DETACH})
    private List<WorkflowStep> workflowSteps = new ArrayList<>();

    @OneToMany(cascade = CascadeType.REMOVE)
    private List<Target> targets = new ArrayList<>();

    @ManyToMany
    private List<User> viewers = new ArrayList<>();

    @ManyToMany
    private List<User> sharedToUsers = new ArrayList<>();

    private Boolean fromCode;

    private String namingTemplate;

    private String targetNamingTemplate;

    private Boolean ownerSystem = false;

    private Boolean disableDeleteByCreator = false;

    private Boolean allowDeleteByInitiator = false;

    private Boolean disableUpdateByCreator = false;

    private Boolean authorizeReplayByCreator = false;

    private Boolean sealAtEnd = false;

    private String signRequestParamsDetectionPattern;

    @Transient
    private String messageToDisplay;

    private Boolean externalCanEdit = false;

    private Boolean externalCanEditAttachments = true;

    private Boolean externalCanReaderAttachments = true;

    private Boolean externalCanReaderAnnotations = true;

    private Boolean disableSidebarForExternal = false;

    private Boolean authorizeClone = false;

    @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm")
    private Date startArchiveDate;

    private String archiveTarget;

    @ManyToMany
    private List<Tag> tags = new ArrayList<>();

    private Boolean isFeatured = false;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getTitle() {
        return token;
    }

    @ElementCollection(fetch = FetchType.EAGER)
    @Enumerated(EnumType.STRING)
    public Set<ExternalAuth> externalAuths;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Boolean getDisableEmailAlerts() {
        return disableEmailAlerts;
    }

    public void setDisableEmailAlerts(Boolean disableEmailAlerts) {
        this.disableEmailAlerts = disableEmailAlerts;
    }

    public String getMailFrom() {
        return mailFrom;
    }

    public void setMailFrom(String mailFrom) {
        this.mailFrom = mailFrom;
    }

    public Integer getCounter() {
        return counter;
    }

    public void setCounter(Integer counter) {
        this.counter = counter;
    }

    public Date getCreateDate() {
        return createDate;
    }

    public void setCreateDate(Date createDate) {
        this.createDate = createDate;
    }

    public User getCreateBy() {
        return createBy;
    }

    public void setCreateBy(User createBy) {
        this.createBy = createBy;
    }

    public Date getUpdateDate() {
        return updateDate;
    }

    public void setUpdateDate(Date updateDate) {
        this.updateDate = updateDate;
    }

    public String getUpdateBy() {
        return updateBy;
    }

    public void setUpdateBy(String updateBy) {
        this.updateBy = updateBy;
    }

    public Boolean getPublicUsage() {
        return publicUsage;
    }

    public void setPublicUsage(Boolean publicUsage) {
        this.publicUsage = publicUsage;
    }

    public String getDocumentsSourceUri() {
        return documentsSourceUri;
    }

    public String getProtectedDocumentsSourceUri() {
        if(documentsSourceUri != null) {
            Pattern p = Pattern.compile("[^@]*:\\/\\/[^:]*:([^@]*)@.*?$");
            Matcher m = p.matcher(documentsSourceUri);
            StringBuffer sb = new StringBuffer();
            while (m.find()) {
                m.appendReplacement(sb, m.group(0).replaceFirst(Pattern.quote(m.group(1)), "********"));
            }
            m.appendTail(sb);
            return sb.toString();
        }
        return "";
    }

    public void setDocumentsSourceUri(String documentsSourceUri) {
        this.documentsSourceUri = documentsSourceUri;
    }

    public Boolean getUnzip() {
        return unzip;
    }

    public void setUnzip(Boolean unzip) {
        this.unzip = unzip;
    }

    public List<Target> getTargets() {
        return targets;
    }

    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    public List<Target> getTargetsOrdered() {
        return targets.stream().sorted(Comparator.comparing(Target::getId)).toList();
    }

    public void setTargets(List<Target> targets) {
        this.targets = targets;
    }

    public Set<String> getManagers() {
        return managers;
    }

    public void setManagers(Set<String> managers) {
        this.managers = managers;
    }

    public List<WorkflowStep> getWorkflowSteps() {
        return workflowSteps;
    }

    public void setWorkflowSteps(List<WorkflowStep> workflowSteps) {
        this.workflowSteps = workflowSteps;
    }

    public Set<String> getRoles() {
        return roles;
    }

    public void setRoles(Set<String> roles) {
        this.roles = roles;
    }

    public String getManagerRole() {
        return managerRole;
    }

    public void setManagerRole(String managerRole) {
        this.managerRole = managerRole;
    }

    public Set<String> getDashboardRoles() {
        if(dashboardRoles == null) {
            dashboardRoles = new HashSet<>();
        }
        return dashboardRoles;
    }

    public void setDashboardRoles(Set<String> dashboardRoles) {
        this.dashboardRoles = dashboardRoles;
    }

    public Set<ShareType> getAuthorizedShareTypes() {
        return authorizedShareTypes;
    }

    public void setAuthorizedShareTypes(Set<ShareType> authorizedShareTypes) {
        this.authorizedShareTypes = authorizedShareTypes;
    }

    public Boolean getScanPdfMetadatas() {
        return scanPdfMetadatas;
    }

    public void setScanPdfMetadatas(Boolean scanPdfMetadatas) {
        this.scanPdfMetadatas = scanPdfMetadatas;
    }

    public Boolean getSendAlertToAllRecipients() {
        return Objects.requireNonNullElse(sendAlertToAllRecipients, false);
    }

    public void setSendAlertToAllRecipients(Boolean sendAlertToAllRecipients) {
        this.sendAlertToAllRecipients = sendAlertToAllRecipients;
    }

    public Boolean getFromCode() {
        if(fromCode == null) return false;
        return fromCode;
    }

    public void setFromCode(Boolean fromCode) {
        this.fromCode = fromCode;
    }

    public String getNamingTemplate() {
        return namingTemplate;
    }

    public void setNamingTemplate(String namingTemplate) {
        this.namingTemplate = namingTemplate;
    }

    public String getTargetNamingTemplate() {
        return targetNamingTemplate;
    }

    public void setTargetNamingTemplate(String targetNamingTemplate) {
        this.targetNamingTemplate = targetNamingTemplate;
    }

    public Boolean getOwnerSystem() {
        return ownerSystem;
    }

    public void setOwnerSystem(Boolean ownerSystem) {
        this.ownerSystem = ownerSystem;
    }

    public Boolean getAllowDeleteByInitiator() { return allowDeleteByInitiator; }

    public void setAllowDeleteByInitiator(Boolean allowDeleteByInitiator) { this.allowDeleteByInitiator = allowDeleteByInitiator; }

    public Boolean getDisableDeleteByCreator() {
        return disableDeleteByCreator;
    }

    public void setDisableDeleteByCreator(Boolean disableDeleteByCreator) {
        this.disableDeleteByCreator = disableDeleteByCreator;
    }

    public Boolean getDisableUpdateByCreator() {
        return disableUpdateByCreator;
    }

    public void setDisableUpdateByCreator(Boolean disableUpdateByCreator) {
        this.disableUpdateByCreator = disableUpdateByCreator;
    }

    public Boolean getAuthorizeReplayByCreator() {
        return Objects.requireNonNullElse(authorizeReplayByCreator, false);
    }

    public void setAuthorizeReplayByCreator(Boolean authorizeReplayByCreator) {
        this.authorizeReplayByCreator = authorizeReplayByCreator;
    }

    public List<User> getViewers() {
        return viewers;
    }

    public void setViewers(List<User> viewers) {
        this.viewers = viewers;
    }

    public List<User> getSharedToUsers() {
        return sharedToUsers;
    }

    public void setSharedToUsers(List<User> sharedToUsers) {
        this.sharedToUsers = sharedToUsers;
    }

    public Boolean getSealAtEnd() {
        return sealAtEnd;
    }

    public void setSealAtEnd(Boolean sealAtEnd) {
        this.sealAtEnd = sealAtEnd;
    }

    public String getMessageToDisplay() {
        return messageToDisplay;
    }

    public void setMessageToDisplay(String messageToDisplay) {
        this.messageToDisplay = messageToDisplay;
    }

    public Boolean getForbidDownloadsBeforeEnd() {
        return forbidDownloadsBeforeEnd;
    }

    public void setForbidDownloadsBeforeEnd(Boolean forbidDownloadsBeforeEnd) {
        this.forbidDownloadsBeforeEnd = forbidDownloadsBeforeEnd;
    }

    public String getSignRequestParamsDetectionPattern() {
        return signRequestParamsDetectionPattern;
    }

    public void setSignRequestParamsDetectionPattern(String signRequestParamsDetectionPattern) {
        this.signRequestParamsDetectionPattern = signRequestParamsDetectionPattern;
    }

    public Boolean getExternalCanEdit() {
        if(externalCanEdit == null) {
            return false;
        }
        return externalCanEdit;
    }

    public void setExternalCanEdit(Boolean extrenalCanEdit) {
        this.externalCanEdit = extrenalCanEdit;
    }

    public Boolean getExternalCanEditAttachments() {
        if(externalCanEditAttachments == null) { return false;}
        return externalCanEditAttachments;
    }

    public void setExternalCanEditAttachments(Boolean externalCanEditAttachments) {
        this.externalCanEditAttachments = externalCanEditAttachments;
    }

    public Boolean getExternalCanReaderAttachments() {
        if(externalCanReaderAttachments == null) { return true;}
        return externalCanReaderAttachments;
    }

    public void setExternalCanReaderAttachments(Boolean externalCanReaderAttachments) {
        this.externalCanReaderAttachments = externalCanReaderAttachments;
    }

    public Boolean getExternalCanReaderAnnotations() {
        if(externalCanReaderAnnotations == null) { return true;}
        return externalCanReaderAnnotations;
    }

    public void setExternalCanReaderAnnotations(Boolean externalCanReaderAnnotations) {
        this.externalCanReaderAnnotations = externalCanReaderAnnotations;
    }

    public Boolean getDisableSidebarForExternal() {
        if(disableSidebarForExternal == null) { return false;}
        return disableSidebarForExternal;
    }

    public void setDisableSidebarForExternal(Boolean disableSidebarForExternal) {
        this.disableSidebarForExternal = disableSidebarForExternal;
    }

    public Boolean getAuthorizeClone() {
        if(authorizeClone == null) {
            return false;
        }
        return authorizeClone;
    }

    public void setAuthorizeClone(Boolean authorizeClone) {
        this.authorizeClone = authorizeClone;
    }

    public Date getStartArchiveDate() {
        return startArchiveDate;
    }

    public void setStartArchiveDate(Date startArchiveDate) {
        this.startArchiveDate = startArchiveDate;
    }

    public String getArchiveTarget() {
        return archiveTarget;
    }

    public void setArchiveTarget(String archiveTarget) {
        this.archiveTarget = archiveTarget;
    }

    public Set<ExternalAuth> getExternalAuths() {
        return externalAuths;
    }

    public void setExternalAuths(Set<ExternalAuth> externalAuths) {
        this.externalAuths = externalAuths;
    }

    public List<Tag> getTags() {
        return tags;
    }

    public void setTags(List<Tag> tags) {
        this.tags = tags;
    }

    public Boolean getIsFeatured() {
        if(isFeatured == null) return false;
        return isFeatured;
    }

    public void setIsFeatured(Boolean featured) {
        isFeatured = featured;
    }

    public Integer getNbDaysBeforeExpire() {
        return nbDaysBeforeExpire;
    }

    public void setNbDaysBeforeExpire(Integer nbDaysBeforeExpire) {
        this.nbDaysBeforeExpire = nbDaysBeforeExpire;
    }

    public Integer getNbDaysBeforeAutoReplay() {
        return nbDaysBeforeAutoReplay;
    }

    public void setNbDaysBeforeAutoReplay(Integer nbDaysBeforeAutoReplay) {
        this.nbDaysBeforeAutoReplay = nbDaysBeforeAutoReplay;
    }
    public String getDefaultCommentMessage() {
        return defaultCommentMessage;
    }

    public void setDefaultCommentMessage(String defaultCommentMessage) {
        this.defaultCommentMessage = defaultCommentMessage;
    }

}
