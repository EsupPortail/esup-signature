package org.esupportail.esupsignature.dto.audit;

import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;

import java.util.Date;

/** Canonical data transferred to the business log collector. */
public class BusinessLogEventDto {

    private String eventId;
    private int eventVersion;
    private BusinessActionType eventType;
    private String scopeType;
    private Long signRequestId;
    private String signRequestToken;
    private String subject;
    private String workflowName;
    private Date occurredAt;
    private String actorEppn;
    private String recipientEppn;
    private String action;
    private SignRequestStatus initialStatus;
    private SignRequestStatus finalStatus;
    private String outcome;
    private String returnCode;
    private String comment;
    private Integer pageNumber;
    private Integer posX;
    private Integer posY;
    private Integer stepNumber;
    private SignatureEvidenceDto signatureEvidence;

    public BusinessLogEventDto() {
    }

    public BusinessLogEventDto(String eventId, int eventVersion, BusinessActionType eventType, String scopeType,
                               Long signRequestId, String signRequestToken, String subject, String workflowName,
                               Date occurredAt, String actorEppn, String recipientEppn, String action,
                               SignRequestStatus initialStatus, SignRequestStatus finalStatus, String outcome,
                               String returnCode, String comment, Integer pageNumber, Integer posX, Integer posY,
                               Integer stepNumber, SignatureEvidenceDto signatureEvidence) {
        this.eventId = eventId;
        this.eventVersion = eventVersion;
        this.eventType = eventType;
        this.scopeType = scopeType;
        this.signRequestId = signRequestId;
        this.signRequestToken = signRequestToken;
        this.subject = subject;
        this.workflowName = workflowName;
        this.occurredAt = occurredAt;
        this.actorEppn = actorEppn;
        this.recipientEppn = recipientEppn;
        this.action = action;
        this.initialStatus = initialStatus;
        this.finalStatus = finalStatus;
        this.outcome = outcome;
        this.returnCode = returnCode;
        this.comment = comment;
        this.pageNumber = pageNumber;
        this.posX = posX;
        this.posY = posY;
        this.stepNumber = stepNumber;
        this.signatureEvidence = signatureEvidence;
    }

    public String getEventId() { return eventId; }
    public void setEventId(String eventId) { this.eventId = eventId; }
    public int getEventVersion() { return eventVersion; }
    public void setEventVersion(int eventVersion) { this.eventVersion = eventVersion; }
    public BusinessActionType getEventType() { return eventType; }
    public void setEventType(BusinessActionType eventType) { this.eventType = eventType; }
    public String getScopeType() { return scopeType; }
    public void setScopeType(String scopeType) { this.scopeType = scopeType; }
    public Long getSignRequestId() { return signRequestId; }
    public void setSignRequestId(Long signRequestId) { this.signRequestId = signRequestId; }
    public String getSignRequestToken() { return signRequestToken; }
    public void setSignRequestToken(String signRequestToken) { this.signRequestToken = signRequestToken; }
    public String getSubject() { return subject; }
    public void setSubject(String subject) { this.subject = subject; }
    public String getWorkflowName() { return workflowName; }
    public void setWorkflowName(String workflowName) { this.workflowName = workflowName; }
    public Date getOccurredAt() { return occurredAt; }
    public void setOccurredAt(Date occurredAt) { this.occurredAt = occurredAt; }
    public String getActorEppn() { return actorEppn; }
    public void setActorEppn(String actorEppn) { this.actorEppn = actorEppn; }
    public String getRecipientEppn() { return recipientEppn; }
    public void setRecipientEppn(String recipientEppn) { this.recipientEppn = recipientEppn; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public SignRequestStatus getInitialStatus() { return initialStatus; }
    public void setInitialStatus(SignRequestStatus initialStatus) { this.initialStatus = initialStatus; }
    public SignRequestStatus getFinalStatus() { return finalStatus; }
    public void setFinalStatus(SignRequestStatus finalStatus) { this.finalStatus = finalStatus; }
    public String getOutcome() { return outcome; }
    public void setOutcome(String outcome) { this.outcome = outcome; }
    public String getReturnCode() { return returnCode; }
    public void setReturnCode(String returnCode) { this.returnCode = returnCode; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
    public Integer getPageNumber() { return pageNumber; }
    public void setPageNumber(Integer pageNumber) { this.pageNumber = pageNumber; }
    public Integer getPosX() { return posX; }
    public void setPosX(Integer posX) { this.posX = posX; }
    public Integer getPosY() { return posY; }
    public void setPosY(Integer posY) { this.posY = posY; }
    public Integer getStepNumber() { return stepNumber; }
    public void setStepNumber(Integer stepNumber) { this.stepNumber = stepNumber; }
    public SignatureEvidenceDto getSignatureEvidence() { return signatureEvidence; }
    public void setSignatureEvidence(SignatureEvidenceDto signatureEvidence) { this.signatureEvidence = signatureEvidence; }
}
