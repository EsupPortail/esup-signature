package org.esupportail.esupsignature.service.security.oauth;

import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import org.esupportail.esupsignature.config.datasource.MigrationTestSupport;
import org.esupportail.esupsignature.config.security.oidc.OidcUserProperties;
import org.esupportail.esupsignature.entity.Field;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.exception.EsupSignatureUserException;
import org.esupportail.esupsignature.repository.UserRepository;
import org.esupportail.esupsignature.service.interfaces.extvalue.ExtValueService;
import org.esupportail.esupsignature.service.interfaces.extvalue.impl.OidcExtValue;
import org.esupportail.esupsignature.service.interfaces.prefill.impl.DefaultPreFill;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Statement;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

@Execution(ExecutionMode.SAME_THREAD)
class OidcAttributePersistenceTest {
    private static StandardServiceRegistry standardServiceRegistry;
    private static SessionFactory sessionFactory;
    private UserRepository repository;
    private TransactionTemplate transaction;
    private OidcAttributeService profiles;
    private Long legacyId;

    @BeforeAll
    static void setUpSessionFactory() throws Exception {
        standardServiceRegistry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.connection.driver_class", "org.hsqldb.jdbc.JDBCDriver")
                .applySetting("hibernate.connection.url", "jdbc:hsqldb:mem:" + UUID.randomUUID() + ";sql.syntax_pgs=true")
                .applySetting("hibernate.connection.username", "SA")
                .applySetting("hibernate.connection.password", "")
                .applySetting("hibernate.hbm2ddl.auto", "create-drop")
                .applySetting("hibernate.hbm2ddl.halt_on_error", "true")
                .applySetting("hibernate.implicit_naming_strategy", "org.springframework.boot.hibernate.SpringImplicitNamingStrategy")
                .applySetting("hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl")
                .applySetting("hibernate.cache.use_second_level_cache", "false").build();
        MetadataSources sources = new MetadataSources(standardServiceRegistry);
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        for (org.springframework.beans.factory.config.BeanDefinition bean : scanner.findCandidateComponents("org.esupportail.esupsignature.entity")) {
            sources.addAnnotatedClass(Class.forName(bean.getBeanClassName()));
        }
        sessionFactory = sources.buildMetadata().buildSessionFactory();
    }

    @BeforeEach
    void setUp() {
        // Keep sequences continuous: Hibernate retains preallocated identifier ranges.
        sessionFactory.inSession(session -> session.doWork(connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("TRUNCATE SCHEMA PUBLIC CONTINUE IDENTITY AND COMMIT");
            }
        }));
        sessionFactory.getStatistics().clear();
        EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(sessionFactory);
        JpaTransactionManager manager = new JpaTransactionManager(sessionFactory);
        transaction = new TransactionTemplate(manager);
        repository = new JpaRepositoryFactory(em).getRepository(UserRepository.class);
        OidcUserProperties properties = new OidcUserProperties();
        properties.setAttributesEnabled(true);
        OidcUserProperties.Service service = new OidcUserProperties.Service();
        service.setAttributesClaims(Map.of("nom", "surname", "prenom", "given_name", "department", "department", "groups", "groups"));
        properties.getServices().put("campus", service);
        OidcUserProperties.Service association = new OidcUserProperties.Service();
        association.setAttributesClaims(Map.of("titre", "position"));
        properties.getServices().put("association", association);
        StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("oidc.identityConflict", Locale.getDefault(), "identity conflict");
        ProxyFactory proxy = new ProxyFactory(new OidcAttributeService(repository, properties, messages));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        profiles = (OidcAttributeService) proxy.getProxy();
        // Insert the AFPI layout directly, independently of the new Hibernate mapping.
        transaction.executeWithoutResult(status -> {
            em.createNativeQuery("insert into user_account (id, eppn, email, user_type, name, firstname) values (900, 'legacy@example.org', 'legacy@example.org', 'oidc', 'Ancien', 'Profil')").executeUpdate();
            em.createNativeQuery("insert into user_oidc_attributes (user_id, attribute_key, attribute_value) values (900, 'titre', 'Responsable')").executeUpdate();
        });
        legacyId = 900L;
    }

    @Test
    void personalPropertiesMigrationPersistsSeveralKeysIndependentlyOfOidc() throws Exception {
        String migration = MigrationTestSupport.section("personal_properties")
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        transaction.executeWithoutResult(status -> {
            EntityManager em = SharedEntityManagerCreator.createSharedEntityManager(sessionFactory);
            em.createNativeQuery("DROP TABLE user_personal_properties").executeUpdate();
            em.createNativeQuery(migration).executeUpdate();
            em.createNativeQuery(migration).executeUpdate();
            User user = repository.findByEppn("legacy@example.org").orElseThrow();
            user.getPersonalProperties().put("title", "Director");
            user.getPersonalProperties().put("department", "Research");
            user.getPersonalProperties().put("custom:Service [équipe]", "Informatique");
        });
        transaction.executeWithoutResult(status -> {
            User user = repository.findByEppn("legacy@example.org").orElseThrow();
            assertThat(user.getPersonalProperties()).containsExactlyInAnyOrderEntriesOf(
                    Map.of("title", "Director", "department", "Research", "custom:Service [équipe]", "Informatique"));
            assertThat(user.getOidcAttributes()).containsEntry("titre", "Responsable");
            user.getPersonalProperties().remove("title");
        });
        transaction.executeWithoutResult(status -> {
            User user = repository.findByEppn("legacy@example.org").orElseThrow();
            assertThat(user.getPersonalProperties()).containsExactlyInAnyOrderEntriesOf(Map.of("department", "Research", "custom:Service [équipe]", "Informatique"));
            assertThat(user.getOidcAttributes()).containsEntry("titre", "Responsable");
        });
    }

    @AfterAll
    static void tearDownSessionFactory() {
        if (sessionFactory != null) sessionFactory.close();
        if (standardServiceRegistry != null) StandardServiceRegistryBuilder.destroy(standardServiceRegistry);
    }

    @Test
    void readsLegacyAttributesAndPreservesIdentityAndMissingValuesDuringUpdates() {
        assertThat(profiles.getAttributes("legacy@example.org")).containsEntry("titre", "Responsable");
        profiles.validateIdentity("legacy@example.org", "legacy@example.org");
        profiles.updateAttributes("campus", "legacy@example.org", Map.of("surname", "Durand", "given_name", "Alice", "department", "Formation", "groups", List.of("a", "b"), "unselected", "not-stored"));
        profiles.updateAttributes("campus", "legacy@example.org", Map.of());
        assertThat(profiles.getAttributes("legacy@example.org"))
                .containsEntry("titre", "Responsable").containsEntry("groups", "a,b").doesNotContainKey("unselected");
        transaction.executeWithoutResult(status -> {
            User user = repository.findByEppn("legacy@example.org").orElseThrow();
            assertThat(user.getId()).isEqualTo(legacyId);
            assertThat(user.getUserType()).isEqualTo(UserType.oidc);
            assertThat(user.getName()).isEqualTo("Ancien");
        });
    }

    @Test
    void usesEachProvidersMappingAndIgnoresOtherClaimsAndProviders() {
        profiles.updateAttributes("unconfigured", "legacy@example.org", Map.of("position", "Ignored"));
        assertThat(profiles.getAttributes("legacy@example.org")).containsEntry("titre", "Responsable");
        profiles.updateAttributes("association", "legacy@example.org", Map.of("position", "Directrice", "surname", "Ignored"));
        assertThat(profiles.getAttributes("legacy@example.org")).containsEntry("titre", "Directrice").doesNotContainKey("nom");
        profiles.updateAttributes("campus", "legacy@example.org", Map.of("surname", "Durand", "position", "Ignored"));
        assertThat(profiles.getAttributes("legacy@example.org")).containsEntry("titre", "Directrice").containsEntry("nom", "Durand");
    }

    @Test
    void rejectsAnIdentityChangeInsteadOfReassigningTheLegacyAccount() {
        assertThatThrownBy(() -> profiles.validateIdentity("different", "legacy@example.org"))
                .isInstanceOf(EsupSignatureUserException.class);
        transaction.executeWithoutResult(status -> assertThat(repository.findById(legacyId).orElseThrow().getEppn()).isEqualTo("legacy@example.org"));
    }

    @Test
    void prefillsMigratedOidcFieldsAndKeepsThemUnchangedWhenDisabled() {
        DefaultPreFill prefill = new DefaultPreFill(new ExtValueService(List.of(new OidcExtValue(profiles))));
        Field field = new Field();
        field.setExtValueServiceName("oidc");
        field.setExtValueType("claims");
        field.setExtValueReturn("titre");
        User user = new User();
        user.setEppn("legacy@example.org");
        assertThat(prefill.getTypes()).containsKey("oidc");
        prefill.preFillFields(List.of(field), user, null);
        assertThat(field.getDefaultValue()).isEqualTo("Responsable");
        DefaultPreFill disabledPrefill = new DefaultPreFill(new ExtValueService(List.of()));
        field.setDefaultValue("valeur existante");
        disabledPrefill.preFillFields(List.of(field), user, null);
        assertThat(disabledPrefill.getTypes()).doesNotContainKey("oidc");
        assertThat(field.getDefaultValue()).isEqualTo("valeur existante");
        assertThat(profiles.getAttributes(user.getEppn())).containsEntry("titre", "Responsable");
    }
}
