package org.esupportail.esupsignature.dto.projection.jpa;

import org.esupportail.esupsignature.entity.enums.UserType;

public interface WorkflowStepUserProjectionDto {
    Long getStepId();
    Long getId();
    String getEppn();
    String getEmail();
    String getFirstname();
    String getName();
    UserType getUserType();
    String getPhone();
    Long getReplacementId();
    String getReplacementEppn();
    String getReplacementEmail();
    String getReplacementFirstname();
    String getReplacementName();
    UserType getReplacementUserType();
    String getReplacementPhone();
}
