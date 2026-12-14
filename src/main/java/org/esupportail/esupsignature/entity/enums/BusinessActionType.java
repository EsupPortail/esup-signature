package org.esupportail.esupsignature.entity.enums;

/**
 * Stable vocabulary used by structured business logs. Values are persisted by
 * name and must therefore only be appended, never renamed.
 */
public enum BusinessActionType {
    REQUEST_CREATED,
    REQUEST_SENT,
    STEP_CHANGED,
    SIGNATURE_APPLIED,
    VISA_APPLIED,
    REQUEST_REFUSED,
    REQUEST_COMPLETED,
    DOCUMENT_EXPORTED,
    REQUEST_TRASHED,
    REQUEST_DELETED,
    RECIPIENTS_CHANGED,
    COMMENT_ADDED,
    ATTACHMENT_ADDED,
    ATTACHMENT_REMOVED,
    REQUEST_RESTORED,
    DOCUMENT_ANNOTATED,
    DOCUMENT_TRANSMITTED_BY_EMAIL,
    SIGN_BOOK_TRASHED,
    STEP_COMPLETED;

    public String getMessageKey() {
        return "businessactiontype." + name();
    }
}
