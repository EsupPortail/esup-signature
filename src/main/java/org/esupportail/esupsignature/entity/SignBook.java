package org.esupportail.esupsignature.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import org.esupportail.esupsignature.entity.enums.ActionType;
import org.esupportail.esupsignature.entity.enums.ArchiveStatus;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.springframework.format.annotation.DateTimeFormat;

import java.util.*;
import java.util.stream.Collectors;

@Entity
@JsonIgnoreProperties(value = {"hibernateLazyInitializer", "handler"}, ignoreUnknown = true)
@Table(indexes =  {
        @Index(name = "sign_book_create_by", columnList = "create_by_id"),
        @Index(name = "sign_book_status", columnList = "status"),
        @Index(name = "sign_book_live_workflow", columnList = "live_workflow_id"),
        @Index(name = "idx_sb_create_date", columnList = "create_date"),
        @Index(name = "idx_sb_deleted", columnList = "deleted"),
        @Index(name = "idx_sb_workflow_name", columnList = "workflow_name"),
        @Index(name = "idx_sb_status_deleted", columnList = "status, deleted"),
        @Index(name = "idx_sb_status_deleted_create_date", columnList = "status, deleted, create_date"),
        @Index(name = "idx_sb_create_date_status", columnList = "create_date, status, deleted")
})
public class SignBook {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "hibernate_sequence")
    @SequenceGenerator(name = "hibernate_sequence", allocationSize = 1)
    private Long id;

    @Column(columnDefinition = "TEXT")
    private String subject;

    private String workflowName;

    @ManyToMany
    @JoinTable(name = "sign_book_tags",
            joinColumns = @JoinColumn(name = "sign_book_id"),
            inverseJoinColumns = @JoinColumn(name = "tags_id"),
            uniqueConstraints = @UniqueConstraint(name = "uk_sign_book_tags", columnNames = {"sign_book_id", "tags_id"}),
            indexes = @Index(name = "idx_sign_book_tags_tag", columnList = "tags_id"))
    private List<Tag> tags = new ArrayList<>();

    public List<Tag> getTags() {
        return tags;
    }

    public void setTags(List<Tag> tags) {
        this.tags = tags;
    }

    @OneToMany(mappedBy = "signBook", cascade = CascadeType.DETACH, orphanRemoval = true)
    private Set<Otp> otps = new HashSet<>();

    @Deprecated
    private String name;

    @Deprecated
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @DateTimeFormat(pattern = "dd/MM/yyyy HH:mm")
    private Date createDate;

    @ManyToOne
    private User createBy;

    @ManyToOne
    private User initiateBy;

    @DateTimeFormat(pattern = "dd/MM/yyyy HH:mm")
    private Date expireDate;

    private Boolean deleted;

    @Enumerated(EnumType.STRING)
    private ArchiveStatus archiveStatus;

    @DateTimeFormat(pattern = "dd/MM/yyyy HH:mm")
    private Date updateDate;

    private Date deleteDate;

    private String updateBy;

    @Enumerated(EnumType.STRING)
    private SignRequestStatus status;

    @OneToOne(fetch = FetchType.LAZY, cascade = CascadeType.REMOVE)
    private LiveWorkflow liveWorkflow;

    @JsonIgnore
    @OneToMany(fetch = FetchType.LAZY, cascade = CascadeType.REMOVE)
    @JoinTable(
            indexes = @Index(name = "idx_sign_book_sign_requests_sign_book_id_order", columnList = "sign_book_id, sign_requests_order")
    )
    @OrderColumn
    private List<SignRequest> signRequests = new ArrayList<>();

    @JsonIgnore
    @Transient
    transient String comment;

    @JsonIgnore
    @Transient
    transient Boolean deleteableByCurrentUser;

    @JsonIgnore
    @Transient
    transient Boolean displayNotif;

    @ManyToMany
    private Set<User> viewers = new HashSet<>();

    @ManyToMany
    @JoinTable(
            indexes = @Index(name = "idx_team_sign_book_id", columnList = "sign_book_id")
    )
    private Set<User> team = new HashSet<>();

    @ManyToMany
    @JoinTable(
            indexes = @Index(name = "idx_hided_by_sign_book_id", columnList = "sign_book_id")
    )
    private Set<User> hidedBy = new HashSet<>();

    private Boolean forceAllDocsSign = false;

    @DateTimeFormat(pattern = "dd/MM/yyyy HH:mm")
    private Date endDate;

    private Date lastNotifDate;

    private String lastOtp;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getWorkflowName() {
        return workflowName;
    }

    public void setWorkflowName(String workflowName) {
        this.workflowName = workflowName;
    }

    @Deprecated
    public String getName() {
        return name;
    }

    @Deprecated
    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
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

    public User getInitiateBy() {
        if(initiateBy == null) {
            return createBy;
        }
        return initiateBy;
    }

    public void setInitiateBy(User initiateBy) {
        this.initiateBy = initiateBy;
    }

    public Date getExpireDate() {
        return expireDate;
    }

    public boolean hasExpired() {
        return status == SignRequestStatus.expired
                || (expireDate != null && !expireDate.after(new Date())
                && (status == SignRequestStatus.uploading || status == SignRequestStatus.draft || status == SignRequestStatus.pending));
    }

    public void setExpireDate(Date expireDate) {
        this.expireDate = expireDate;
    }

    public Boolean getDeleted() {
        if(deleted == null) {
            return this.status.equals(SignRequestStatus.deleted);
        }
        return deleted;
    }

    public void setDeleted(Boolean deleted) {
        this.deleted = deleted;
    }

    public ArchiveStatus getArchiveStatus() {
        if(archiveStatus == null) return ArchiveStatus.none;
        return archiveStatus;
    }

    public void setArchiveStatus(ArchiveStatus archiveStatus) {
        this.archiveStatus = archiveStatus;
    }

    public Date getUpdateDate() {
        return updateDate;
    }

    public void setUpdateDate(Date updateDate) {
        this.updateDate = updateDate;
    }

    public void markUpdated(Date date) {
        if (updateDate == null || date.after(updateDate)) {
            updateDate = date;
        }
    }

    public Date getDeleteDate() {
        return deleteDate;
    }

    public void setDeleteDate(Date deleteDate) {
        this.deleteDate = deleteDate;
    }

    public String getUpdateBy() {
        return updateBy;
    }

    public void setUpdateBy(String updateBy) {
        this.updateBy = updateBy;
    }

    public SignRequestStatus getStatus() {
        return status;
    }

    public void setStatus(SignRequestStatus status) {
        if(status.equals(SignRequestStatus.deleted)) {
            this.deleted = true;
        } else {
            this.status = status;
        }
    }

    public LiveWorkflow getLiveWorkflow() {
        return liveWorkflow;
    }

    public void setLiveWorkflow(LiveWorkflow liveWorkflow) {
        this.liveWorkflow = liveWorkflow;
    }

    public boolean hasSignedRecipient(Long userId) {
        if (liveWorkflow == null) {
            return false;
        }
        Set<Long> signedIds = signedRecipientIds();
        List<Recipient> recipients = liveWorkflow.getLiveWorkflowSteps().stream()
                .flatMap(step -> step.getRecipients().stream())
                .filter(recipient -> userId.equals(recipient.getUser().getId()))
                .toList();
        if (liveWorkflow.getCurrentStep() != null) {
            List<Recipient> currentRecipients = liveWorkflow.getCurrentStep().getRecipients().stream()
                    .filter(recipient -> userId.equals(recipient.getUser().getId()))
                    .toList();
            if (!currentRecipients.isEmpty()) {
                recipients = currentRecipients;
            }
        }
        return recipients.stream().anyMatch(recipient -> Boolean.TRUE.equals(recipient.getSigned())
                || signedIds.contains(recipient.getId()));
    }

    public Set<Long> signedRecipientIds() {
        return getSignRequests().stream()
                .flatMap(request -> request.getRecipientHasSigned().entrySet().stream())
                .filter(entry -> entry.getKey() != null && entry.getValue() != null
                        && ActionType.signed.equals(entry.getValue().getActionType()))
                .map(entry -> entry.getKey().getId())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    public List<SignRequest> getSignRequests() {
        return signRequests;
    }

    public void setSignRequests(List<SignRequest> signRequests) {
        this.signRequests = signRequests;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public Boolean getDeleteableByCurrentUser() {
        return deleteableByCurrentUser;
    }

    public void setDeleteableByCurrentUser(Boolean deleteableByCurrentUser) {
        this.deleteableByCurrentUser = deleteableByCurrentUser;
    }

    public Boolean getDisplayNotif() {
        return displayNotif;
    }

    public void setDisplayNotif(Boolean displayNotif) {
        this.displayNotif = displayNotif;
    }

    public Set<User> getViewers() {
        return viewers;
    }

    public void setViewers(Set<User> viewers) {
        this.viewers = viewers;
    }

    public Set<User> getTeam() {
        return team;
    }

    public void setTeam(Set<User> team) {
        this.team = team;
    }

    public Boolean getForceAllDocsSign() {
        return forceAllDocsSign;
    }

    public void setForceAllDocsSign(Boolean forceAllDocsSign) {
        this.forceAllDocsSign = forceAllDocsSign;
    }

    public Set<User> getHidedBy() {
        return hidedBy;
    }

    public void setHidedBy(Set<User> hidedBy) {
        this.hidedBy = hidedBy;
    }

    public Date getEndDate() {
        return endDate;
    }

    public void setEndDate(Date endDate) {
        this.endDate = endDate;
    }

    public Date getLastNotifDate() {
        return lastNotifDate;
    }

    public void setLastNotifDate(Date lastNotifDate) {
        this.lastNotifDate = lastNotifDate;
    }

    public String getLastOtp() {
        return lastOtp;
    }

    public void setLastOtp(String lastOtp) {
        this.lastOtp = lastOtp;
    }

    public List<Comment> getPostits() {
        return signRequests.stream().map(SignRequest::getComments).flatMap(comments -> comments.stream().filter(Comment::getPostit)).collect(Collectors.toList());
    }

    public boolean isEditable() {
        return this.getLiveWorkflow().getCurrentStepNumber() < 2 && getSignRequests().stream()
                .filter(Objects::nonNull)
                .noneMatch(s -> !s.getStatus().equals(SignRequestStatus.pending) && !s.getDeleted() && !s.getStatus().equals(SignRequestStatus.draft) && !s.getStatus().equals(SignRequestStatus.uploading));
    }

}
