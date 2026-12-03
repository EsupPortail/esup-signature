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
        upgradeService = spy(new UpgradeService(entityManager, globalProperties, signBookRepository,
                appliVersionRepository, buildProperties, mock(FileService.class), mock(FormService.class), signRequestRepository));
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
    void unfinishedChecksumMigrationBlocksMarker() {
        transactionTemplate.executeWithoutResult(status -> appliVersionRepository.save(new AppliVersion("1.37.30")));
        when(signRequestRepository.findCompletedIdsWithoutAuditTrailCheckSum()).thenReturn(List.of(42L));
        assertThatThrownBy(this::start).hasRootCauseMessage("v2.preparation.upgradesRequired");
        assertThat(markerCount()).isZero();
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
}
