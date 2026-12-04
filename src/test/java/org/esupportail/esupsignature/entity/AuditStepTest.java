package org.esupportail.esupsignature.entity;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AuditStepTest {

    @Test
    void hidesLegacySecretsFromAuthenticationDetails() {
        AuditStep auditStep = new AuditStep();
        Map<String, String> authenticationDetails = new LinkedHashMap<>();
        authenticationDetails.put("name", "user@example.org");
        authenticationDetails.put("registration", "oidc");
        authenticationDetails.put("credential", "legacy-id-token");
        authenticationDetails.put("accessToken", "legacy-access-token");
        authenticationDetails.put("password", "legacy-password");
        auditStep.setAuthenticationDetails(authenticationDetails);

        assertThat(auditStep.getAuthenticationDetails())
                .containsEntry("name", "user@example.org")
                .containsEntry("registration", "oidc")
                .doesNotContainKeys("credential", "accessToken", "password");
        assertThat(auditStep.getPettyPrintAuthenticationDetails())
                .doesNotContain("legacy-id-token", "legacy-access-token", "legacy-password");
    }
}
