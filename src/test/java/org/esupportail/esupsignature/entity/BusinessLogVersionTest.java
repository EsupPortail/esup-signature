package org.esupportail.esupsignature.entity;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BusinessLogVersionTest {

    @Test
    void nullVersionKeepsExistingRequestsAndAuditTrailsInLegacyMode() {
        SignRequest existingRequest = new SignRequest();
        AuditTrail existingTrail = new AuditTrail();

        assertThat(existingRequest.usesStructuredBusinessLog()).isFalse();
        assertThat(existingTrail.isLegacy()).isTrue();
    }

    @Test
    void currentVersionEnablesStructuredModeExplicitly() {
        SignRequest newRequest = new SignRequest();
        newRequest.setBusinessLogVersion(SignRequest.CURRENT_BUSINESS_LOG_VERSION);
        AuditTrail newTrail = new AuditTrail();
        newTrail.setEvidenceVersion(SignRequest.CURRENT_BUSINESS_LOG_VERSION);

        assertThat(newRequest.usesStructuredBusinessLog()).isTrue();
        assertThat(newTrail.isLegacy()).isFalse();
    }
}
