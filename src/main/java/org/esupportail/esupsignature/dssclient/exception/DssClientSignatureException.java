package org.esupportail.esupsignature.dssclient.exception;

import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;

import java.io.Serial;
import java.util.List;

public class DssClientSignatureException extends EsupSignatureRuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String errorCode;
    private final String technicalDetail;
    private final Integer failedIndex;
    private final String failedDocumentName;
    private String signatureStatus;
    private List<Integer> finalizedIndexes = List.of();

    public DssClientSignatureException(String errorCode, String userMessage, String technicalDetail) {
        this(errorCode, userMessage, technicalDetail, null, null);
    }

    public DssClientSignatureException(String errorCode, String userMessage, String technicalDetail,
                                       Integer failedIndex, String failedDocumentName) {
        super(userMessage);
        this.errorCode = errorCode;
        this.technicalDetail = technicalDetail;
        this.failedIndex = failedIndex;
        this.failedDocumentName = failedDocumentName;
    }

    public String getSignatureStatus() {
        return signatureStatus;
    }

    public List<Integer> getFinalizedIndexes() {
        return finalizedIndexes;
    }

    public void setSignatureResult(String signatureStatus, List<Integer> finalizedIndexes) {
        this.signatureStatus = signatureStatus;
        this.finalizedIndexes = List.copyOf(finalizedIndexes);
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getTechnicalDetail() {
        return technicalDetail;
    }

    public Integer getFailedIndex() {
        return failedIndex;
    }

    public String getFailedDocumentName() {
        return failedDocumentName;
    }
}
