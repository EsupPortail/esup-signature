package org.esupportail.esupsignature.dto.projection.jpa;

import java.util.Date;

public interface FavoriteUserProjectionDto {
    Long getId();
    String getEmail();
    String getFirstname();
    String getName();
    String getHidedPhone();
    Date getLastUsed();
}
