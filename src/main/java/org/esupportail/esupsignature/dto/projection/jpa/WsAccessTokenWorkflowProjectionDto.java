package org.esupportail.esupsignature.dto.projection.jpa;

public interface WsAccessTokenWorkflowProjectionDto {
    Long getId();
    String getAppName();
    String getToken();
    Long getWorkflowId();
    String getWorkflowDescription();
}
