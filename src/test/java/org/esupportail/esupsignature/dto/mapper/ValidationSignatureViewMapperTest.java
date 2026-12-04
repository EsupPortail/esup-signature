package org.esupportail.esupsignature.dto.mapper;

import eu.europa.esig.dss.enumerations.Indication;
import eu.europa.esig.dss.enumerations.SignatureLevel;
import eu.europa.esig.dss.enumerations.SignatureQualification;
import eu.europa.esig.dss.simplereport.SimpleReport;
import eu.europa.esig.dss.validation.reports.Reports;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureProof;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationResult;
import org.esupportail.esupsignature.dto.validation.SimpleSignatureValidationStatus;
import org.esupportail.esupsignature.dto.validation.ValidationSignatureViewDto;
import org.esupportail.esupsignature.entity.AuditStep;
import org.esupportail.esupsignature.entity.AuditTrail;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ValidationSignatureViewMapperTest {

    @Test
    void aRecordedDigitalSignatureWithoutCurrentValidationIsOnlyHistoricalEvidence() {
        AuditStep step = new AuditStep();
        step.setSignId("S-history");
        step.setFirstname("Alice");
        step.setName("Martin");
        step.setValidationIndication("TOTAL_PASSED");
        AuditTrail audit = new AuditTrail();
        audit.getAuditSteps().add(step);
        audit.getAuditSteps().add(step);

        assertThat(ValidationSignatureViewMapper.map(null, List.of(), audit)).singleElement().satisfies(signature -> {
            assertThat(signature.getSigner()).isEqualTo("Alice Martin");
            assertThat(signature.getStatus()).isEqualTo("WARNING");
            assertThat(signature.getStatusDetail()).isEqualTo("AUDIT_ONLY");
            assertThat(signature.getIndication()).isNull();
        });
    }

    @Test
    void aValidatedDigitalSignatureIsNotDuplicatedByItsAuditEntry() {
        Reports reports = mock(Reports.class);
        SimpleReport simple = mock(SimpleReport.class);
        when(reports.getSimpleReport()).thenReturn(simple);
        when(simple.getSignatureIdList()).thenReturn(List.of("S-1"));
        when(simple.getIndication("S-1")).thenReturn(Indication.TOTAL_PASSED);
        AuditStep step = new AuditStep();
        step.setSignId("S-1");
        AuditTrail audit = new AuditTrail();
        audit.getAuditSteps().add(step);

        assertThat(ValidationSignatureViewMapper.map(reports, List.of(), audit)).singleElement()
                .satisfies(signature -> assertThat(signature.getStatus()).isEqualTo("SUCCESS"));
    }

    @Test
    void mapsAnExternalDigitalSignatureWithoutLocalAuditTrail() {
        Reports reports = mock(Reports.class);
        SimpleReport simpleReport = mock(SimpleReport.class);
        when(reports.getSimpleReport()).thenReturn(simpleReport);
        when(simpleReport.getSignatureIdList()).thenReturn(List.of("S-EXTERNAL"));
        when(simpleReport.getSignedBy("S-EXTERNAL")).thenReturn("External signer");
        when(simpleReport.getIndication("S-EXTERNAL")).thenReturn(Indication.TOTAL_PASSED);
        when(simpleReport.getSignatureFormat("S-EXTERNAL")).thenReturn(SignatureLevel.PAdES_BASELINE_B);
        when(simpleReport.getSignatureQualification("S-EXTERNAL")).thenReturn(SignatureQualification.ADESIG);

        List<ValidationSignatureViewDto> signatures = ValidationSignatureViewMapper.map(
                reports, List.of(), null);

        assertThat(signatures).singleElement().satisfies(signature -> {
            assertThat(signature.getType()).isEqualTo("ADVANCED");
            assertThat(signature.getSigner()).isEqualTo("External signer");
            assertThat(signature.getStatus()).isEqualTo("SUCCESS");
            assertThat(signature.getFormat()).isEqualTo("PAdES_BASELINE_B");
        });
    }

    @Test
    void enrichesASimpleProofWithTheLocalSigner() {
        SimpleSignatureProof proof = new SimpleSignatureProof();
        proof.setProofId("proof-1");
        proof.setIssuer("https://issuer.example.org");
        proof.setDocumentDigest("abc123");
        SimpleSignatureValidationResult result = new SimpleSignatureValidationResult();
        result.setProof(proof);
        result.setStatus(SimpleSignatureValidationStatus.VERIFIED);
        result.setCalculatedDigest("abc123");
        AuditStep auditStep = new AuditStep();
        auditStep.setEventId("proof-1");
        auditStep.setFirstname("Alice");
        auditStep.setName("Martin");
        auditStep.setEmail("alice@example.org");
        auditStep.setSignLevel("simple");
        AuditTrail auditTrail = new AuditTrail();
        auditTrail.getAuditSteps().add(auditStep);

        List<ValidationSignatureViewDto> signatures = ValidationSignatureViewMapper.map(
                null, List.of(result), auditTrail);

        assertThat(signatures).singleElement().satisfies(signature -> {
            assertThat(signature.getType()).isEqualTo("SIMPLE");
            assertThat(signature.getSigner()).isEqualTo("Alice Martin");
            assertThat(signature.getEmail()).isEqualTo("alice@example.org");
            assertThat(signature.getStatus()).isEqualTo("SUCCESS");
        });
    }

    @Test
    void usesTheSignerAttestedInTheSignedRevisionWithoutLocalAuditTrail() {
        SimpleSignatureProof proof = new SimpleSignatureProof();
        proof.setProofId("proof-remote");
        proof.setIssuer("https://issuer.example.org");
        SimpleSignatureValidationResult result = new SimpleSignatureValidationResult();
        result.setProof(proof);
        result.setSigner("Alice Martin");
        result.setEmail("alice@example.org");
        result.setStatus(SimpleSignatureValidationStatus.VERIFIED);

        List<ValidationSignatureViewDto> signatures = ValidationSignatureViewMapper.map(
                null, List.of(result), null);

        assertThat(signatures).singleElement().satisfies(signature -> {
            assertThat(signature.getSigner()).isEqualTo("Alice Martin");
            assertThat(signature.getEmail()).isEqualTo("alice@example.org");
            assertThat(signature.getStatus()).isEqualTo("SUCCESS");
        });
    }

    @Test
    void exposesALegacySimpleAuditStepAsUnverified() {
        AuditStep auditStep = new AuditStep();
        auditStep.setSignId("Signature simple");
        auditStep.setLogin("legacy-user");
        AuditTrail auditTrail = new AuditTrail();
        auditTrail.getAuditSteps().add(auditStep);

        List<ValidationSignatureViewDto> signatures = ValidationSignatureViewMapper.map(
                null, List.of(), auditTrail);

        assertThat(signatures).singleElement().satisfies(signature -> {
            assertThat(signature.getSigner()).isEqualTo("legacy-user");
            assertThat(signature.getStatus()).isEqualTo("WARNING");
            assertThat(signature.getStatusDetail()).isEqualTo("AUDIT_ONLY");
        });
    }
}
