package org.esupportail.esupsignature.dto.projection.jpa;

public interface StepSignLevelProjection {
    Long getSignBookId();
    Integer getStepNumber();
    String getSignLevel();
    Boolean getWithCertificate();
}
