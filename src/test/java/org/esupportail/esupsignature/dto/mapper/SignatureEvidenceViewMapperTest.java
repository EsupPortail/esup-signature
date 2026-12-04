package org.esupportail.esupsignature.dto.mapper;

import org.esupportail.esupsignature.dto.audit.SignatureEvidenceViewDto;
import org.esupportail.esupsignature.entity.AuditStep;
import org.esupportail.esupsignature.entity.AuditTrail;
import org.esupportail.esupsignature.entity.Log;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SignatureEvidenceViewMapperTest {

    @Test
    void correlatesStructuredEvidenceWithItsBusinessLog() {
        AuditStep step = new AuditStep();
        step.setEventId("event-1");
        step.setEventVersion(2);
        step.setSignId("S-C22CEFE196FF4617D0AD890A3A88E155308A3CB82CE9E716D5AD8BA5B3F7F970");
        step.setSignLevel("qualified");
        step.setSignatureQualification("QESIG");
        step.setValidationIndication("TOTAL_PASSED");
        step.setPage(2);
        step.setPosX(120);
        step.setPosY(240);
        AuditTrail trail = new AuditTrail();
        trail.setEvidenceVersion(2);
        trail.getAuditSteps().add(step);
        Log log = new Log();
        log.setEventId("event-1");
        log.setStepNumber(4);

        SignatureEvidenceViewDto evidence = SignatureEvidenceViewMapper.map(trail, List.of(log)).get(0);

        assertThat(evidence.legacy()).isFalse();
        assertThat(evidence.stepNumber()).isEqualTo(4);
        assertThat(evidence.signLevelLabel()).isEqualTo("Qualifiée");
        assertThat(evidence.signatureId()).startsWith("S-");
        assertThat(evidence.page()).isEqualTo(2);
    }

    @Test
    void doesNotInventALevelForLegacyCertificateEvidence() {
        AuditStep step = new AuditStep();
        step.setSignId("S-LEGACY");
        AuditTrail trail = new AuditTrail();
        trail.getAuditSteps().add(step);

        SignatureEvidenceViewDto evidence = SignatureEvidenceViewMapper.map(trail, List.of()).get(0);

        assertThat(evidence.legacy()).isTrue();
        assertThat(evidence.signLevel()).isNull();
        assertThat(evidence.signLevelLabel()).isEqualTo("Non déterminé (legacy)");
        assertThat(evidence.signatureId()).isEqualTo("S-LEGACY");
    }

    @Test
    void recognizesTheExplicitLegacySimpleSignatureLabel() {
        AuditStep step = new AuditStep();
        step.setSignId("Signature simple");
        AuditTrail trail = new AuditTrail();
        trail.getAuditSteps().add(step);

        SignatureEvidenceViewDto evidence = SignatureEvidenceViewMapper.map(trail, null).get(0);

        assertThat(evidence.signLevel()).isEqualTo("simple");
        assertThat(evidence.signLevelLabel()).isEqualTo("Simple (legacy)");
        assertThat(evidence.signatureId()).isNull();
    }
}
