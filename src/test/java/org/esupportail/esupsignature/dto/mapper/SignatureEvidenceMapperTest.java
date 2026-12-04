package org.esupportail.esupsignature.dto.mapper;

import eu.europa.esig.dss.diagnostic.CertificateWrapper;
import eu.europa.esig.dss.diagnostic.DiagnosticData;
import eu.europa.esig.dss.diagnostic.SignatureWrapper;
import eu.europa.esig.dss.diagnostic.TimestampWrapper;
import eu.europa.esig.dss.enumerations.Indication;
import eu.europa.esig.dss.enumerations.SignatureLevel;
import eu.europa.esig.dss.enumerations.SignatureQualification;
import eu.europa.esig.dss.simplereport.SimpleReport;
import eu.europa.esig.dss.validation.reports.Reports;
import org.esupportail.esupsignature.dto.audit.SignatureEvidenceDto;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SignatureEvidenceMapperTest {

    @Test
    void correlatesEveryEvidenceFieldWithTheNewSignature() {
        Reports reports = mock(Reports.class);
        SimpleReport simpleReport = mock(SimpleReport.class);
        DiagnosticData diagnosticData = mock(DiagnosticData.class);
        SignatureWrapper signature = mock(SignatureWrapper.class);
        TimestampWrapper timestamp = mock(TimestampWrapper.class);
        CertificateWrapper signCertificate = mock(CertificateWrapper.class);
        CertificateWrapper timestampCertificate = mock(CertificateWrapper.class);
        Date signatureDate = new Date(123456789L);

        when(reports.getSimpleReport()).thenReturn(simpleReport);
        when(reports.getDiagnosticData()).thenReturn(diagnosticData);
        when(simpleReport.getSignatureIdList()).thenReturn(List.of("S-OLD", "S-NEW"));
        when(diagnosticData.getSignatureById("S-NEW")).thenReturn(signature);
        when(signature.getSigningCertificate()).thenReturn(signCertificate);
        when(signCertificate.getId()).thenReturn("C-NEW");
        when(signature.getTimestampList()).thenReturn(List.of(timestamp));
        when(timestamp.getId()).thenReturn("T-NEW");
        when(timestamp.getSigningCertificate()).thenReturn(timestampCertificate);
        when(timestampCertificate.getId()).thenReturn("TC-NEW");
        when(simpleReport.getBestSignatureTime("S-NEW")).thenReturn(signatureDate);
        when(simpleReport.getSignatureQualification("S-NEW")).thenReturn(SignatureQualification.QESIG);
        when(simpleReport.getIndication("S-NEW")).thenReturn(Indication.TOTAL_PASSED);
        when(simpleReport.getSignatureFormat("S-NEW")).thenReturn(SignatureLevel.PAdES_BASELINE_LT);

        SignatureEvidenceDto evidence = SignatureEvidenceMapper.fromReports(reports, Set.of("S-OLD"), "digest");

        assertThat(evidence.getSignatureId()).isEqualTo("S-NEW");
        assertThat(evidence.getTimestampId()).isEqualTo("T-NEW");
        assertThat(evidence.getCertificateId()).isEqualTo("C-NEW");
        assertThat(evidence.getTimestampCertificateId()).isEqualTo("TC-NEW");
        assertThat(evidence.getSignatureDate()).isEqualTo(signatureDate);
        assertThat(evidence.getSignLevel()).isEqualTo(org.esupportail.esupsignature.entity.enums.SignLevel.qualified);
        assertThat(evidence.getQualification()).isEqualTo("QESIG");
        assertThat(evidence.getIndication()).isEqualTo("TOTAL_PASSED");
        assertThat(evidence.getSignatureFormat()).isEqualTo("PAdES_BASELINE_LT");
        assertThat(evidence.getDocumentDigest()).isEqualTo("digest");
    }

    @Test
    void refusesAmbiguousSignatureCorrelation() {
        Reports reports = mock(Reports.class);
        SimpleReport simpleReport = mock(SimpleReport.class);
        when(reports.getSimpleReport()).thenReturn(simpleReport);
        when(reports.getDiagnosticData()).thenReturn(mock(DiagnosticData.class));
        when(simpleReport.getSignatureIdList()).thenReturn(List.of("S-ONE", "S-TWO"));

        assertThatThrownBy(() -> SignatureEvidenceMapper.fromReports(reports, Set.of(), "digest"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exactly one new signature");
    }

    @Test
    void doesNotClaimAQualifiedLevelForIndeterminateQualification() {
        assertThat(SignatureEvidenceMapper.toSignLevel(SignatureQualification.INDETERMINATE_QESIG)).isNull();
        assertThat(SignatureEvidenceMapper.toSignLevel(SignatureQualification.ADESIG))
                .isEqualTo(org.esupportail.esupsignature.entity.enums.SignLevel.advanced);
    }
    @Test
    void reportingTreatsCertificatesAsAdvancedAndPreservesQualified() {
        assertThat(SignatureEvidenceMapper.reportedSignLevel(null, true)).isEqualTo("advanced");
        assertThat(SignatureEvidenceMapper.reportedSignLevel("digital", false)).isEqualTo("advanced");
        assertThat(SignatureEvidenceMapper.reportedSignLevel("qualified", true)).isEqualTo("qualified");
        assertThat(SignatureEvidenceMapper.reportedSignLevel("simple", false)).isEqualTo("simple");
        assertThat(SignatureEvidenceMapper.reportedSignLevel(null, false)).isEqualTo("unknown");
    }

}
