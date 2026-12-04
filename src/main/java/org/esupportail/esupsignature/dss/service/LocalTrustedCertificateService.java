package org.esupportail.esupsignature.dss.service;

import eu.europa.esig.dss.spi.x509.CommonTrustedCertificateSource;
import eu.europa.esig.dss.spi.tsl.TrustedListsCertificateSource;
import eu.europa.esig.dss.spi.validation.CertificateVerifier;
import org.esupportail.esupsignature.service.CertificatService;
import org.esupportail.esupsignature.service.UserKeystoreService;
import org.esupportail.esupsignature.dss.model.LocalCertificatesChangedEvent;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.event.TransactionPhase;
import eu.europa.esig.dss.token.DSSPrivateKeyEntry;
import eu.europa.esig.dss.token.Pkcs12SignatureToken;
import org.esupportail.esupsignature.entity.Certificat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LocalTrustedCertificateService {

    private static final Logger logger = LoggerFactory.getLogger(LocalTrustedCertificateService.class);

    private final CommonTrustedCertificateSource trustedCertificateSource;
    private final TrustedListsCertificateSource trustedListSource;
    private final CertificateVerifier certificateVerifier;
    private final CertificatService certificatService;
    private final UserKeystoreService userKeystoreService;

    public LocalTrustedCertificateService(@Qualifier("trustedCertificateSource") CommonTrustedCertificateSource trustedCertificateSource,
                                          TrustedListsCertificateSource trustedListSource,
                                          CertificateVerifier certificateVerifier,
                                          CertificatService certificatService,
                                          @Autowired(required = false) UserKeystoreService userKeystoreService) {
        this.trustedCertificateSource = trustedCertificateSource;
        this.trustedListSource = trustedListSource;
        this.certificateVerifier = certificateVerifier;
        this.certificatService = certificatService;
        this.userKeystoreService = userKeystoreService;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional(readOnly = true)
    public void loadLocalTrustedCertificates() {
        refreshLocalTrustedCertificates();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public void onLocalCertificatesChanged(LocalCertificatesChangedEvent event) {
        refreshLocalTrustedCertificates();
    }

    private synchronized void refreshLocalTrustedCertificates() {
        CommonTrustedCertificateSource localSource = new CommonTrustedCertificateSource();
        for (DSSPrivateKeyEntry entry : certificatService.getSealCertificats()) {
            localSource.addCertificate(entry.getCertificate());
        }
        if (userKeystoreService != null) {
            for (Certificat certificat : certificatService.getAllCertificats()) {
                try (Pkcs12SignatureToken token = userKeystoreService.getPkcs12Token(
                        certificat.getKeystore().getInputStream(), certificatService.decryptPassword(certificat))) {
                    for (DSSPrivateKeyEntry entry : token.getKeys()) {
                        localSource.addCertificate(entry.getCertificate());
                    }
                } catch (Exception e) {
                    logger.warn("{}: {}", certificat.getId(), e.getMessage(), e);
                }
            }
        }
        certificateVerifier.setTrustedCertSources(trustedListSource, trustedCertificateSource, localSource);
    }
}
