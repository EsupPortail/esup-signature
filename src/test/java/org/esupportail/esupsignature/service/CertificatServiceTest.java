package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.ExpectedErrorLogsExtension;
import org.junit.jupiter.api.extension.RegisterExtension;

import org.mockito.InOrder;

import org.springframework.web.multipart.MultipartFile;

import org.esupportail.esupsignature.dss.model.LocalCertificatesChangedEvent;

import org.springframework.context.ApplicationEventPublisher;

import eu.europa.esig.dss.enumerations.CertificateQualification;
import eu.europa.esig.dss.model.DSSException;
import eu.europa.esig.dss.model.x509.CertificateToken;
import eu.europa.esig.dss.token.DSSPrivateKeyEntry;
import eu.europa.esig.dss.token.Pkcs12SignatureToken;
import eu.europa.esig.dss.validation.CertificateValidator;
import eu.europa.esig.dss.validation.reports.CertificateReports;
import eu.europa.esig.dss.simplecertificatereport.SimpleCertificateReport;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.certificat.SealCertificatProperties;
import org.esupportail.esupsignature.config.sign.SignProperties;
import org.esupportail.esupsignature.dto.ui.global.CertificatViewDto;
import org.esupportail.esupsignature.entity.AppliVersion;
import org.esupportail.esupsignature.entity.Certificat;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.repository.AppliVersionRepository;
import org.esupportail.esupsignature.repository.CertificatRepository;
import org.esupportail.esupsignature.repository.WorkflowStepRepository;
import org.esupportail.esupsignature.service.mail.MailService;
import org.esupportail.esupsignature.service.utils.sign.OpenSCSignatureToken;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class CertificatServiceTest {

    @RegisterExtension
    final ExpectedErrorLogsExtension expectedLogs = new ExpectedErrorLogsExtension(CertificatService.class);

    private CertificatService certificatService;
    private OpenSCSignatureToken openSCSignatureToken;
    private CertificatRepository certificatRepository;
    private SignProperties signProperties;
    private UserKeystoreService userKeystoreService;
    private WorkflowStepRepository workflowStepRepository;
    private ApplicationEventPublisher applicationEventPublisher;

    @BeforeEach
    void setUp() {
        GlobalProperties globalProperties = mock(GlobalProperties.class);
        SealCertificatProperties seal = new SealCertificatProperties(
                "Default", SealCertificatProperties.TokenType.OPENSC, null, null, "1234");
        when(globalProperties.getSealCertificatProperties()).thenReturn(Map.of("default", seal));

        AppliVersionRepository appliVersionRepository = mock(AppliVersionRepository.class);
        when(appliVersionRepository.findAll()).thenReturn(List.of(new AppliVersion("test")));

        certificatRepository = mock(CertificatRepository.class);
        userKeystoreService = mock(UserKeystoreService.class);
        workflowStepRepository = mock(WorkflowStepRepository.class);
        signProperties = new SignProperties();
        applicationEventPublisher = mock(ApplicationEventPublisher.class);
        certificatService = new CertificatService(
                globalProperties,
                signProperties,
                mock(UserService.class),
                userKeystoreService,
                mock(eu.europa.esig.dss.spi.validation.CertificateVerifier.class),
                mock(MailService.class),
                certificatRepository,
                mock(DocumentService.class),
                workflowStepRepository,
                appliVersionRepository, applicationEventPublisher);
        openSCSignatureToken = mock(OpenSCSignatureToken.class);
        ReflectionTestUtils.setField(certificatService, "openSCSignatureToken", openSCSignatureToken);
        certificatService.clearSealCertificatsCache();
    }

    @Test
    void addingCertificatePublishesTrustRefreshAfterSave() throws Exception {
        signProperties.setAes256Key("0123456789abcdef0123456789abcdef");
        MultipartFile upload = mock(MultipartFile.class);
        Pkcs12SignatureToken token = mock(Pkcs12SignatureToken.class);
        CertificateToken certificate = mock(CertificateToken.class, RETURNS_DEEP_STUBS);
        when(upload.getBytes()).thenReturn(new byte[0]);
        when(userKeystoreService.getPkcs12Token(any(), eq("test"))).thenReturn(token);
        when(userKeystoreService.getCertificateToken(token)).thenReturn(certificate);
        when(certificate.getSubject().getPrincipal().getName("CANONICAL")).thenReturn("test");
        CertificatService service = spy(certificatService);
        doReturn("encrypted").when(service).encryptPassword("test");

        service.addCertificat(upload, Set.of(), "test");

        InOrder order = inOrder(certificatRepository, applicationEventPublisher);
        order.verify(certificatRepository).save(any(Certificat.class));
        order.verify(applicationEventPublisher).publishEvent(any(LocalCertificatesChangedEvent.class));
    }

    @Test
    void missingSealCertificateIsCached() throws DSSException {
        when(openSCSignatureToken.getKeys()).thenThrow(new DSSException("token absent"));

        assertThat(certificatService.getSealCertificats()).isEmpty();
        assertThat(certificatService.getSealCertificats()).isEmpty();

        verify(openSCSignatureToken, times(1)).getKeys();
    }

    @Test
    void missingCheckedSealCertificateIsCached() throws DSSException {
        when(openSCSignatureToken.getKeys()).thenThrow(new DSSException("token absent"));

        assertThat(certificatService.getCheckedSealCertificates()).isEmpty();
        assertThat(certificatService.getCheckedSealCertificates()).isEmpty();

        verify(openSCSignatureToken, times(1)).getKeys();
    }

    @Test
    void sealWithoutPrivateKeyIsNotAvailable() {
        when(openSCSignatureToken.getKeys()).thenReturn(List.of());

        assertThat(certificatService.getCheckedSealCertificates()).isEmpty();
        assertThat(certificatService.isSealCertificatAvailable()).isFalse();
        assertThat(certificatService.isSealCertificatAvailable("default")).isFalse();
    }

    @Test
    void qualificationCheckFailureDoesNotHideAvailableSeal() {
        DSSPrivateKeyEntry privateKeyEntry = mock(DSSPrivateKeyEntry.class);
        when(privateKeyEntry.getCertificate()).thenReturn(mock(CertificateToken.class));
        when(openSCSignatureToken.getKeys()).thenReturn(List.of(privateKeyEntry));

        assertThat(certificatService.getCheckedSealCertificates())
                .singleElement()
                .satisfies(seal -> {
                    assertThat(seal.getSealCertificatName()).isEqualTo("default");
                    assertThat(seal.getDssPrivateKeyEntry()).isSameAs(privateKeyEntry);
                    assertThat(seal.eIDasValidity).isFalse();
                });
    }

    @Test
    void missingSealCertificateIsSharedBetweenBothLookups() throws DSSException {
        when(openSCSignatureToken.getKeys()).thenThrow(new DSSException("token absent"));

        assertThat(certificatService.getSealCertificats()).isEmpty();
        assertThat(certificatService.getCheckedSealCertificates()).isEmpty();

        verify(openSCSignatureToken, times(1)).getKeys();
    }

    @Test
    void qualifiedElectronicSignatureCertificateIsAccepted() {
        assertThat(CertificatService.isQualifiedCertificateQualification(CertificateQualification.QCERT_FOR_ESIG_QSCD)).isTrue();
    }

    @Test
    void qualifiedElectronicSealCertificateIsAlsoAccepted() {
        assertThat(CertificatService.isQualifiedCertificateQualification(CertificateQualification.QCERT_FOR_ESEAL_QSCD)).isTrue();
    }

    @Test
    void qualifiedCertificateWithoutQscdIsRejected() {
        assertThat(CertificatService.isQualifiedCertificateQualification(CertificateQualification.QCERT_FOR_ESEAL)).isFalse();
    }

    @Test
    void expiredGroupCertificatesFollowSigningConfiguration() {
        Certificat expired = new Certificat();
        expired.setExpireDate(new Date(0));
        Certificat valid = new Certificat();
        valid.setExpireDate(new Date(System.currentTimeMillis() + 60000));
        CertificatService service = spy(certificatService);
        doReturn(List.of(expired, valid)).when(service).getCertificatByUser("user");

        assertThat(service.getAvailableGroupCertificates("user")).containsExactly(valid);
        signProperties.setSignWithExpiredCertificate(true);
        assertThat(service.getAvailableGroupCertificates("user")).containsExactly(expired, valid);
    }

    @Test
    void expiredSealAvailabilityFollowsSigningConfiguration() {
        CertificateToken certificate = mock(CertificateToken.class);
        when(certificate.getNotAfter()).thenReturn(new Date(0));
        DSSPrivateKeyEntry key = mock(DSSPrivateKeyEntry.class);
        when(key.getCertificate()).thenReturn(certificate);
        SealCertificatProperties seal = new SealCertificatProperties();
        seal.sealCertificatName = "default";
        seal.dssPrivateKeyEntry = key;
        CertificatService service = spy(certificatService);
        doReturn(List.of(seal)).when(service).getCheckedSealCertificates();

        assertThat(service.isSealCertificatAvailable("default")).isFalse();
        signProperties.setSignWithExpiredCertificate(true);
        assertThat(service.isSealCertificatAvailable("default")).isTrue();
    }

    @Test
    void groupCertificateSelectionRespectsRequiredQualification() {
        Certificat advanced = new Certificat();
        advanced.setId(1L);
        Certificat qualified = new Certificat();
        qualified.setId(2L);
        CertificatService service = spy(certificatService);
        doReturn(List.of(advanced, qualified)).when(service).getAvailableGroupCertificates("user");
        doReturn(SignLevel.advanced).when(service).getGroupCertificateSignLevel(advanced);
        doReturn(SignLevel.qualified).when(service).getGroupCertificateSignLevel(qualified);

        assertThat(service.getSigningGroupCertificate("user", SignLevel.advanced)).isSameAs(advanced);
        assertThat(service.getSigningGroupCertificate("user", SignLevel.qualified)).isSameAs(qualified);
    }

    @Test
    void groupCertificateLevelCacheAvoidsReopeningKeystoreAcrossRequests() throws Exception {
        Document keystore = mock(Document.class);
        when(keystore.getId()).thenReturn(30L);
        Certificat certificat = new Certificat();
        certificat.setId(31L);
        certificat.setKeystore(keystore);
        Certificat reloaded = new Certificat();
        reloaded.setId(31L);
        reloaded.setKeystore(keystore);
        Pkcs12SignatureToken token = mock(Pkcs12SignatureToken.class);
        CertificateToken certificate = mock(CertificateToken.class);
        when(userKeystoreService.getPkcs12Token(any(), any())).thenReturn(token);
        when(userKeystoreService.getCertificateToken(token)).thenReturn(certificate);
        CertificatService service = spy(certificatService);
        doReturn("test-password").when(service).decryptPassword(any());
        doReturn(SignLevel.qualified).when(service).getCertificateSignLevel(certificate);

        assertThat(service.getGroupCertificateSignLevel(certificat)).isEqualTo(SignLevel.qualified);
        assertThat(service.getGroupCertificateSignLevel(reloaded)).isEqualTo(SignLevel.qualified);

        verify(userKeystoreService, times(1)).getPkcs12Token(any(), any());
        verify(userKeystoreService, times(1)).getCertificateToken(token);
        verify(keystore, times(1)).getInputStream();
        verify(token, times(1)).close();

        when(certificatRepository.findById(31L)).thenReturn(Optional.of(certificat));
        service.delete(31L);
        verify(applicationEventPublisher).publishEvent(any(LocalCertificatesChangedEvent.class));
        verify(workflowStepRepository).detachCertificat(31L);
        assertThat(service.getGroupCertificateSignLevel(certificat)).isEqualTo(SignLevel.qualified);
        verify(userKeystoreService, times(2)).getPkcs12Token(any(), any());
    }

    @Test
    void replacingGroupKeystoreRecalculatesCertificateLevel() throws Exception {
        Document original = new Document();
        original.setId(30L);
        Document replacement = new Document();
        replacement.setId(32L);
        Certificat certificat = new Certificat();
        certificat.setId(31L);
        certificat.setKeystore(original);
        Pkcs12SignatureToken token = mock(Pkcs12SignatureToken.class);
        CertificateToken certificate = mock(CertificateToken.class);
        when(userKeystoreService.getPkcs12Token(any(), any())).thenReturn(token);
        when(userKeystoreService.getCertificateToken(token)).thenReturn(certificate);
        CertificatService service = spy(certificatService);
        doReturn("test-password").when(service).decryptPassword(certificat);
        doReturn(SignLevel.advanced, SignLevel.qualified).when(service).getCertificateSignLevel(certificate);

        assertThat(service.getGroupCertificateSignLevel(certificat)).isEqualTo(SignLevel.advanced);
        certificat.setKeystore(replacement);
        assertThat(service.getGroupCertificateSignLevel(certificat)).isEqualTo(SignLevel.qualified);
        verify(userKeystoreService, times(2)).getPkcs12Token(any(), any());
    }

    @Test
    void expiredCertificateQualificationFollowsSigningConfiguration() {
        CertificateToken certificate = mock(CertificateToken.class, RETURNS_DEEP_STUBS);
        when(certificate.getDSSId().asXmlId()).thenReturn("expired-qualified");
        when(certificate.getNotAfter()).thenReturn(new Date(0));
        CertificateValidator validator = mock(CertificateValidator.class);
        CertificateReports reports = mock(CertificateReports.class);
        SimpleCertificateReport report = mock(SimpleCertificateReport.class);
        when(validator.validate()).thenReturn(reports);
        when(reports.getSimpleReport()).thenReturn(report);
        when(report.getQualificationAtCertificateIssuance()).thenReturn(CertificateQualification.QCERT_FOR_ESEAL_QSCD);
        when(report.getQualificationAtValidationTime()).thenReturn(CertificateQualification.NA);
        try (MockedStatic<CertificateValidator> factory = mockStatic(CertificateValidator.class)) {
            factory.when(() -> CertificateValidator.fromCertificate(certificate)).thenReturn(validator);
            assertThat(certificatService.getCertificateSignLevel(certificate)).isEqualTo(SignLevel.qualified);
            assertThat(certificatService.getCertificateSignLevel(certificate)).isEqualTo(SignLevel.qualified);
            verify(validator, times(1)).validate();
            assertThat(certificatService.isQualifiedCertificate(certificate, false)).isFalse();
            signProperties.setSignWithExpiredCertificate(true);
            assertThat(certificatService.isQualifiedCertificate(certificate, false)).isTrue();
        }
    }

    @Test
    void certificateViewsContainOnlyDataNeededByTheUi() {
        Document keystore = new Document();
        keystore.setFileName("certificate.p12");
        Certificat certificat = new Certificat();
        certificat.setId(30L);
        certificat.setKeystore(keystore);
        certificat.setRoles(Set.of("ROLE_MANAGER"));
        when(certificatRepository.findAll()).thenReturn(List.of(certificat));

        List<CertificatViewDto> result = certificatService.getAllCertificatViews();

        assertThat(result).singleElement().satisfies(view -> {
            assertThat(view.getId()).isEqualTo(30L);
            assertThat(view.getFileName()).isEqualTo("certificate.p12");
            assertThat(view.getRoles()).containsExactly("ROLE_MANAGER");
        });
    }
}
