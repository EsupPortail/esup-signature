package org.esupportail.esupsignature.service.utils.sign;

import jakarta.persistence.EntityManager;
import org.esupportail.esupsignature.entity.BigFile;
import org.esupportail.esupsignature.entity.Document;
import org.esupportail.esupsignature.service.SignRequestService;
import org.hibernate.LazyInitializationException;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.rowset.serial.SerialBlob;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class NexuSourceFingerprintsTest {
    @Test
    void lazyBlobIsReadAndClosedInsideShortTransaction() throws Exception {
        EmbeddedDatabase database = new EmbeddedDatabaseBuilder().generateUniqueName(true)
                .setType(EmbeddedDatabaseType.HSQL).build();
        Configuration configuration = new Configuration().addAnnotatedClass(BigFile.class);
        configuration.getProperties().put("hibernate.connection.datasource", database);
        configuration.setProperty("hibernate.hbm2ddl.auto", "create-drop");
        try (SessionFactory sessionFactory = configuration.buildSessionFactory()) {
            Long bigFileId;
            try (EntityManager entityManager = sessionFactory.createEntityManager()) {
                entityManager.getTransaction().begin();
                BigFile bigFile = new BigFile();
                bigFile.setBinaryFile(new SerialBlob("abc".getBytes(StandardCharsets.UTF_8)));
                entityManager.persist(bigFile);
                entityManager.getTransaction().commit();
                bigFileId = bigFile.getId();
            }
            // Reproduce the original failure with a real detached Hibernate proxy.
            Document detached = new Document();
            try (EntityManager entityManager = sessionFactory.createEntityManager()) {
                detached.setBigFile(entityManager.getReference(BigFile.class, bigFileId));
            }
            assertThatThrownBy(detached::getInputStream).isInstanceOf(LazyInitializationException.class);

            SignRequestService signRequestService = mock(SignRequestService.class);
            when(signRequestService.getToSignDocuments(1L)).thenAnswer(invocation -> {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                EntityManager entityManager = EntityManagerFactoryUtils.getTransactionalEntityManager(sessionFactory);
                assertThat(entityManager).isNotNull();
                Document document = new Document();
                document.setId(42L);
                document.setFileName("convention.pdf");
                document.setBigFile(entityManager.getReference(BigFile.class, bigFileId));
                return List.of(document);
            });
            NexuService target = new NexuService(null, signRequestService, null, null, null, null, null, null, null);
            ProxyFactory proxyFactory = new ProxyFactory(target);
            proxyFactory.addAdvice(new TransactionInterceptor(new JpaTransactionManager(sessionFactory),
                    new AnnotationTransactionAttributeSource()));
            NexuService service = (NexuService) proxyFactory.getProxy();
            assertThat(service.getSourceFingerprints(1L)).containsExactly(
                    "42|convention.pdf|ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(EntityManagerFactoryUtils.getTransactionalEntityManager(sessionFactory)).isNull();
            // Each later change check opens its own transaction and returns only detached strings.
            assertThat(service.getSourceFingerprints(1L)).hasSize(1);
            verify(signRequestService, times(2)).getToSignDocuments(1L);
        } finally {
            database.shutdown();
        }
    }
}
