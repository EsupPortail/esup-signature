package org.esupportail.esupsignature.dss.service;

import org.esupportail.esupsignature.dss.model.LocalCertificatesChangedEvent;
import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;

import org.esupportail.esupsignature.service.CertificatService;
import org.esupportail.esupsignature.service.UserKeystoreService;
import eu.europa.esig.dss.spi.tsl.TrustedListsCertificateSource;
import eu.europa.esig.dss.spi.validation.CertificateVerifier;
import org.mockito.MockedConstruction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;

import eu.europa.esig.dss.model.x509.CertificateToken;
import eu.europa.esig.dss.spi.x509.CommonTrustedCertificateSource;
import eu.europa.esig.dss.token.DSSPrivateKeyEntry;
import eu.europa.esig.dss.token.Pkcs12SignatureToken;
import org.esupportail.esupsignature.entity.Certificat;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class LocalTrustedCertificateServiceTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(LocalTrustedCertificateService.class);

    private final CommonTrustedCertificateSource source = mock(CommonTrustedCertificateSource.class);
    private final CertificatService certificates = mock(CertificatService.class);
    private final UserKeystoreService keystores = mock(UserKeystoreService.class);
    private final TrustedListsCertificateSource europeanSource = mock(TrustedListsCertificateSource.class);
    private final CertificateVerifier verifier = mock(CertificateVerifier.class);
    private MockedConstruction<CommonTrustedCertificateSource> localSources;

    @BeforeEach
    void mockLocalSources() {
        localSources = mockConstruction(CommonTrustedCertificateSource.class);
    }

    @AfterEach
    void closeLocalSources() {
        localSources.close();
    }

    private final LocalTrustedCertificateService service = new LocalTrustedCertificateService(source, europeanSource, verifier, certificates, keystores);

    @Test
    void trustsConfiguredSealWithoutUserKeystoreService() {
        DSSPrivateKeyEntry entry = mock(DSSPrivateKeyEntry.class);
        CertificateToken certificate = mock(CertificateToken.class);
        when(entry.getCertificate()).thenReturn(certificate);
        when(certificates.getSealCertificats()).thenReturn(List.of(entry));

        new LocalTrustedCertificateService(source, europeanSource, verifier, certificates, null).loadLocalTrustedCertificates();

        verify(localSources.constructed().get(0)).addCertificate(certificate);
        verify(certificates, never()).getAllCertificats();
    }

    @Test
    void trustsEveryStoredKeyAndClosesToken() {
        Certificat stored = new Certificat();
        Pkcs12SignatureToken token = mock(Pkcs12SignatureToken.class);
        DSSPrivateKeyEntry first = mock(DSSPrivateKeyEntry.class);
        DSSPrivateKeyEntry second = mock(DSSPrivateKeyEntry.class);
        CertificateToken firstCertificate = mock(CertificateToken.class);
        CertificateToken secondCertificate = mock(CertificateToken.class);
        when(first.getCertificate()).thenReturn(firstCertificate);
        when(second.getCertificate()).thenReturn(secondCertificate);
        when(certificates.getAllCertificats()).thenReturn(List.of(stored));
        when(certificates.decryptPassword(stored)).thenReturn("test");
        when(keystores.getPkcs12Token(any(), eq("test"))).thenReturn(token);
        when(token.getKeys()).thenReturn(List.of(first, second));

        service.loadLocalTrustedCertificates();

        verify(localSources.constructed().get(0)).addCertificate(firstCertificate);
        verify(localSources.constructed().get(0)).addCertificate(secondCertificate);
        verify(token).close();
        verify(verifier).setTrustedCertSources(europeanSource, source, localSources.constructed().get(0));
    }

    @Test
    void removalReplacesLocalSourceAndPreservesOtherTrustSources() {
        Certificat stored = new Certificat();
        Pkcs12SignatureToken token = mock(Pkcs12SignatureToken.class);
        DSSPrivateKeyEntry entry = mock(DSSPrivateKeyEntry.class);
        CertificateToken certificate = mock(CertificateToken.class);
        when(entry.getCertificate()).thenReturn(certificate);
        when(certificates.getAllCertificats()).thenReturn(List.of(stored), List.of());
        when(certificates.decryptPassword(stored)).thenReturn("test");
        when(keystores.getPkcs12Token(any(), eq("test"))).thenReturn(token);
        when(token.getKeys()).thenReturn(List.of(entry));

        service.loadLocalTrustedCertificates();
        service.onLocalCertificatesChanged(new LocalCertificatesChangedEvent());

        verify(localSources.constructed().get(0)).addCertificate(certificate);
        verifyNoInteractions(localSources.constructed().get(1));
        verify(verifier).setTrustedCertSources(europeanSource, source, localSources.constructed().get(1));
        verifyNoInteractions(source, europeanSource);
    }

    @Test
    void unreadableKeystoreDoesNotPreventLoadingOthers() {
        Certificat unreadable = new Certificat();
        Certificat readable = new Certificat();
        Pkcs12SignatureToken token = mock(Pkcs12SignatureToken.class);
        DSSPrivateKeyEntry entry = mock(DSSPrivateKeyEntry.class);
        CertificateToken certificate = mock(CertificateToken.class);
        when(entry.getCertificate()).thenReturn(certificate);
        when(certificates.getAllCertificats()).thenReturn(List.of(unreadable, readable));
        when(certificates.decryptPassword(unreadable)).thenThrow(new IllegalStateException("test"));
        when(certificates.decryptPassword(readable)).thenReturn("test");
        when(keystores.getPkcs12Token(any(), eq("test"))).thenReturn(token);
        when(token.getKeys()).thenReturn(List.of(entry));

        service.loadLocalTrustedCertificates();

        verify(localSources.constructed().get(0)).addCertificate(certificate);
        verify(token).close();
        verify(verifier).setTrustedCertSources(europeanSource, source, localSources.constructed().get(0));
    }
}
