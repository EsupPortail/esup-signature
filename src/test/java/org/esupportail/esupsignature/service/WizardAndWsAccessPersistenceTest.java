package org.esupportail.esupsignature.service;

import org.springframework.context.ApplicationEventPublisher;

import java.util.ArrayList;
import org.esupportail.esupsignature.entity.Document;

import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.config.sign.SignProperties;
import org.esupportail.esupsignature.entity.Certificat;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.repository.CertificatRepository;
import org.esupportail.esupsignature.repository.FormRepository;
import org.esupportail.esupsignature.repository.UserRepository;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.Recipient;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.Target;
import org.esupportail.esupsignature.entity.UserPropertie;
import org.esupportail.esupsignature.dto.ui.global.UiUserLookupDto;
import org.esupportail.esupsignature.dto.ui.global.WsAccessTokenViewDto;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.WorkflowStep;
import org.esupportail.esupsignature.entity.WsAccessToken;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.repository.LiveWorkflowStepRepository;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.esupportail.esupsignature.repository.TargetRepository;
import org.esupportail.esupsignature.repository.UserPropertieRepository;
import org.esupportail.esupsignature.repository.WorkflowRepository;
import org.esupportail.esupsignature.repository.WorkflowStepRepository;
import org.esupportail.esupsignature.repository.WsAccessTokenRepository;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Statement;
import java.util.UUID;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Execution(ExecutionMode.SAME_THREAD)
class WizardAndWsAccessPersistenceTest {

    private static StandardServiceRegistry standardServiceRegistry;
    private static SessionFactory sessionFactory;
    private EntityManager entityManager;
    private JpaTransactionManager transactionManager;
    private TransactionTemplate transaction;
    private SignBookService signBooks;
    private WorkflowService workflows;
    private LiveWorkflowStepService liveSteps;
    private WorkflowStepService steps;
    private WsAccessTokenService tokens;
    private UserPropertieService favorites;
    private JpaRepositoryFactory repositories;

    @BeforeAll
    static void setUpSessionFactory() throws ClassNotFoundException {
        standardServiceRegistry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.connection.driver_class", "org.hsqldb.jdbc.JDBCDriver")
                .applySetting("hibernate.connection.url", "jdbc:hsqldb:mem:" + UUID.randomUUID() + ";sql.syntax_pgs=true")
                .applySetting("hibernate.connection.username", "SA")
                .applySetting("hibernate.connection.password", "")
                .applySetting("hibernate.hbm2ddl.auto", "create-drop")
                .applySetting("hibernate.hbm2ddl.halt_on_error", "true")
                .applySetting("hibernate.implicit_naming_strategy", "org.springframework.boot.hibernate.SpringImplicitNamingStrategy")
                .applySetting("hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.PhysicalNamingStrategySnakeCaseImpl")
                .applySetting("hibernate.generate_statistics", "true")
                .applySetting("hibernate.cache.use_second_level_cache", "false")
                .build();
        MetadataSources sources = new MetadataSources(standardServiceRegistry);
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        for (org.springframework.beans.factory.config.BeanDefinition definition : scanner.findCandidateComponents("org.esupportail.esupsignature.entity")) {
            sources.addAnnotatedClass(Class.forName(definition.getBeanClassName()));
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
        entityManager = SharedEntityManagerCreator.createSharedEntityManager(sessionFactory);
        transactionManager = new JpaTransactionManager(sessionFactory);
        transaction = new TransactionTemplate(transactionManager);
        repositories = new JpaRepositoryFactory(entityManager);

        liveSteps = mock(LiveWorkflowStepService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(liveSteps, "liveWorkflowStepRepository", repositories.getRepository(LiveWorkflowStepRepository.class));
        steps = mock(WorkflowStepService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(steps, "workflowStepRepository", repositories.getRepository(WorkflowStepRepository.class));
        SignBookService signBookTarget = mock(SignBookService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(signBookTarget, "signBookRepository", repositories.getRepository(SignBookRepository.class));
        ReflectionTestUtils.setField(signBookTarget, "liveWorkflowStepService", liveSteps);
        UserService wizardUserService = mock(UserService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(wizardUserService, "userRepository", repositories.getRepository(UserRepository.class));
        ReflectionTestUtils.setField(signBookTarget, "userService", wizardUserService);
        signBooks = transactional(signBookTarget, SignBookService.class);
        WorkflowService workflowTarget = mock(WorkflowService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(workflowTarget, "workflowRepository", repositories.getRepository(WorkflowRepository.class));
        ReflectionTestUtils.setField(workflowTarget, "workflowStepService", steps);
        workflows = transactional(workflowTarget, WorkflowService.class);
        SignRequestService requestTarget = mock(SignRequestService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(requestTarget, "signRequestRepository", repositories.getRepository(SignRequestRepository.class));
        SignRequestService requests = transactional(requestTarget, SignRequestService.class);
        tokens = transactional(new WsAccessTokenService(repositories.getRepository(WsAccessTokenRepository.class), requests, workflows, null), WsAccessTokenService.class);
        UserPropertieService favoriteTarget = new UserPropertieService(
                repositories.getRepository(UserPropertieRepository.class), mock(UserService.class));
        favorites = transactional(favoriteTarget, UserPropertieService.class);
    }

    @AfterAll
    static void tearDownSessionFactory() {
        if (sessionFactory != null) {
            sessionFactory.close();
        }
        if (standardServiceRegistry != null) {
            StandardServiceRegistryBuilder.destroy(standardServiceRegistry);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void anonymizationOnlyLoadsMatchingStepsAndKeepsOtherUsers(boolean rollback) {
        List<Long> ids = transaction.execute(status -> {
            User removed = owner();
            User retained = new User();
            retained.setEppn("retained");
            retained.setEmail("retained@example.invalid");
            entityManager.persist(retained);
            List<Long> stepIds = new java.util.ArrayList<>();
            for (int i = 0; i < 12; i++) {
                WorkflowStep step = new WorkflowStep();
                step.setSignType(SignType.visa);
                step.getUsers().add(retained);
                if (i < 2) {
                    step.getUsers().add(removed);
                }
                entityManager.persist(step);
                stepIds.add(step.getId());
            }
            return stepIds;
        });
        UserService users = mock(UserService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(users, "userRepository", repositories.getRepository(UserRepository.class));
        ReflectionTestUtils.setField(steps, "userService", users);
        WorkflowStepService service = transactional(steps, WorkflowStepService.class);
        sessionFactory.getStatistics().clear();
        transaction.executeWithoutResult(status -> {
            service.anonymize("owner");
            entityManager.flush();
            if (rollback) {
                status.setRollbackOnly();
            }
        });
        assertThat(sessionFactory.getStatistics().getEntityStatistics(WorkflowStep.class.getName()).getLoadCount()).isEqualTo(2);
        transaction.executeWithoutResult(status -> {
            for (int i = 0; i < ids.size(); i++) {
                WorkflowStep step = entityManager.find(WorkflowStep.class, ids.get(i));
                assertThat(step.getUsers()).extracting(User::getEppn).contains("retained");
                if (rollback && i < 2) {
                    assertThat(step.getUsers()).extracting(User::getEppn).contains("owner");
                } else {
                    assertThat(step.getUsers()).extracting(User::getEppn).doesNotContain("owner");
                }
            }
        });
    }

    @Test
    void workflowAnonymizationOnlyLoadsOwnedOrViewedWorkflows() {
        List<Long> ids = transaction.execute(status -> {
            User removed = owner();
            User anonymous = new User();
            anonymous.setEppn("anonymous");
            anonymous.setEmail("anonymous@example.invalid");
            entityManager.persist(anonymous);
            List<Long> workflowIds = new java.util.ArrayList<>();
            for (int i = 0; i < 8; i++) {
                Workflow workflow = new Workflow();
                workflow.setCreateBy(anonymous);
                if (i == 0) {
                    workflow.setCreateBy(removed);
                }
                entityManager.persist(workflow);
                workflowIds.add(workflow.getId());
                if (i == 1) {
                    workflow.getSharedToUsers().add(removed);
                    workflow.getViewers().add(removed);
                }
            }
            return workflowIds;
        });
        UserService users = mock(UserService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(users, "userRepository", repositories.getRepository(UserRepository.class));
        ReflectionTestUtils.setField(workflows, "userService", users);
        sessionFactory.getStatistics().clear();
        transaction.executeWithoutResult(status -> workflows.anonymize("owner", users.getByEppn("anonymous")));
        assertThat(sessionFactory.getStatistics().getEntityStatistics(Workflow.class.getName()).getLoadCount()).isEqualTo(2);
        transaction.executeWithoutResult(status -> {
            assertThat(entityManager.find(Workflow.class, ids.get(0)).getCreateBy().getEppn()).isEqualTo("anonymous");
            assertThat(entityManager.find(Workflow.class, ids.get(1)).getViewers()).isEmpty();
            assertThat(entityManager.createQuery("select count(w) from Workflow w", Long.class).getSingleResult()).isEqualTo(8);
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void certificateDeletionDetachesOnlyMatchingStepsWithoutLoadingThemAndIsAtomic(boolean rollback) {
        List<Long> ids = transaction.execute(status -> {
            Certificat removed = new Certificat();
            entityManager.persist(removed);
            Certificat retained = new Certificat();
            entityManager.persist(retained);
            User participant = owner();
            for (int i = 0; i < 6; i++) {
                WorkflowStep step = new WorkflowStep();
                step.setSignType(SignType.visa);
                if (i < 4) {
                    step.setCertificat(removed);
                } else {
                    step.setCertificat(retained);
                }
                step.getUsers().add(participant);
                entityManager.persist(step);
            }
            return List.of(removed.getId(), retained.getId(), removed.getKeystore().getId());
        });
        GlobalProperties global = mock(GlobalProperties.class);
        when(global.getSealCertificatProperties()).thenReturn(Map.of());
        CertificatService service = transactional(new CertificatService(global, new SignProperties(), null, null,
                null, null, repositories.getRepository(CertificatRepository.class), null,
                repositories.getRepository(WorkflowStepRepository.class), null, mock(ApplicationEventPublisher.class)), CertificatService.class);
        sessionFactory.getStatistics().clear();
        transaction.executeWithoutResult(status -> {
            service.delete(ids.get(0));
            entityManager.flush();
            if (rollback) {
                status.setRollbackOnly();
            }
        });
        assertThat(sessionFactory.getStatistics().getEntityStatistics(WorkflowStep.class.getName()).getLoadCount()).isZero();
        assertThat(sessionFactory.getStatistics().getEntityStatistics(User.class.getName()).getLoadCount()).isZero();
        transaction.executeWithoutResult(status -> {
            assertThat(entityManager.createQuery("select count(s) from WorkflowStep s where s.certificat.id = :id", Long.class)
                    .setParameter("id", ids.get(1)).getSingleResult()).isEqualTo(2);
            long expectedRemovedReferences = 0;
            long expectedCertificates = 0;
            if (rollback) {
                expectedRemovedReferences = 4;
                expectedCertificates = 1;
            }
            assertThat(entityManager.createQuery("select count(s) from WorkflowStep s where s.certificat.id = :id", Long.class)
                    .setParameter("id", ids.get(0)).getSingleResult()).isEqualTo(expectedRemovedReferences);
            assertThat(entityManager.createQuery("select count(c) from Certificat c where c.id = :id", Long.class)
                    .setParameter("id", ids.get(0)).getSingleResult()).isEqualTo(expectedCertificates);
            assertThat(entityManager.createQuery("select count(d) from Document d where d.id = :id", Long.class)
                    .setParameter("id", ids.get(2)).getSingleResult()).isEqualTo(expectedCertificates);
        });
    }

    @Test
    void accessSelectionsUseScalarsAndPreservePublicRoleCreatorSharingAndManagerRules() {
        List<Long> ids = transaction.execute(status -> {
            User user = owner();
            user.getRoles().add("ROLE_ALLOWED");
            List<Long> workflowIds = new java.util.ArrayList<>();
            for (int i = 0; i < 4; i++) {
                Workflow workflow = new Workflow();
                workflow.setCreateBy(user);
                workflow.setPublicUsage(i == 0);
                if (i == 1) {
                    workflow.getRoles().addAll(Set.of("ROLE_ALLOWED", "ROLE_OTHER"));
                    workflow.getDashboardRoles().addAll(Set.of("ROLE_ALLOWED", "ROLE_MANAGER"));
                    workflow.getManagers().addAll(Set.of("manager@example.invalid", "other@example.invalid"));
                    workflow.setManagerRole("ROLE_MANAGER");
                }
                if (i == 2) {
                    workflow.getManagers().add(user.getEmail());
                    workflow.setManagerRole("");
                }
                entityManager.persist(workflow);
                workflowIds.add(workflow.getId());
                if (i == 2) {
                    workflow.getSharedToUsers().add(user);
                    workflow.getViewers().add(user);
                }
                Form form = new Form();
                form.setWorkflow(workflow);
                form.setDocument(null);
                form.setPublicUsage(i == 0);
                form.setActiveVersion(i != 3);
                form.getRoles().addAll(workflow.getRoles());
                if (i == 3) {
                    form.getRoles().add("ROLE_ALLOWED");
                }
                entityManager.persist(form);
            }
            return workflowIds;
        });
        sessionFactory.getStatistics().clear();
        WorkflowRepository workflowRepository = repositories.getRepository(WorkflowRepository.class);
        FormRepository formRepository = repositories.getRepository(FormRepository.class);
        UserService userTarget = mock(UserService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(userTarget, "userRepository", repositories.getRepository(UserRepository.class));
        UserService users = transactional(userTarget, UserService.class);
        assertThat(users.getRoles("owner")).containsExactly("ROLE_ALLOWED");
        assertThat(users.getRoles("unknown")).isEmpty();
        assertThat(workflowRepository.findAuthorizedIdsByRoles(Set.of("ROLE_ALLOWED"))).containsExactly(ids.get(0), ids.get(1));
        assertThat(workflowRepository.findAuthorizedIdsByRoles(Set.of())).containsExactly(ids.get(0));
        assertThat(workflowRepository.findUnmanagedIdsByCreator("owner")).containsExactlyInAnyOrder(ids.get(0), ids.get(2), ids.get(3));
        assertThat(workflowRepository.findIdsByManagersIn("owner@example.invalid", Set.of("ROLE_ALLOWED")))
                .containsExactlyInAnyOrder(ids.get(1), ids.get(2));
        assertThat(workflowRepository.findIdsByManagersIn("manager@example.invalid", Set.of("ROLE_ALLOWED")))
                .containsExactly(ids.get(1));
        assertThat(workflowRepository.findIdsByManagersIn("unknown", Set.of())).isEmpty();
        assertThat(formRepository.findAuthorizedIdsByRoles(Set.of("ROLE_ALLOWED"))).hasSize(2);
        assertThat(formRepository.findAuthorizedIdsByRoles(Set.of())).hasSize(1);
        transaction.executeWithoutResult(status -> {
            User reference = entityManager.getReference(User.class, entityManager.createQuery("select u.id from User u where u.eppn = 'owner'", Long.class).getSingleResult());
            assertThat(workflowRepository.findIdsBySharedToUser(reference)).containsExactly(ids.get(2));
        });
        assertNoEntityLoads();
    }

    @Test
    void workflowRepositoryLookupsResolveOnlyChildrenOfTheRequestedWorkflow() {
        List<Long> ids = transaction.execute(status -> {
            Workflow workflow = new Workflow();
            Workflow otherWorkflow = new Workflow();
            WorkflowStep step = new WorkflowStep();
            step.setSignType(SignType.visa);
            Target target = new Target();
            entityManager.persist(step);
            entityManager.persist(target);
            workflow.getWorkflowSteps().add(step);
            workflow.getTargets().add(target);
            entityManager.persist(workflow);
            entityManager.persist(otherWorkflow);
            return List.of(workflow.getId(), otherWorkflow.getId(), step.getId(), target.getId());
        });
        WorkflowStepRepository stepRepository = repositories.getRepository(WorkflowStepRepository.class);
        TargetRepository targetRepository = repositories.getRepository(TargetRepository.class);

        assertThat(stepRepository.findByWorkflowIdAndStepIdWithUsers(ids.get(0), ids.get(2))).isPresent();
        assertThat(stepRepository.findByWorkflowIdAndStepIdWithUsers(ids.get(1), ids.get(2))).isEmpty();
        assertThat(targetRepository.findByWorkflowIdAndTargetId(ids.get(0), ids.get(3))).isPresent();
        assertThat(targetRepository.findByWorkflowIdAndTargetId(ids.get(1), ids.get(3))).isEmpty();
    }

    @Test
    void allAccessWithoutTokensKeepsAnonymousAccess() {
        assertAllAccess(null, true);
        assertAllAccess("unknown", true);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(booleans = {true, false})
    void scopedPermissionsUseOnlyScalarsAndPreserveNullPermissions(Boolean permission) {
        SignBook book = createSignBook();
        List<Long> ids = transaction.execute(status -> {
            Workflow workflow = new Workflow();
            workflow.setToken("workflow-code");
            entityManager.persist(workflow);
            entityManager.find(LiveWorkflow.class, book.getLiveWorkflow().getId()).setWorkflow(workflow);
            SignRequest request = new SignRequest();
            request.setParentSignBook(entityManager.find(SignBook.class, book.getId()));
            entityManager.persist(request);
            token(null, true, null);
            WsAccessToken scoped = token("scoped", false, permission);
            scoped.setCreateSignrequest(permission);
            scoped.setUpdateSignrequest(permission);
            scoped.getWorkflows().add(workflow);
            return List.of(workflow.getId(), request.getId());
        });
        sessionFactory.getStatistics().clear();
        boolean allowed = !Boolean.FALSE.equals(permission);
        assertThat(tokens.createWorkflowAccess(ids.getFirst().toString(), "scoped")).isEqualTo(allowed);
        assertThat(tokens.createWorkflowAccess("workflow-code", "scoped")).isEqualTo(allowed);
        assertThat(tokens.readWorkflowAccess(ids.getLast(), "scoped")).isEqualTo(allowed);
        assertThat(tokens.updateWorkflowAccess(ids.getLast(), "scoped")).isEqualTo(allowed);
        assertThat(tokens.readWorkflowAccess(ids.getLast(), "unknown")).isFalse();
        assertThat(tokens.updateWorkflowAccess(ids.getLast(), "unknown")).isFalse();
        assertThat(tokens.createWorkflowAccess("workflow-code", null)).isFalse();
        assertThat(tokens.createWorkflowAccess("missing", "scoped")).isFalse();
        assertThat(tokens.readWorkflowAccess(-1L, "scoped")).isFalse();
        assertThat(tokens.updateWorkflowAccess(-1L, "scoped")).isFalse();
        assertThat(tokens.isTokenExist("scoped")).isTrue();
        assertNoEntityLoads();

        transaction.executeWithoutResult(status -> entityManager.createQuery(
                "update WsAccessToken t set t.publicAccess = true where t.token = 'scoped'").executeUpdate());
        sessionFactory.getStatistics().clear();
        assertThat(tokens.createWorkflowAccess("workflow-code", "unknown")).isFalse();
        assertThat(tokens.readWorkflowAccess(ids.getLast(), "unknown")).isFalse();
        assertThat(tokens.updateWorkflowAccess(ids.getLast(), "unknown")).isFalse();
        List<WsAccessTokenViewDto> views = tokens.getAllViews();
        WsAccessTokenViewDto scopedView = views.stream().filter(view -> "scoped".equals(view.getToken())).findFirst().orElseThrow();
        assertThat(scopedView.containsWorkflowId(ids.getFirst())).isTrue();
        assertThat(scopedView.getWorkflows()).hasSize(1);
        assertNoEntityLoads();
    }

    @Test
    void favoritesAreLimitedInSqlAndOrderedByDateThenNameIncludingMissingDates() {
        transaction.executeWithoutResult(status -> {
            UserPropertie property = new UserPropertie();
            property.setUser(owner());
            favorite(property, "undated-z", "Zulu", "Zoe", null);
            favorite(property, "old", "Old", "User", new Date(1000));
            favorite(property, "tie-b", "Beta", "User", new Date(2000));
            favorite(property, "recent", "Zulu", "User", new Date(3000));
            favorite(property, "undated-a", "Alpha", "Alice", null);
            favorite(property, "tie-a", "Alpha", "User", new Date(2000));
            persistFavorites(property);
        });
        sessionFactory.getStatistics().clear();
        List<UiUserLookupDto> result = favorites.getFavoriteUsers("owner");
        long rows = java.util.Arrays.stream(sessionFactory.getStatistics().getQueries())
                .mapToLong(query -> sessionFactory.getStatistics().getQueryStatistics(query).getExecutionRowCount()).sum();
        assertThat(rows).isEqualTo(5);
        assertThat(result).extracting(UiUserLookupDto::getEmail).containsExactly(
                "recent@example.invalid", "tie-a@example.invalid", "tie-b@example.invalid",
                "old@example.invalid", "undated-a@example.invalid");
        assertThat(favorites.getFavoriteUserProperties("owner").keySet()).extracting(UiUserLookupDto::getEmail)
                .containsExactly("recent@example.invalid", "tie-a@example.invalid", "tie-b@example.invalid",
                        "old@example.invalid", "undated-a@example.invalid", "undated-z@example.invalid");
        assertThat(favorites.getFavoriteUsers("owner")).extracting(UiUserLookupDto::getEmail)
                .containsExactlyElementsOf(result.stream().map(UiUserLookupDto::getEmail).toList());
        assertThat(sessionFactory.getStatistics().getPrepareStatementCount()).isEqualTo(3);
        assertNoEntityLoads();
    }

    @Test
    void undatedFavoritesUseFirstnameAndIdentityToKeepTiesStable() {
        transaction.executeWithoutResult(status -> {
            UserPropertie property = new UserPropertie();
            property.setUser(owner());
            favorite(property, "bob", "Same", "Bob", null);
            favorite(property, "alice-first", "Same", "Alice", null);
            favorite(property, "alice-second", "Same", "Alice", null);
            persistFavorites(property);
        });
        assertThat(favorites.getFavoriteUsers("owner")).extracting(UiUserLookupDto::getEmail)
                .containsExactly("alice-first@example.invalid", "alice-second@example.invalid", "bob@example.invalid");
    }

    @Test
    void usingAnExistingFavoriteMovesItToTheTop() {
        Long oldestId = transaction.execute(status -> {
            UserPropertie property = new UserPropertie();
            property.setUser(owner());
            User oldest = favorite(property, "oldest", "Zulu", "User", new Date(1000));
            favorite(property, "newer", "Alpha", "User", new Date(2000));
            persistFavorites(property);
            return oldest.getId();
        });
        transaction.executeWithoutResult(status -> {
            User user = entityManager.createQuery("from User u where u.eppn = 'owner'", User.class).getSingleResult();
            favorites.createUserProperty(user, entityManager.find(User.class, oldestId));
        });
        assertThat(favorites.getFavoriteUsers("owner")).extracting(UiUserLookupDto::getEmail)
                .containsExactly("oldest@example.invalid", "newer@example.invalid");
    }

    @Test
    void favoritesKeepSingleLevelActiveReplacementDeduplicationAndMaskedPhone() {
        transaction.executeWithoutResult(status -> {
            UserPropertie property = new UserPropertie();
            property.setUser(owner());
            User replacement = favorite(property, "replacement", "Replacement", "User", new Date(2000));
            replacement.setPhone("0123456789");
            User original = favorite(property, "original", "Original", "User", new Date(3000));
            original.setReplaceByUser(replacement);
            original.setReplaceBeginDate(new Date(0));
            original.setReplaceEndDate(new Date(System.currentTimeMillis() + 86400000));
            User inactive = favorite(property, "inactive", "Inactive", "User", new Date(1000));
            inactive.setReplaceByUser(replacement);
            inactive.setReplaceEndDate(new Date(0));
            persistFavorites(property);
        });
        sessionFactory.getStatistics().clear();
        List<UiUserLookupDto> result = favorites.getFavoriteUsers("owner");
        assertThat(result).extracting(UiUserLookupDto::getEmail)
                .containsExactly("replacement@example.invalid", "inactive@example.invalid");
        assertThat(result.getFirst().getHidedPhone()).isEqualTo("******6789");
        assertThat(favorites.getFavoriteUserProperties("owner").keySet()).extracting(UiUserLookupDto::getEmail)
                .containsExactly("original@example.invalid", "replacement@example.invalid", "inactive@example.invalid");
        assertNoEntityLoads();
    }

    private User favorite(UserPropertie property, String login, String name, String firstname, Date lastUsed) {
        User user = new User();
        user.setEppn(login);
        user.setEmail(login + "@example.invalid");
        user.setName(name);
        user.setFirstname(firstname);
        entityManager.persist(user);
        property.getFavorites().put(user, lastUsed);
        return user;
    }

    private void persistFavorites(UserPropertie property) {
        List<User> undated = property.getFavorites().entrySet().stream()
                .filter(entry -> entry.getValue() == null).map(java.util.Map.Entry::getKey).toList();
        for (User user : undated) {
            property.getFavorites().put(user, new Date(0));
        }
        entityManager.persist(property);
        entityManager.flush();
        // Hibernate omits null map values; legacy rows with a missing date must be inserted explicitly.
        for (User user : undated) {
            entityManager.createNativeQuery("update user_propertie_favorites set favorites = null where user_propertie_id = :propertyId and favorites_key = :userId")
                    .setParameter("propertyId", property.getId()).setParameter("userId", user.getId()).executeUpdate();
        }
    }

    private void assertNoEntityLoads() {
        assertThat(sessionFactory.getStatistics().getEntityLoadCount()).isZero();
        assertThat(sessionFactory.getStatistics().getCollectionLoadCount()).isZero();
    }

    @Test
    void scopedTokensNeverGrantGlobalAccessAndDoNotLoadEntities() {
        transaction.executeWithoutResult(status -> {
            for (int i = 0; i < 10; i++) {
                Workflow workflow = new Workflow();
                workflow.setName("workflow-" + i);
                entityManager.persist(workflow);
                WsAccessToken token = token("scoped-" + i, false, true);
                token.getWorkflows().add(workflow);
            }
        });
        assertAllAccess("scoped-0", false);
        assertAllAccess("unknown", false);
        assertAllAccess(null, false);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(booleans = {true, false})
    void globalReadPermissionPreservesNullAsAllowed(Boolean readPermission) {
        transaction.executeWithoutResult(status -> token("global", false, readPermission));
        assertAllAccess("global", !Boolean.FALSE.equals(readPermission));
        assertAllAccess("unknown", false);
        assertAllAccess(null, false);
    }

    @Test
    void legacyPublicFlagDoesNotOverrideTokenRequirement() {
        transaction.executeWithoutResult(status -> token("public", true, true));
        assertAllAccess("public", true);
        assertAllAccess("unknown", false);
        assertAllAccess(null, false);
        transaction.executeWithoutResult(status -> {
            entityManager.createQuery("delete from WsAccessToken").executeUpdate();
            token(null, false, false);
        });
        assertAllAccess(null, true);
        assertAllAccess("unknown", true);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void signBookStepDeletionCommitsBeforeLoadingDetachedWizardContext(boolean removeCurrentStep) {
        SignBook book = createSignBook();
        Long currentStepId = book.getLiveWorkflow().getCurrentStep().getId();
        Long stepId = currentStepId;
        if (!removeCurrentStep) {
            stepId = book.getLiveWorkflow().getLiveWorkflowSteps().getLast().getId();
        }

        assertThat(signBooks.removeWizardStep(book.getId(), stepId, "other")).isFalse();
        assertThat(signBooks.removeWizardStep(book.getId(), stepId, "owner")).isTrue();
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        SignBook detached = signBooks.getByIdWithWizardContext(book.getId());
        assertThat(detached.getLiveWorkflow().getLiveWorkflowSteps()).hasSize(1);
        LiveWorkflowStep remainingStep = detached.getLiveWorkflow().getLiveWorkflowSteps().getFirst();
        assertThat(remainingStep.getRecipients().getFirst().getUser().getEmail()).isEqualTo("owner@example.invalid");
        assertThat(remainingStep.getWorkflowStep().getDescription()).isEqualTo("wizard-step");
        Long removedStepId = stepId;
        transaction.executeWithoutResult(status -> {
            assertThat(entityManager.find(LiveWorkflowStep.class, removedStepId)).isNull();
            LiveWorkflow persisted = entityManager.find(LiveWorkflow.class, book.getLiveWorkflow().getId());
            if (removeCurrentStep) {
                assertThat(persisted.getCurrentStep()).isNull();
            } else {
                assertThat(persisted.getCurrentStep().getId()).isEqualTo(currentStepId);
            }
        });
    }

    @Test
    void failedSignBookStepDeletionRollsBackCollectionAndCurrentStep() {
        SignBook book = createSignBook();
        Long stepId = book.getLiveWorkflow().getCurrentStep().getId();
        doThrow(new IllegalStateException()).when(liveSteps).delete(org.mockito.ArgumentMatchers.any(LiveWorkflowStep.class));

        assertThatThrownBy(() -> signBooks.removeWizardStep(book.getId(), stepId, "owner")).isInstanceOf(IllegalStateException.class);
        transaction.executeWithoutResult(status -> {
            LiveWorkflow persisted = entityManager.find(LiveWorkflow.class, book.getLiveWorkflow().getId());
            assertThat(persisted.getLiveWorkflowSteps()).hasSize(2);
            assertThat(persisted.getCurrentStep().getId()).isEqualTo(stepId);
        });
    }

    @Test
    void workflowStepDeletionCommitsAndRejectsOtherOwners() {
        Workflow workflow = createWorkflow();
        Long stepId = workflow.getWorkflowSteps().getFirst().getId();

        assertThat(workflows.removeWizardStep(workflow.getId(), stepId, "other")).isFalse();
        assertThat(workflows.removeWizardStep(workflow.getId(), stepId, "owner")).isTrue();
        transaction.executeWithoutResult(status -> {
            assertThat(entityManager.find(Workflow.class, workflow.getId()).getWorkflowSteps()).isEmpty();
            assertThat(entityManager.find(WorkflowStep.class, stepId)).isNull();
        });
    }

    @Test
    void failedWorkflowStepDeletionRollsBackCollection() {
        Workflow workflow = createWorkflow();
        Long stepId = workflow.getWorkflowSteps().getFirst().getId();
        doThrow(new IllegalStateException()).when(steps).delete(org.mockito.ArgumentMatchers.any(WorkflowStep.class));

        assertThatThrownBy(() -> workflows.removeWizardStep(workflow.getId(), stepId, "owner")).isInstanceOf(IllegalStateException.class);
        transaction.executeWithoutResult(status -> {
            Workflow persisted = entityManager.find(Workflow.class, workflow.getId());
            assertThat(persisted.getWorkflowSteps()).hasSize(1);
            assertThat(entityManager.find(WorkflowStep.class, stepId)).isNotNull();
        });
    }

    private void assertAllAccess(String token, boolean expected) {
        sessionFactory.getStatistics().clear();
        assertThat(tokens.allAccess(token)).isEqualTo(expected);
        assertThat(sessionFactory.getStatistics().getEntityLoadCount()).isZero();
        assertThat(sessionFactory.getStatistics().getCollectionLoadCount()).isZero();
        assertThat(sessionFactory.getStatistics().getPrepareStatementCount()).isBetween(1L, 5L);
    }

    private WsAccessToken token(String value, Boolean publicAccess, Boolean readPermission) {
        WsAccessToken token = new WsAccessToken();
        token.setToken(value);
        token.setPublicAccess(publicAccess);
        token.setReadSignrequest(readPermission);
        entityManager.persist(token);
        return token;
    }

    private User owner() {
        User user = new User();
        user.setEppn("owner");
        user.setEmail("owner@example.invalid");
        entityManager.persist(user);
        return user;
    }

    @Test
    void reorderingDocumentsPreservesRequestsAndSupportsRepeatedPermutations() {
        SignBook book = createSignBook();
        List<Long> documentIds = transaction.execute(status -> {
            SignBook persisted = entityManager.find(SignBook.class, book.getId());
            List<Long> ids = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                Document document = new Document();
                entityManager.persist(document);
                SignRequest request = new SignRequest();
                request.setParentSignBook(persisted);
                request.getOriginalDocuments().add(document);
                entityManager.persist(request);
                persisted.getSignRequests().add(request);
                ids.add(document.getId());
            }
            return ids;
        });
        for (List<Long> order : List.of(
                List.of(documentIds.get(1), documentIds.get(0), documentIds.get(2)),
                List.of(documentIds.get(2), documentIds.get(1), documentIds.get(0)),
                documentIds)) {
            signBooks.reorderSignRequestsByDocumentIds(book.getId(), order);
            transaction.executeWithoutResult(status -> {
                SignBook persisted = entityManager.find(SignBook.class, book.getId());
                assertThat(persisted.getSignRequests()).hasSize(3);
                assertThat(persisted.getSignRequests().stream()
                        .map(request -> request.getOriginalDocuments().getFirst().getId()).toList())
                        .containsExactlyElementsOf(order);
                for (SignRequest request : persisted.getSignRequests()) {
                    assertThat(entityManager.find(SignRequest.class, request.getId())).isNotNull();
                }
            });
        }
    }

    private SignBook createSignBook() {
        return transaction.execute(status -> {
            User user = owner();
            WorkflowStep workflowStep = new WorkflowStep();
            workflowStep.setSignType(SignType.visa);
            workflowStep.setDescription("wizard-step");
            entityManager.persist(workflowStep);
            LiveWorkflow liveWorkflow = new LiveWorkflow();
            for (int i = 0; i < 2; i++) {
                Recipient recipient = new Recipient();
                recipient.setUser(user);
                entityManager.persist(recipient);
                LiveWorkflowStep step = new LiveWorkflowStep();
                step.setSignType(SignType.visa);
                step.setWorkflowStep(workflowStep);
                step.getRecipients().add(recipient);
                entityManager.persist(step);
                liveWorkflow.getLiveWorkflowSteps().add(step);
            }
            liveWorkflow.setCurrentStep(liveWorkflow.getLiveWorkflowSteps().getFirst());
            entityManager.persist(liveWorkflow);
            SignBook book = new SignBook();
            book.setStatus(org.esupportail.esupsignature.entity.enums.SignRequestStatus.draft);
            book.setCreateBy(user);
            book.setLiveWorkflow(liveWorkflow);
            entityManager.persist(book);
            return book;
        });
    }

    private Workflow createWorkflow() {
        return transaction.execute(status -> {
            WorkflowStep step = new WorkflowStep();
            step.setSignType(SignType.visa);
            entityManager.persist(step);
            Workflow workflow = new Workflow();
            workflow.setCreateBy(owner());
            workflow.getWorkflowSteps().add(step);
            entityManager.persist(workflow);
            return workflow;
        });
    }

    private <T> T transactional(T target, Class<T> type) {
        ProxyFactory proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactionManager, new AnnotationTransactionAttributeSource()));
        return type.cast(proxy.getProxy());
    }
}
