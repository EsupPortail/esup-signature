package org.esupportail.esupsignature.service;

import eu.europa.esig.dss.model.x509.CertificateToken;
import eu.europa.esig.dss.simplecertificatereport.SimpleCertificateReport;
import eu.europa.esig.dss.spi.validation.CertificateVerifier;
import eu.europa.esig.dss.token.DSSPrivateKeyEntry;
import eu.europa.esig.dss.token.Pkcs12SignatureToken;
import eu.europa.esig.dss.validation.CertificateValidator;
import eu.europa.esig.dss.validation.reports.CertificateReports;
import org.esupportail.esupsignature.dto.ui.global.CertificateDetailsDto;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.User;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class UserKeystoreDetailsTest {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readsCertificateAndChainAndClosesKeystoreEvenWhenRevocationFails(boolean revocationAvailable) throws Exception {
        UserService userService = mock(UserService.class);
        User user = new User();
        user.setKeystore(new Document());
        when(userService.getByEppn("owner")).thenReturn(user);
        UserKeystoreService userKeystoreService = spy(new UserKeystoreService(mock(CertificateVerifier.class), userService));
        Pkcs12SignatureToken pkcs12SignatureToken = mock(Pkcs12SignatureToken.class);
        doReturn(pkcs12SignatureToken).when(userKeystoreService).getPkcs12Token(any(), eq("password"));
        DSSPrivateKeyEntry dssPrivateKeyEntry = mock(DSSPrivateKeyEntry.class);
        CertificateToken certificateToken = mock(CertificateToken.class);
        CertificateToken[] certificateChain = {certificateToken};
        when(pkcs12SignatureToken.getKeys()).thenReturn(List.of(dssPrivateKeyEntry));
        when(dssPrivateKeyEntry.getCertificate()).thenReturn(certificateToken);
        when(dssPrivateKeyEntry.getCertificateChain()).thenReturn(certificateChain);
        CertificateValidator certificateValidator = mock(CertificateValidator.class);
        SimpleCertificateReport simpleCertificateReport = mock(SimpleCertificateReport.class);
        if (revocationAvailable) {
            CertificateReports certificateReports = mock(CertificateReports.class);
            when(certificateValidator.validate()).thenReturn(certificateReports);
            when(certificateReports.getSimpleReport()).thenReturn(simpleCertificateReport);
        } else {
            when(certificateValidator.validate()).thenThrow(new IllegalStateException("unavailable"));
        }
        try (MockedStatic<CertificateValidator> mockedStatic = mockStatic(CertificateValidator.class)) {
            mockedStatic.when(() -> CertificateValidator.fromCertificate(certificateToken)).thenReturn(certificateValidator);
            CertificateDetailsDto certificateDetailsDto = userKeystoreService.getCertificateDetails("owner", "password");
            assertThat(certificateDetailsDto.getCertificateToken()).isSameAs(certificateToken);
            assertThat(certificateDetailsDto.getCertificateChain()).isSameAs(certificateChain);
            if (revocationAvailable) {
                assertThat(certificateDetailsDto.getCertificateReport()).isSameAs(simpleCertificateReport);
            } else {
                assertThat(certificateDetailsDto.getCertificateReport()).isNull();
            }
        }
        verify(pkcs12SignatureToken).close();
    }
}
