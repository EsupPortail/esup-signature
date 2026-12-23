package org.esupportail.esupsignature.service;

import eu.europa.esig.dss.model.x509.CertificateToken;
import eu.europa.esig.dss.token.DSSPrivateKeyEntry;
import org.esupportail.esupsignature.config.certificat.SealCertificatProperties;
import org.esupportail.esupsignature.web.controller.admin.CertificatController;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class SealCertificateDetailsTest {
    @Test
    void groupDetailsUseTheSameCertificateView() throws Exception {
        CertificatService certificatService = mock(CertificatService.class);
        DSSPrivateKeyEntry dssPrivateKeyEntry = mock(DSSPrivateKeyEntry.class);
        CertificateToken certificateToken = mock(CertificateToken.class);
        when(dssPrivateKeyEntry.getCertificate()).thenReturn(certificateToken);
        when(certificatService.getGroupCertificateEntry(1L)).thenReturn(dssPrivateKeyEntry);
        CertificatController certificatController = new CertificatController(certificatService,
                mock(UserService.class), mock(MessageSource.class));
        ExtendedModelMap extendedModelMap = new ExtendedModelMap();
        assertThat(certificatController.groupDetails(1L, extendedModelMap))
                .isEqualTo("admin/certificats/details :: content");
        assertThat(extendedModelMap.get("certificateToken")).isSameAs(certificateToken);
        when(certificatService.getGroupCertificateEntry(2L)).thenThrow(new java.util.NoSuchElementException());
        assertThatThrownBy(() -> certificatController.groupDetails(2L, new ExtendedModelMap()))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void detailsExposeCertificateAndChainEvenWhenRevocationIsUnavailable() {
        CertificatService certificatService = mock(CertificatService.class);
        SealCertificatProperties sealCertificatProperties = new SealCertificatProperties();
        sealCertificatProperties.sealCertificatName = "default";
        sealCertificatProperties.dssPrivateKeyEntry = mock(DSSPrivateKeyEntry.class);
        CertificateToken certificateToken = mock(CertificateToken.class);
        CertificateToken[] certificateChain = {certificateToken};
        when(sealCertificatProperties.dssPrivateKeyEntry.getCertificate()).thenReturn(certificateToken);
        when(sealCertificatProperties.dssPrivateKeyEntry.getCertificateChain()).thenReturn(certificateChain);
        when(certificatService.getCheckedSealCertificates()).thenReturn(List.of(sealCertificatProperties));
        when(certificatService.getCertificateReport(certificateToken)).thenThrow(new IllegalStateException("unavailable"));
        CertificatController certificatController = new CertificatController(certificatService,
                mock(UserService.class), mock(MessageSource.class));
        ExtendedModelMap extendedModelMap = new ExtendedModelMap();
        assertThat(certificatController.sealDetails("default", extendedModelMap))
                .isEqualTo("admin/certificats/details :: content");
        assertThat(extendedModelMap.get("certificateToken")).isSameAs(certificateToken);
        assertThat(extendedModelMap.get("certificateChain")).isSameAs(certificateChain);
        assertThat(extendedModelMap.get("certificateReport")).isNull();
        assertThatThrownBy(() -> certificatController.sealDetails("unknown", new ExtendedModelMap()))
                .isInstanceOf(ResponseStatusException.class);
        sealCertificatProperties.dssPrivateKeyEntry = null;
        assertThatThrownBy(() -> certificatController.sealDetails("default", new ExtendedModelMap()))
                .isInstanceOf(ResponseStatusException.class);
    }
}
