package org.esupportail.esupsignature.dss.service;

import eu.europa.esig.dss.spi.tsl.TrustedListsCertificateSource;
import eu.europa.esig.dss.spi.validation.CertificateVerifier;
import eu.europa.esig.dss.spi.x509.CommonTrustedCertificateSource;
import org.esupportail.esupsignature.dss.model.LocalCertificatesChangedEvent;
import org.esupportail.esupsignature.service.CertificatService;
import org.esupportail.esupsignature.service.UserKeystoreService;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.mockito.Mockito.*;

class LocalTrustedCertificateTransactionTest {

    @Configuration
    @EnableTransactionManagement
    static class TransactionConfig {
    }

    static class TestTransactionManager extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }
    }

    @Test
    void refreshesOnlyAfterCommitAndIgnoresRollbackAndMissingTransaction() {
        CertificateVerifier verifier = mock(CertificateVerifier.class);
        TestTransactionManager manager = new TestTransactionManager();
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(TransactionConfig.class);
            context.registerBean("transactionManager", TestTransactionManager.class, () -> manager);
            context.registerBean(CertificateVerifier.class, () -> verifier);
            context.registerBean("trustedCertificateSource", CommonTrustedCertificateSource.class, CommonTrustedCertificateSource::new);
            context.registerBean(TrustedListsCertificateSource.class, TrustedListsCertificateSource::new);
            context.getBeanFactory().registerSingleton("certificatService", mock(CertificatService.class));
            context.getBeanFactory().registerSingleton("userKeystoreService", mock(UserKeystoreService.class));
            context.registerBean(LocalTrustedCertificateService.class);
            context.refresh();
            TransactionTemplate transaction = new TransactionTemplate(manager);

            context.publishEvent(new LocalCertificatesChangedEvent());
            transaction.executeWithoutResult(status -> {
                context.publishEvent(new LocalCertificatesChangedEvent());
                verifyNoInteractions(verifier);
                status.setRollbackOnly();
            });
            verifyNoInteractions(verifier);

            transaction.executeWithoutResult(status -> {
                context.publishEvent(new LocalCertificatesChangedEvent());
                verifyNoInteractions(verifier);
            });
            verify(verifier).setTrustedCertSources(any(TrustedListsCertificateSource.class),
                    any(CommonTrustedCertificateSource.class), any(CommonTrustedCertificateSource.class));
        }
    }
}
