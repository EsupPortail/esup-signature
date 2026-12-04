package org.esupportail.esupsignature.dto.projection.jpa;

import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignType;

public interface LiveWorkflowStepProjectionDto {
    Long getId();
    String getDescription();
    Boolean getChangeable();
    SignType getSignType();
    SignLevel getMinSignLevel();
    SignLevel getMaxSignLevel();
    Boolean getAutoSign();
    Boolean getAutoSignStatus();
    Boolean getAllSignToComplete();
    Boolean getMultiSign();
    Boolean getRepeatable();
    Boolean getSealVisa();
}
