package org.esupportail.esupsignature.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.springframework.beans.factory.annotation.Configurable;
import org.springframework.format.annotation.DateTimeFormat;

import java.util.Date;

/**
 * Événement de la chronologie métier d'une demande ou d'un carnet de signatures.
 * Il décrit un fait passé du processus sans porter l'état fonctionnel courant.
 */
@Entity
@Configurable
@Table(indexes = {
        @Index(name = "log_sign_request_id", columnList = "sign_request_id")
})
public class Log {

	@Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "hibernate_sequence")
    @SequenceGenerator(name = "hibernate_sequence", allocationSize = 1)
    private Long id;

    private String signRequestToken;

    @Column(columnDefinition = "TEXT")
    private String subject;

    private String workflowName;

    @DateTimeFormat(pattern = "dd/MM/yyyy - HH:mm")
    private Date logDate;

	private String eppn;

	@Transient
    @JsonIgnore
	private User user;

    @Transient
    @JsonIgnore
    private User userFor;

    private String eppnFor;

	private String action;
	
	private String initialStatus;
	
	private String finalStatus;
	
	private String returnCode;
	
	private String ip = "";

    @Column(columnDefinition = "TEXT")
	private String comment;

    private Integer pageNumber;

    private Integer posX;

    private Integer posY;

    private Integer stepNumber;

	private Long signRequestId;

    private String eventId;

    private Integer eventVersion;

    private String eventType;

    private String scopeType;

    private Date occurredAt;

    private Date recordedAt;

    private String outcome;

    @Column(columnDefinition = "TEXT")
    private String signatureId;

    private String signLevel;

    private String signatureQualification;

    private String validationIndication;

    private String validationSubIndication;

    private String signatureFormat;

    private String certificateId;

    private String documentDigest;

    private String proofIssuer;

    private String digestAlgorithm;

    private String digestScope;

    private Long revisionLength;

    private Integer proofVersion;

    private String operationId;

	public Long getSignRequestId() {
        return this.signRequestId;
    }

    public void setSignRequestId(Long signRequestId) {
        this.signRequestId = signRequestId;
    }

    public String getSignRequestToken() {
        return signRequestToken;
    }

    public void setSignRequestToken(String signRequestToken) {
        this.signRequestToken = signRequestToken;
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

    public Date getLogDate() {
        return this.logDate;
    }

	public void setLogDate(Date logDate) {
        this.logDate = logDate;
    }

	public String getEppn() {
        return this.eppn;
    }

	public void setEppn(String eppn) {
        this.eppn = eppn;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public User getUserFor() {
        return userFor;
    }

    public void setUserFor(User userFor) {
        this.userFor = userFor;
    }

    public String getEppnFor() {
        return eppnFor;
    }

    public void setEppnFor(String eppnFor) {
        this.eppnFor = eppnFor;
    }

    public String getAction() {
        return this.action;
    }

	public void setAction(String action) {
        this.action = action;
    }

	public String getInitialStatus() {
        return this.initialStatus;
    }

	public void setInitialStatus(String initialStatus) {
        this.initialStatus = initialStatus;
    }

	public String getFinalStatus() {
        return this.finalStatus;
    }

	public void setFinalStatus(String finalStatus) {
        this.finalStatus = finalStatus;
    }

	public String getReturnCode() {
        return this.returnCode;
    }

	public void setReturnCode(String returnCode) {
        this.returnCode = returnCode;
    }

	public String getIp() {
        return this.ip;
    }

	public void setIp(String ip) {
        this.ip = ip;
    }

	public String getComment() {
        return this.comment;
    }

	public void setComment(String comment) {
        this.comment = comment;
    }

	public Long getId() {
        return this.id;
    }

	public void setId(Long id) {
        this.id = id;
    }

    public Integer getPageNumber() {
        return pageNumber;
    }

    public void setPageNumber(Integer pageNumber) {
        this.pageNumber = pageNumber;
    }

    public Integer getPosX() {
        return posX;
    }

    public void setPosX(Integer posX) {
        this.posX = posX;
    }

    public Integer getPosY() {
        return posY;
    }

    public void setPosY(Integer posY) {
        this.posY = posY;
    }

    public Integer getStepNumber() {
        return stepNumber;
    }

    public void setStepNumber(Integer stepNumber) {
        this.stepNumber = stepNumber;
    }

    public String getEventId() { return eventId; }
    public void setEventId(String eventId) { this.eventId = eventId; }
    public Integer getEventVersion() { return eventVersion; }
    public void setEventVersion(Integer eventVersion) { this.eventVersion = eventVersion; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }

    @Transient
    public String getEventTypeMessageKey() {
        if (eventType == null) {
            return null;
        }
        try {
            return BusinessActionType.valueOf(eventType).getMessageKey();
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
    @Transient
    public String getActionMessageKey() {
        return "signRequest : Preuve de signature".equals(action)
                ? "signRequestDetails.history.signatureProof" : getEventTypeMessageKey();
    }
    @Transient
    public String getHistoryStatusMessageKey() {
        if (BusinessActionType.STEP_COMPLETED.name().equals(eventType)) {
            return BusinessActionType.STEP_COMPLETED.getMessageKey();
        }
        if (finalStatus != null) {
            return "signbook.status." + finalStatus;
        }
        return null;
    }
    public String getScopeType() { return scopeType; }
    public void setScopeType(String scopeType) { this.scopeType = scopeType; }
    public Date getOccurredAt() { return occurredAt; }
    public void setOccurredAt(Date occurredAt) { this.occurredAt = occurredAt; }
    public Date getRecordedAt() { return recordedAt; }
    public void setRecordedAt(Date recordedAt) { this.recordedAt = recordedAt; }
    public String getOutcome() { return outcome; }
    public void setOutcome(String outcome) { this.outcome = outcome; }
    public String getSignatureId() { return signatureId; }
    public void setSignatureId(String signatureId) { this.signatureId = signatureId; }
    public String getSignLevel() { return signLevel; }
    public void setSignLevel(String signLevel) { this.signLevel = signLevel; }
    public String getSignatureQualification() { return signatureQualification; }
    public void setSignatureQualification(String signatureQualification) { this.signatureQualification = signatureQualification; }
    public String getValidationIndication() { return validationIndication; }
    public void setValidationIndication(String validationIndication) { this.validationIndication = validationIndication; }
    public String getValidationSubIndication() { return validationSubIndication; }
    public void setValidationSubIndication(String validationSubIndication) { this.validationSubIndication = validationSubIndication; }
    public String getSignatureFormat() { return signatureFormat; }
    public void setSignatureFormat(String signatureFormat) { this.signatureFormat = signatureFormat; }
    public String getCertificateId() { return certificateId; }
    public void setCertificateId(String certificateId) { this.certificateId = certificateId; }
    public String getDocumentDigest() { return documentDigest; }
    public void setDocumentDigest(String documentDigest) { this.documentDigest = documentDigest; }
    public String getProofIssuer() { return proofIssuer; }
    public void setProofIssuer(String proofIssuer) { this.proofIssuer = proofIssuer; }
    public String getDigestAlgorithm() { return digestAlgorithm; }
    public void setDigestAlgorithm(String digestAlgorithm) { this.digestAlgorithm = digestAlgorithm; }
    public String getDigestScope() { return digestScope; }
    public void setDigestScope(String digestScope) { this.digestScope = digestScope; }
    public Long getRevisionLength() { return revisionLength; }
    public void setRevisionLength(Long revisionLength) { this.revisionLength = revisionLength; }
    public Integer getProofVersion() { return proofVersion; }
    public void setProofVersion(Integer proofVersion) { this.proofVersion = proofVersion; }
    public String getOperationId() { return operationId; }
    public void setOperationId(String operationId) { this.operationId = operationId; }

}
