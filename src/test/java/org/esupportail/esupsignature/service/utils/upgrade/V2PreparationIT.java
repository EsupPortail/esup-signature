package org.esupportail.esupsignature.service.utils.upgrade;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.AppliVersion;
import org.esupportail.esupsignature.repository.AppliVersionRepository;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.esupportail.esupsignature.service.FormService;
import org.esupportail.esupsignature.service.utils.file.FileService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.info.BuildProperties;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.context.ApplicationContext;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class V2PreparationIT {
    private JdbcTemplate jdbcTemplate;
    private JdbcTemplate admin;
    private String schema;
    private EntityManagerFactory entityManagerFactory;
    private TransactionTemplate transactionTemplate;
    private AppliVersionRepository appliVersionRepository;
    private SignRequestRepository signRequestRepository;
    private UpgradeService upgradeService;
    private V2PreparationService v2PreparationService;
    private GlobalProperties globalProperties;
    private UpgradeService transactionalUpgradeService;
    private FileService fileService;

    @BeforeEach
    void setUp() {
        String url = System.getenv("V2_TEST_JDBC_URL");
        assertThat(url).as("V2_TEST_JDBC_URL must point to a disposable PostgreSQL database").isNotBlank();
        admin = new JdbcTemplate(new DriverManagerDataSource(url));
        schema = "v2_test_" + UUID.randomUUID().toString().replace("-", "");
        admin.execute("CREATE DATABASE " + schema);
        DriverManagerDataSource dataSource = new DriverManagerDataSource(url.replace("/postgres?", "/" + schema + "?"));
        jdbcTemplate = new JdbcTemplate(dataSource);
        LocalContainerEntityManagerFactoryBean factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(dataSource);
        factory.setPackagesToScan("org.esupportail.esupsignature.entity");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "update",
                "hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl"));
        factory.afterPropertiesSet();
        entityManagerFactory = factory.getObject();
        EntityManager entityManager = SharedEntityManagerCreator.createSharedEntityManager(entityManagerFactory);
        appliVersionRepository = new JpaRepositoryFactory(entityManager).getRepository(AppliVersionRepository.class);
        signRequestRepository = mock(SignRequestRepository.class);
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        when(signBookRepository.findAll(any(Pageable.class))).thenReturn(Page.empty());
        globalProperties = new GlobalProperties();
        Properties properties = new Properties();
        properties.setProperty("version", "1.37.35");
        BuildProperties buildProperties = new BuildProperties(properties);
        fileService = mock(FileService.class);
        upgradeService = spy(new UpgradeService(entityManager, globalProperties, signBookRepository,
                appliVersionRepository, buildProperties, fileService, mock(FormService.class), signRequestRepository));
        doNothing().when(upgradeService).checkVersion();
        JpaTransactionManager jpaTransactionManager = new JpaTransactionManager(entityManagerFactory);
        transactionTemplate = new TransactionTemplate(jpaTransactionManager);
        TransactionInterceptor transactionInterceptor = new TransactionInterceptor(jpaTransactionManager,
                new AnnotationTransactionAttributeSource());
        ProxyFactory upgradeProxyFactory = new ProxyFactory(upgradeService);
        upgradeProxyFactory.setProxyTargetClass(true);
        upgradeProxyFactory.addAdvice(transactionInterceptor);
        transactionalUpgradeService = (UpgradeService) upgradeProxyFactory.getProxy();
        ProxyFactory preparationProxyFactory = new ProxyFactory(new V2PreparationService(
                entityManagerFactory, transactionalUpgradeService, buildProperties, jdbcTemplate, new StaticMessageSource()));
        preparationProxyFactory.setProxyTargetClass(true);
        preparationProxyFactory.addAdvice(transactionInterceptor);
        v2PreparationService = (V2PreparationService) preparationProxyFactory.getProxy();
    }

    @AfterEach
    void cleanUp() {
        if (entityManagerFactory != null) {
            entityManagerFactory.close();
        }
        if (admin != null && schema != null) {
            admin.execute("DROP DATABASE " + schema + " WITH (FORCE)");
        }
    }

    private void start() {
        try {
            new MigrationStartupRunner(mock(ApplicationContext.class), globalProperties,
                    transactionalUpgradeService, v2PreparationService).run();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private int markerCount() {
        Integer columns = jdbcTemplate.queryForObject("SELECT count(*) FROM information_schema.columns WHERE table_schema = ? AND table_name = 'appli_version' AND column_name = 'marker_key'", Integer.class, "public");
        if (Integer.valueOf(0).equals(columns)) {
            return 0;
        }
        return jdbcTemplate.queryForObject("SELECT count(*) FROM appli_version WHERE marker_key = ?", Integer.class, V2PreparationService.MARKER_KEY);
    }

    @Test
    void emptyDatabaseIsUpgradedAndPrepared() {
        start();
        assertThat(markerCount()).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT application_version FROM appli_version WHERE marker_key = ?", String.class, V2PreparationService.MARKER_KEY)).isEqualTo("1.37.35");
    }

    @Test
    void existingDatabaseIsUpgradedAndRestartPreservesMarker() {
        transactionTemplate.executeWithoutResult(status -> appliVersionRepository.save(new AppliVersion("1.37.22")));
        start();
        Map<String, Object> initial = jdbcTemplate.queryForMap("SELECT * FROM appli_version");
        start();
        assertThat(jdbcTemplate.queryForMap("SELECT * FROM appli_version")).isEqualTo(initial);
        assertThat(markerCount()).isEqualTo(1);
        assertThat(appliVersionRepository.findAll().iterator().next().getEsupSignatureVersion()).isEqualTo("1.37.30");
    }

    @Test
    void upgradeFailureLeavesNoMarker() throws Exception {
        doThrow(new IllegalStateException("test failure")).when(upgradeService).launch();
        assertThatThrownBy(this::start).hasRootCauseMessage("test failure");
        assertThat(markerCount()).isZero();
    }

    @Test
    void checkedUpgradeFailureRollsBackHistory() throws Exception {
        transactionTemplate.executeWithoutResult(status -> appliVersionRepository.save(new AppliVersion("1.37.22")));
        doThrow(new java.io.IOException("checksum failure")).when(upgradeService).update_1_37_30();
        assertThatThrownBy(this::start).hasRootCauseMessage("checksum failure");
        assertThat(markerCount()).isZero();
        assertThat(appliVersionRepository.findAll().iterator().next().getEsupSignatureVersion()).isEqualTo("1.37.22");
    }

    @Test
    void disabledUpgradeRequiresHistoricalConfirmation() {
        globalProperties.setAutoUpgrade(false);
        transactionTemplate.executeWithoutResult(status -> appliVersionRepository.save(new AppliVersion("1.37.22")));
        assertThatThrownBy(this::start).hasRootCauseMessage("v2.preparation.upgradesRequired");
        assertThat(markerCount()).isZero();
        verify(upgradeService, never()).update_1_37_3();
    }

    @Test
    void disabledUpgradeAcceptsConfirmedHistory() {
        globalProperties.setAutoUpgrade(false);
        transactionTemplate.executeWithoutResult(status -> appliVersionRepository.save(new AppliVersion("1.37.30")));
        start();
        assertThat(markerCount()).isEqualTo(1);
    }

    @Test
    void unfinishedChecksumMigrationAllowsStartupWithoutMarker() {
        transactionTemplate.executeWithoutResult(status -> appliVersionRepository.save(new AppliVersion("1.37.30")));
        org.esupportail.esupsignature.entity.SignRequest signRequest = mock(org.esupportail.esupsignature.entity.SignRequest.class);
        when(signRequest.getAuditTrail()).thenReturn(new org.esupportail.esupsignature.entity.AuditTrail());
        when(signRequestRepository.findCompletedIdsWithoutAuditTrailCheckSum()).thenReturn(List.of(42L));
        when(signRequestRepository.findById(42L)).thenReturn(java.util.Optional.of(signRequest));
        start();
        verify(signRequest).getLastSignedDocument();
        assertThat(markerCount()).isZero();
    }

    @Test
    void explicitPreparationStillRejectsMissingChecksums() {
        transactionTemplate.executeWithoutResult(status -> appliVersionRepository.save(new AppliVersion("1.37.30")));
        when(signRequestRepository.findCompletedIdsWithoutAuditTrailCheckSum()).thenReturn(List.of(42L));
        assertThatThrownBy(v2PreparationService::prepare).hasMessage("v2.preparation.upgradesRequired");
        assertThat(markerCount()).isZero();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"1.37.22", "1.37.30"})
    void documentReadFailureAllowsStartupWithoutPreparingV2(String historyVersion) throws Exception {
        transactionTemplate.executeWithoutResult(status -> appliVersionRepository.save(new AppliVersion(historyVersion)));
        org.esupportail.esupsignature.entity.AuditTrail auditTrail = new org.esupportail.esupsignature.entity.AuditTrail();
        org.esupportail.esupsignature.entity.SignRequest signRequest = mock(org.esupportail.esupsignature.entity.SignRequest.class);
        org.esupportail.esupsignature.entity.Document document = mock(org.esupportail.esupsignature.entity.Document.class);
        when(signRequestRepository.findCompletedIdsWithoutAuditTrailCheckSum()).thenReturn(List.of(42L));
        when(signRequestRepository.findById(42L)).thenReturn(java.util.Optional.of(signRequest));
        when(signRequest.getAuditTrail()).thenReturn(auditTrail);
        when(signRequest.getLastSignedDocument()).thenReturn(document);
        when(document.getInputStream()).thenAnswer(invocation -> new java.io.ByteArrayInputStream(new byte[]{1, 2, 3}));
        when(fileService.getFileChecksum(any(java.io.InputStream.class))).thenThrow(new java.io.IOException());

        start();

        assertThat(auditTrail.getDocumentCheckSum()).isNull();
        assertThat(markerCount()).isZero();
        assertThat(appliVersionRepository.findAll().iterator().next().getEsupSignatureVersion()).isEqualTo("1.37.30");
        verify(fileService, atLeastOnce()).getFileChecksum(any(java.io.InputStream.class));
        assertThatThrownBy(v2PreparationService::prepare).hasMessage("v2.preparation.upgradesRequired");
    }

    @Test
    void invalidHibernateSchemaBlocksMarker() {
        globalProperties.setAutoUpgrade(false);
        jdbcTemplate.execute("ALTER TABLE appli_version DROP COLUMN stop_check_seal_certificat");
        assertThatThrownBy(this::start).hasStackTraceContaining("Schema validation:");
        assertThat(markerCount()).isZero();
    }

    @Test
    void failureDuringMarkerDdlRollsBackColumns() {
        transactionTemplate.executeWithoutResult(status -> appliVersionRepository.save(new AppliVersion("1.37.30")));
        jdbcTemplate.execute("ALTER TABLE appli_version ADD COLUMN prepared_at TEXT");
        assertThatThrownBy(this::start).hasRootCauseMessage("v2.preparation.invalidStructure");
        assertThat(markerCount()).isZero();
    }
    @Test
    void restoredDocumentIsRetriedAfterRecordedUpgradeOnNextStartup() throws Exception {
        transactionTemplate.executeWithoutResult(status -> appliVersionRepository.save(new AppliVersion("1.37.30")));
        org.esupportail.esupsignature.entity.AuditTrail auditTrail = new org.esupportail.esupsignature.entity.AuditTrail();
        org.esupportail.esupsignature.entity.SignRequest signRequest = mock(org.esupportail.esupsignature.entity.SignRequest.class);
        org.esupportail.esupsignature.entity.Document document = mock(org.esupportail.esupsignature.entity.Document.class);
        when(signRequestRepository.findCompletedIdsWithoutAuditTrailCheckSum()).thenAnswer(invocation -> {
            if (auditTrail.getDocumentCheckSum() == null) {
                return List.of(42L);
            }
            return List.of();
        });
        when(signRequestRepository.findById(42L)).thenReturn(java.util.Optional.of(signRequest));
        when(signRequest.getAuditTrail()).thenReturn(auditTrail);
        when(signRequest.getLastSignedDocument()).thenReturn(document);
        when(document.getInputStream()).thenReturn(null);
        start();
        assertThat(markerCount()).isZero();
        when(document.getId()).thenReturn(43L);
        when(document.getInputStream()).thenAnswer(invocation -> new java.io.ByteArrayInputStream(new byte[]{1, 2, 3}));
        when(fileService.getFileChecksum(any(java.io.InputStream.class))).thenReturn("recovered-checksum");
        start();
        assertThat(auditTrail.getDocumentCheckSum()).isEqualTo("recovered-checksum");
        assertThat(markerCount()).isEqualTo(1);
        verify(upgradeService, times(2)).update_1_37_30();
    }

    @Test
    void disabledUpgradeDoesNotRetryChecksums() throws Exception {
        globalProperties.setAutoUpgrade(false);
        transactionTemplate.executeWithoutResult(status -> appliVersionRepository.save(new AppliVersion("1.37.30")));
        when(signRequestRepository.findCompletedIdsWithoutAuditTrailCheckSum()).thenReturn(List.of(42L));
        start();
        verify(upgradeService, never()).resumeAuditChecksums();
        assertThat(markerCount()).isZero();
    }

    @Test
    void ambiguousHistoryBlocksBeforeAnyUpgradeOrMarker() throws Exception {
        transactionTemplate.executeWithoutResult(status -> {
            appliVersionRepository.save(new AppliVersion("1.37.22"));
            appliVersionRepository.save(new AppliVersion("1.37.30"));
        });
        assertThatThrownBy(this::start).hasStackTraceContaining("Plusieurs lignes appli_version");
        verify(upgradeService, never()).update_1_37_30();
        assertThat(markerCount()).isZero();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"1.37.34", "2.0.0", "unknown", "1.37.99999999999999999999999"})
    void unsupportedBuildVersionCannotCreateMarker(String version) {
        transactionTemplate.executeWithoutResult(status -> appliVersionRepository.save(new AppliVersion("1.37.30")));
        Properties properties = new Properties();
        properties.setProperty("version", version);
        // BuildProperties is immutable: use a dedicated service instance for version validation.
        V2PreparationService preparationService = new V2PreparationService(entityManagerFactory,
                transactionalUpgradeService, new BuildProperties(properties), jdbcTemplate, new StaticMessageSource());
        assertThatThrownBy(preparationService::prepare).hasMessage("v2.preparation.versionRequired");
        assertThat(markerCount()).isZero();
    }

}
