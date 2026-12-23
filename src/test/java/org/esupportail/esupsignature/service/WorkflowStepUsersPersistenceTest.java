package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.dto.page.user.wiz.PersonalWorkflowUpdateDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookDateFilters;
import org.esupportail.esupsignature.dto.mapper.UiAdminWorkflowMapper;
import org.esupportail.esupsignature.dto.mapper.UiWorkflowMapper;
import org.esupportail.esupsignature.dto.ui.global.WorkflowStepUserDto;
import org.esupportail.esupsignature.dto.ws.ComputedWorkflowDto;
import org.esupportail.esupsignature.dto.ws.RecipientWsDto;
import org.esupportail.esupsignature.dto.ws.WorkflowStepDto;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.repository.*;
import org.esupportail.esupsignature.service.interfaces.listsearch.UserListService;
import org.esupportail.esupsignature.service.interfaces.workflow.ClassWorkflow;
import org.esupportail.esupsignature.service.interfaces.workflow.impl.*;
import org.hibernate.Hibernate;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Statement;
import java.sql.Timestamp;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;


@Execution(ExecutionMode.SAME_THREAD)
class WorkflowStepUsersPersistenceTest {
    private static StandardServiceRegistry standardServiceRegistry;
    private static SessionFactory sessionFactory;
    private EntityManager em;
    private TransactionTemplate transaction;
    private JpaTransactionManager transactionManager;
    private JpaRepositoryFactory repositories;
    private ValidatorFactory validation;
    private UserService users;
    private WorkflowService workflows;
    private WorkflowStepService steps;
    private List<ClassWorkflow> definitions;
    private Workflow model;
    private Long firstStepId;
    private final ObjectMapper mapper = new ObjectMapper();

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
                .applySetting("hibernate.generate_statistics", "true")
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
    void setUp() throws Exception {
        // Keep sequences continuous: Hibernate retains preallocated identifier ranges.
        sessionFactory.inSession(session -> session.doWork(connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("TRUNCATE SCHEMA PUBLIC CONTINUE IDENTITY AND COMMIT");
            }
        }));
        sessionFactory.getStatistics().clear();
        em = SharedEntityManagerCreator.createSharedEntityManager(sessionFactory);
        transactionManager = new JpaTransactionManager(sessionFactory);
        transaction = new TransactionTemplate(transactionManager);
        repositories = new JpaRepositoryFactory(em);
        users = mock(UserService.class, CALLS_REAL_METHODS);
        validation = Validation.buildDefaultValidatorFactory();
        ReflectionTestUtils.setField(users, "validator", validation.getValidator());
        ReflectionTestUtils.setField(users, "userRepository", repositories.getRepository(UserRepository.class));
        doAnswer(call -> users.getByEppn("creator")).when(users).getCreatorUser();
        doAnswer(call -> users.getByEppn("generic")).when(users).getGenericUser();
        UserListService lists = mock(UserListService.class);
        when(lists.getUsersEmailFromList("group@example.org")).thenReturn(List.of("member@example.org"));
        RecipientService recipients = new RecipientService(repositories.getRepository(RecipientRepository.class), null, lists, users, mapper, null);
        LiveWorkflowStepService live = mock(LiveWorkflowStepService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(live, "liveWorkflowStepRepository", repositories.getRepository(LiveWorkflowStepRepository.class));
        ReflectionTestUtils.setField(live, "recipientService", recipients);
        ReflectionTestUtils.setField(live, "userService", users);
        steps = transactional(new WorkflowStepService(repositories.getRepository(WorkflowStepRepository.class), users, null, null,
                live, null, repositories.getRepository(WorkflowRepository.class), lists, repositories.getRepository(SignRequestParamsRepository.class)));
        definitions = List.of(new BasicClassWorkflow(users), new CreatorAndOneStepClassWorkflow(users), new CreatorAndTwoStepsClassWorkflow(users),
                new CreatorAndManagerClassWorkflow(users), new VisaAndSignClassWorkflow(users));
        WorkflowService target = mock(WorkflowService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(target, "entityManager", em);
        ReflectionTestUtils.setField(target, "workflowRepository", repositories.getRepository(WorkflowRepository.class));
        ReflectionTestUtils.setField(target, "workflowStepService", steps);
        ReflectionTestUtils.setField(target, "userService", users);
        ReflectionTestUtils.setField(target, "userListService", lists);
        ReflectionTestUtils.setField(target, "recipientService", recipients);
        ReflectionTestUtils.setField(target, "liveWorkflowStepService", live);
        ReflectionTestUtils.setField(target, "objectMapper", mapper);
        ReflectionTestUtils.setField(target, "workflows", definitions);
        workflows = transactional(target);
        fixture();
    }

    @AfterEach
    void tearDown() {
        if (validation != null) validation.close();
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

    @Test
    void requestTagOptionsAndBulkResolutionHaveBoundedQueryCounts() {
        transaction.executeWithoutResult(status -> {
            Tag parent = new Tag("Application", "blue");
            parent.setAvailableForRequests(true);
            em.persist(parent);
            List<Long> childIds = new ArrayList<>();
            for (int index = 0; index < 32; index++) {
                Tag child = new Tag("Child " + index, "red");
                child.setParentTag(parent);
                em.persist(child);
                childIds.add(child.getId());
            }
            Tag standalone = new Tag("Simple", "blue");
            standalone.setAvailableForRequests(true);
            em.persist(standalone);
            em.flush();
            em.clear();
            TagService tagService = new TagService(repositories.getRepository(TagRepository.class));
            sessionFactory.getStatistics().setStatisticsEnabled(true);
            sessionFactory.getStatistics().clear();
            assertThat(tagService.getRequestTagOptions(new SignBook())).hasSize(32);
            assertThat(sessionFactory.getStatistics().getPrepareStatementCount()).isEqualTo(1);
            em.clear();
            sessionFactory.getStatistics().clear();
            List<Long> submitted = new ArrayList<>(childIds);
            submitted.add(-999L);
            assertThat(tagService.resolveRequestTags(new SignBook(), submitted, true)).hasSize(32);
            assertThat(sessionFactory.getStatistics().getPrepareStatementCount()).isEqualTo(2);
            assertThatThrownBy(() -> tagService.resolveRequestTags(new SignBook(), List.of(standalone.getId())))
                    .hasMessage("signbooks.tags.error.forbidden");
        });
    }

    @Test
    void signBookDateFiltersUseIndependentDayBoundsBeforePagination() {
        transaction.executeWithoutResult(status -> {
            Timestamp midnight = Timestamp.valueOf("2026-11-02 00:00:00");
            Timestamp nextMidnight = Timestamp.valueOf("2026-11-03 00:00:00");
            Timestamp justBefore = Timestamp.valueOf("2026-11-01 23:59:59.999999");
            Timestamp justBeforeNext = Timestamp.valueOf("2026-11-02 23:59:59.999999");
            SignBook first = bookWithDates(midnight, justBeforeNext, midnight);
            SignBook second = bookWithDates(justBeforeNext, midnight, null);
            SignBook nextDay = bookWithDates(nextMidnight, nextMidnight, nextMidnight);
            bookWithDates(justBefore, midnight, null);
            bookWithDates(null, midnight, null);
            em.flush();

            SignBookRepository repository = repositories.getRepository(SignBookRepository.class);
            User owner = users.getByEppn("owner");
            PageRequest firstPage = PageRequest.of(0, 1, Sort.by("id"));
            PageRequest all = PageRequest.of(0, 10, Sort.by("id"));
            List<Long> noTags = List.of(-1L);
            SignBookDateFilters endDay = SignBookDateFilters.fromRequest(Map.of("endDateFilter", "2026-11-02"));
            Page<SignBook> page = repository.findCompleted(owner, null, null, endDay, firstPage, false, noTags, noTags, 0);
            assertThat(page.getTotalElements()).isEqualTo(2);
            assertThat(page.getContent()).containsExactly(first);
            assertThat(repository.findCompleted(owner, null, null, endDay, firstPage.next(), false, noTags, noTags, 0))
                    .containsExactly(second);

            SignBookDateFilters endedThenUpdated = SignBookDateFilters.fromRequest(Map.of(
                    "endDateFilter", "2026-11-02", "endDateOperator", "after",
                    "updateDateFilter", "2026-11-02", "updateDateOperator", "after"));
            Date oldest = new Date(0);
            Date newest = Timestamp.valueOf("2027-01-01 00:00:00");
            assertThat(repository.findSignBooksAllPaged(null, null, false, null, null, null, oldest, newest,
                    endedThenUpdated, all, false, noTags, noTags, 0)).containsExactly(nextDay);
            assertThat(repository.findByWorkflowIdOrderByEffectiveEndDate(null, null, false, model.getId(), null, null,
                    oldest, newest, endedThenUpdated, PageRequest.of(0, 10), owner, true)).containsExactly(nextDay);

            SignBookDateFilters deletedBefore = SignBookDateFilters.fromRequest(Map.of(
                    "deleteDateFilter", "2026-11-03", "deleteDateOperator", "before"));
            first.setDeleted(true);
            nextDay.setDeleted(true);
            assertThat(repository.findByCreateByIdDeleted(owner, null, null, deletedBefore, all, false, noTags, noTags, 0))
                    .containsExactly(first);
        });
    }

    private SignBook bookWithDates(Timestamp endDate, Timestamp updateDate, Timestamp deleteDate) {
        SignBook signBook = book();
        signBook.setCreateDate(Timestamp.valueOf("2026-11-01 00:00:00"));
        signBook.setEndDate(endDate);
        signBook.setUpdateDate(updateDate);
        signBook.setDeleteDate(deleteDate);
        signBook.setStatus(SignRequestStatus.completed);
        signBook.getLiveWorkflow().setWorkflow(model);
        SignRequest request = new SignRequest();
        request.setParentSignBook(signBook);
        em.persist(request);
        signBook.getSignRequests().add(request);
        return signBook;
    }

    @Test
    void tagColumnFilteringRunsBeforePaginationAndPreservesRequestOwnership() {
        transaction.executeWithoutResult(status -> {
            Tag parent = new Tag("Application", "blue");
            Tag child = new Tag("CRM", "red");
            child.setParentTag(parent);
            em.persist(parent);
            em.persist(child);
            Workflow tagged = em.find(Workflow.class, model.getId());
            tagged.getTags().add(child);
            Date createdAt = new Date();
            SignBook first = book();
            first.setCreateDate(createdAt);
            first.getLiveWorkflow().setWorkflow(tagged);
            first.setStatus(SignRequestStatus.completed);
            SignRequest firstRequest = new SignRequest();
            firstRequest.setParentSignBook(first);
            em.persist(firstRequest);
            first.getSignRequests().add(firstRequest);
            SignBook second = book();
            second.setCreateDate(createdAt);
            second.getLiveWorkflow().setWorkflow(tagged);
            second.setStatus(SignRequestStatus.completed);
            SignRequest secondRequest = new SignRequest();
            secondRequest.setParentSignBook(second);
            em.persist(secondRequest);
            second.getSignRequests().add(secondRequest);
            SignBook outside = book();
            outside.setCreateDate(createdAt);
            outside.setStatus(SignRequestStatus.completed);
            outside.getTags().add(child);
            SignRequest outsideRequest = new SignRequest();
            outsideRequest.setParentSignBook(outside);
            em.persist(outsideRequest);
            outside.getSignRequests().add(outsideRequest);
            em.flush();
            SignBookRepository signBookRepository = repositories.getRepository(SignBookRepository.class);
            org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(0, 1);
            org.springframework.data.domain.Page<SignBook> page = signBookRepository.findCompleted(users.getByEppn("owner"), null, null, SignBookDateFilters.NONE, pageable, true, List.of(tagged.getId()), List.of(-1L), 1);
            assertThat(page.getTotalElements()).isEqualTo(2);
            assertThat(page.getContent()).hasSize(1);
            assertThat(signBookRepository.findCompleted(users.getByEppn("creator"), null, null, SignBookDateFilters.NONE, pageable, true, List.of(tagged.getId()), List.of(-1L), 1).getTotalElements()).isZero();
            assertThat(signBookRepository.findCompleted(users.getByEppn("owner"), null, null, SignBookDateFilters.NONE, pageable, false, List.of(-1L), List.of(-1L), 0).getTotalElements()).isEqualTo(3);
            assertThat(repositories.getRepository(WorkflowRepository.class).findIdsByTagIds(List.of(child.getId()))).contains(tagged.getId());
            List<Long> selectedTags = List.of(child.getId());
            assertThat(signBookRepository.findCompleted(users.getByEppn("owner"), null, null, SignBookDateFilters.NONE, pageable, true, List.of(tagged.getId()), selectedTags, 1).getTotalElements()).isEqualTo(3);
            Date start = new Date(0);
            Date end = new Date(System.currentTimeMillis() + 60_000L);
            org.springframework.data.domain.Page<SignBook> adminPage = signBookRepository.findSignBooksAllPaged(
                    null, SignRequestStatus.completed, false, null, null, null, start, end, SignBookDateFilters.NONE, pageable,
                    true, List.of(tagged.getId()), selectedTags, 1);
            assertThat(adminPage.getTotalElements()).isEqualTo(3);
            assertThat(adminPage.getContent()).hasSize(1);
            assertThat(signBookRepository.findSignBooksAllPaged(null, SignRequestStatus.completed, false, null, null, null,
                    start, end, SignBookDateFilters.NONE, pageable, true, List.of(-1L), selectedTags, 1).getTotalElements()).isEqualTo(1);
            assertThat(signBookRepository.findCompleted(users.getByEppn("creator"), null, null, SignBookDateFilters.NONE, pageable, true, List.of(tagged.getId()), selectedTags, 1).getTotalElements()).isZero();
            assertThat(repositories.getRepository(TagRepository.class).isUsedBySignBook(child.getId())).isTrue();
            Tag secondValue = new Tag("ERP", "blue");
            secondValue.setParentTag(parent);
            em.persist(secondValue);
            outside.getTags().add(secondValue);
            em.flush();
            assertThat(signBookRepository.findCompleted(users.getByEppn("owner"), null, null, SignBookDateFilters.NONE, pageable, true, List.of(-1L), List.of(child.getId(), secondValue.getId()), 2).getTotalElements()).isZero();
            Tag site = new Tag("Site", "blue");
            em.persist(site);
            Tag city = new Tag("Lille", "blue");
            city.setParentTag(site);
            em.persist(city);
            outside.getTags().add(city);
            em.flush();
            assertThat(signBookRepository.findCompleted(users.getByEppn("owner"), null, null, SignBookDateFilters.NONE, pageable, true, List.of(-1L), List.of(child.getId(), secondValue.getId(), city.getId()), 2).getTotalElements()).isEqualTo(1);
            Long outsideId = outside.getId();
            Long childId = child.getId();
            em.flush();
            em.clear();
            assertThat(em.find(SignBook.class, outsideId).getTags()).extracting(Tag::getId).containsExactlyInAnyOrder(childId, secondValue.getId(), city.getId());
            SignBook reloaded = signBookRepository.findWithTagsByIdIn(List.of(outsideId)).getFirst();
            assertThat(Hibernate.isInitialized(reloaded.getTags())).isTrue();
            assertThat(org.esupportail.esupsignature.service.TagService.getTagColumnValues(reloaded.getTags())).containsKey(parent.getId());
        });
    }

    @Test
    void tagHierarchyRepositoryDetectsChildrenAndDirectAssociations() {
        transaction.executeWithoutResult(status -> {
            Tag parent = new Tag("Formation", "blue");
            Tag child = new Tag("Alternance", "green");
            child.setParentTag(parent);
            em.persist(parent);
            em.persist(child);
            TagRepository tags = repositories.getRepository(TagRepository.class);
            em.find(Workflow.class, model.getId()).getTags().add(child);
            em.flush();
            assertThat(tags.existsByParentTagId(parent.getId())).isTrue();
            assertThat(tags.existsByParentTagId(child.getId())).isFalse();
            assertThat(tags.isUsedByWorkflow(child.getId())).isTrue();
            assertThat(tags.isUsedByWorkflow(parent.getId())).isFalse();
            assertThat(workflows.getAllWorkflows(List.of(parent))).extracting(Workflow::getId).contains(model.getId());
            Form form = new Form();
            form.setDocument(null);
            form.setWorkflow(em.find(Workflow.class, model.getId()));
            em.persist(form);
            em.flush();
            FormService forms = mock(FormService.class, CALLS_REAL_METHODS);
            ReflectionTestUtils.setField(forms, "formRepository", repositories.getRepository(FormRepository.class));
            assertThat(forms.getAllForms(List.of(parent), null)).extracting(Form::getId).contains(form.getId());
            assertThat(form.getWorkflow().getTags()).containsExactly(child);
        });
    }

    @Test
    void favoriteSignatureSettingsAreLazyAndSerializedInsideTheServiceTransaction() throws Exception {
        transaction.executeWithoutResult(status -> {
            SignRequestParams favorite = new SignRequestParams();
            favorite.setSignWidth(123);
            em.persist(favorite);
            users.getByEppn("owner").setFavoriteSignRequestParams(favorite);
        });
        User detached = transaction.execute(status -> users.getByEppn("owner"));
        assertThat(Hibernate.isInitialized(detached.getFavoriteSignRequestParams())).isFalse();
        ReflectionTestUtils.setField(users, "objectMapper", mapper);
        org.esupportail.esupsignature.config.GlobalProperties properties = new org.esupportail.esupsignature.config.GlobalProperties();
        properties.setEnableFavoriteSignRequestParams(true);
        ReflectionTestUtils.setField(users, "globalProperties", properties);
        UserService service = transactional(users);
        assertThat(mapper.readTree(service.getFavoriteSignRequestParamsJson("owner")).get("signWidth").asInt()).isEqualTo(123);
        properties.setEnableFavoriteSignRequestParams(false);
        assertThat(service.getFavoriteSignRequestParamsJson("owner")).isEqualTo("null");
    }

    @Test
    void managedFormsExcludeDeletedFormsAndWorkflowsWithoutForms() {
        Long associatedWorkflowId = transaction.execute(status -> {
            Workflow deletedFormWorkflow = em.find(Workflow.class, model.getId());
            deletedFormWorkflow.getManagers().add("owner@example.org");
            Form deleted = new Form();
            deleted.setDocument(null);
            deleted.setWorkflow(deletedFormWorkflow);
            deleted.setDeleted(true);
            em.persist(deleted);

            Workflow associated = new Workflow();
            associated.getManagers().add("owner@example.org");
            em.persist(associated);
            Form active = new Form();
            active.setDocument(null);
            active.setWorkflow(associated);
            active.setActiveVersion(true);
            em.persist(active);

            Workflow standalone = new Workflow();
            standalone.getManagers().add("owner@example.org");
            em.persist(standalone);
            return associated.getId();
        });
        FormService target = mock(FormService.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(target, "userService", users);
        ReflectionTestUtils.setField(target, "workflowRepository", repositories.getRepository(WorkflowRepository.class));
        ReflectionTestUtils.setField(target, "formRepository", repositories.getRepository(FormRepository.class));
        FormService forms = transactional(target);

        List<Form> managed = forms.getFormByManagersContains("owner");

        assertThat(managed).hasSize(1);
        assertThat(managed.get(0).getWorkflow().getId()).isEqualTo(associatedWorkflowId);
    }

    @Test
    void managementWorkflowsCanRenderFormDetailsAfterTheTransactionCloses() {
        transaction.executeWithoutResult(status -> {
            Workflow workflow = em.find(Workflow.class, model.getId());
            workflow.getManagers().add("owner@example.org");
            Tag tag = new Tag("Management", "blue");
            em.persist(tag);
            workflow.getTags().add(tag);
        });

        List<Workflow> managed = workflows.getWorkflowsForManagement("owner", Set.of(model.getId()));

        assertThat(managed).hasSize(1);
        Workflow detached = managed.get(0);
        assertThat(detached.getTags()).extracting(Tag::getName).containsExactly("Management");
        assertThat(Hibernate.isInitialized(detached.getWorkflowSteps())).isTrue();
        assertThat(detached.getWorkflowSteps()).hasSize(3);
        for (WorkflowStep step : detached.getWorkflowSteps()) {
            assertThat(Hibernate.isInitialized(step.getUsers())).isTrue();
            for (User user : step.getUsers()) {
                assertThat(user.getName()).isNotBlank();
                assertThat(user.getEmail()).isNotBlank();
            }
        }
        assertThat(Hibernate.isInitialized(detached.getTargets())).isTrue();
        assertThat(detached.getTargets()).isEmpty();
    }

    @Test
    void formWorkflowIsLazyButTheContextReadWorksOutsideATransaction() {
        Long formId = transaction.execute(status -> {
            Form form = new Form();
            form.setDocument(null);
            form.setWorkflow(em.find(Workflow.class, model.getId()));
            em.persist(form);
            return form.getId();
        });
        Form detached = transaction.execute(status -> em.find(Form.class, formId));
        assertThat(Hibernate.isInitialized(detached.getWorkflow())).isFalse();
        FormService forms = new FormService(null, repositories.getRepository(FormRepository.class), null, null, null,
                null, null, null, null, null, null, null, null, mapper, null);
        Form contextual = forms.getById(formId);
        assertThat(contextual.getWorkflow().getFromCode()).isFalse();
        assertThat(contextual.getWorkflow().getId()).isEqualTo(model.getId());
    }

    @Test
    void replacementSearchKeepsTheOriginalPrincipalAndDoesNotDuplicateTheResult() {
        transaction.executeWithoutResult(status -> users.getByEppn("owner").getRoles().add("ROLE_ADMIN"));
        ReflectionTestUtils.setField(users, "globalProperties", new org.esupportail.esupsignature.config.GlobalProperties());
        UserListService lists = mock(UserListService.class);
        when(lists.getListsNames("active")).thenReturn(Map.of());
        ReflectionTestUtils.setField(users, "userListService", lists);
        List<org.esupportail.esupsignature.service.ldap.entry.PersonLightLdap> result = transactional(users).getPersonLdapsLight("active", "owner");
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getEduPersonPrincipalName()).isEqualTo("active");
        assertThat(result.get(0).getUid()).isEqualTo("replacement");
    }

    @Test
    void formReadsSupportJavaWorkflowsAndFormsWithoutAWorkflow() {
        Long withoutWorkflow = transaction.execute(status -> {
            Form form = new Form();
            form.setDocument(null);
            em.persist(form);
            return form.getId();
        });
        Long javaForm = transaction.execute(status -> {
            Form form = new Form();
            form.setDocument(null);
            form.setWorkflow(workflows.getWorkflowByName("BasicClassWorkflow"));
            em.persist(form);
            return form.getId();
        });
        org.springframework.context.ApplicationContext context = mock(org.springframework.context.ApplicationContext.class);
        BasicClassWorkflow definition = new BasicClassWorkflow(users);
        when(context.getBean(BasicClassWorkflow.class)).thenReturn(definition);
        FormService forms = new FormService(context, repositories.getRepository(FormRepository.class), null, null, null,
                null, null, null, null, null, null, null, null, mapper, null);
        assertThat(forms.getById(withoutWorkflow).getWorkflow()).isNull();
        assertThat(ReflectionTestUtils.getField(forms.getById(javaForm), "modelClassWorkflow")).isSameAs(definition);
        transaction.executeWithoutResult(status -> {
            List<org.esupportail.esupsignature.dto.projection.jpa.FormProjectionDto> exported = repositories.getRepository(FormRepository.class).findAllJson();
            assertThat(exported).hasSize(2);
            assertThat(exported.stream().map(org.esupportail.esupsignature.dto.projection.jpa.FormProjectionDto::getWorkflow)
                    .filter(Objects::nonNull)).allSatisfy(workflow -> assertThat(Hibernate.isInitialized(workflow)).isTrue());
        });
    }

    @Test
    void replacementIsLazyAndConfiguredExpiredReplacementRemainsReadableInSettings() {
        User detached = transaction.execute(status -> users.getByEppn("expired"));
        assertThat(Hibernate.isInitialized(detached.getReplaceByUser())).isFalse();
        User settings = transactional(users).getFullUserByEppn("expired");
        assertThat(settings.getReplaceByUser().getName()).isEqualTo("Replacement");
        assertThat(settings.getCurrentReplaceByUser()).isNull();
        assertThat(settings.getReplaceEndDate().getTime()).isZero();
    }

    @Test
    void detachedPrototypeUsersAreReadAgainInOneScalarQueryWithoutMutatingThem() {
        User detached = transaction.execute(status -> users.getByEppn("active"));
        WorkflowStep first = new WorkflowStep();
        first.getUsers().add(detached);
        WorkflowStep second = new WorkflowStep();
        second.getUsers().add(transaction.execute(status -> users.getByEppn("expired")));
        transaction.executeWithoutResult(status -> users.getByEppn("replacement").setName("Updated replacement"));
        sessionFactory.getStatistics().clear();
        Map<WorkflowStep, List<WorkflowStepUserDto>> views = workflows.getStepUsers(List.of(first, second));
        assertThat(sessionFactory.getStatistics().getPrepareStatementCount()).isEqualTo(1);
        assertThat(sessionFactory.getStatistics().getEntityLoadCount()).isZero();
        assertThat(sessionFactory.getStatistics().getCollectionLoadCount()).isZero();
        assertThat(views.get(first).get(0).getCurrentReplaceByUser().getName()).isEqualTo("Updated replacement");
        assertThat(views.get(second).get(0).getCurrentReplaceByUser()).isNull();
        assertThat(Hibernate.isInitialized(detached.getReplaceByUser())).isFalse();
        assertThat(new UiAdminWorkflowMapper(new TagService(null)).toAdminWorkflowStepDetailDto(first, views.get(first)).getUsers()).hasSize(1);
    }

    @Test
    void ldapFallbackUsesCurrentReplacementAndKeepsTheOriginalPrincipalFromADetachedUser() {
        User detached = transaction.execute(status -> users.getByEppn("active"));
        org.esupportail.esupsignature.service.ldap.entry.PersonLightLdap person = users.findPersonLdapLightByUser(detached);
        assertThat(person.getEduPersonPrincipalName()).isEqualTo("active");
        assertThat(person.getUid()).isEqualTo("replacement");
        assertThat(person.getMail()).isEqualTo("replacement@example.org");
        assertThat(Hibernate.isInitialized(detached.getReplaceByUser())).isFalse();
    }

    @Test
    void favoriteReplacementAndRemovalKeepOrphanRemovalAndRollback() throws Exception {
        ReflectionTestUtils.setField(users, "signRequestParamsRepository", repositories.getRepository(SignRequestParamsRepository.class));
        UserService service = transactional(users);
        SignRequestParams first = new SignRequestParams();
        first.setxPos(42);
        service.updateUser("owner", null, null, null, null, null, null, null, first, true);
        assertThat(first.getxPos()).isZero();
        SignRequestParams second = new SignRequestParams();
        service.updateUser("owner", null, null, null, null, null, null, null, second, true);
        transaction.executeWithoutResult(status -> {
            assertThat(em.find(SignRequestParams.class, first.getId())).isNull();
            assertThat(users.getByEppn("owner").getFavoriteSignRequestParams().getId()).isEqualTo(second.getId());
        });
        transaction.executeWithoutResult(status -> {
            try {
                service.updateUser("owner", null, null, null, null, null, null, null, null, true);
            } catch (java.io.IOException exception) {
                throw new RuntimeException(exception);
            }
            em.flush();
            status.setRollbackOnly();
        });
        transaction.executeWithoutResult(status -> assertThat(em.find(SignRequestParams.class, second.getId())).isNotNull());
        service.updateUser("owner", null, null, null, null, null, null, null, null, true);
        transaction.executeWithoutResult(status -> assertThat(em.find(SignRequestParams.class, second.getId())).isNull());
    }

    @Test
    void groupedUserViewsDoNotLoadEntitiesOrInitializeCollections() {
        sessionFactory.getStatistics().clear();
        Map<WorkflowStep, List<WorkflowStepUserDto>> views = workflows.getStepUsers(model.getWorkflowSteps());
        assertThat(sessionFactory.getStatistics().getPrepareStatementCount()).isEqualTo(1);
        assertThat(sessionFactory.getStatistics().getEntityLoadCount()).isZero();
        assertThat(sessionFactory.getStatistics().getCollectionLoadCount()).isZero();
        assertThat(views.get(model.getWorkflowSteps().get(0))).extracting(WorkflowStepUserDto::getEppn).containsExactlyInAnyOrder("creator", "generic", "active", "expired", "group");
        WorkflowStepUserDto active = views.get(model.getWorkflowSteps().get(0)).stream().filter(user -> "active".equals(user.getEppn())).findFirst().orElseThrow();
        assertThat(active.getHidedPhone()).isEqualTo("******6789");
        assertThat(active.getCurrentReplaceByUser().getEppn()).isEqualTo("replacement");
        assertThat(views.get(model.getWorkflowSteps().get(0)).stream().filter(user -> "expired".equals(user.getEppn())).findFirst().orElseThrow().getCurrentReplaceByUser()).isNull();
        assertThat(new UiAdminWorkflowMapper(new TagService(null)).toAdminWorkflowRowDto(model, views).getWorkflowSteps().get(0).getUsers()).hasSize(5);
        transaction.executeWithoutResult(status -> {
            WorkflowStep source = em.find(WorkflowStep.class, firstStepId);
            assertThat(Hibernate.isInitialized(source.getUsers())).isFalse();
            workflows.getStepUsers(List.of(source));
            assertThat(Hibernate.isInitialized(source.getUsers())).isFalse();
        });
    }

    @Test
    void computationUsesIndependentValuesAndKeepsTheModelAndUsersManaged() {
        transaction.executeWithoutResult(status -> {
            Workflow stored = em.find(Workflow.class, model.getId());
            User actor = users.getByEppn("owner");
            ComputedWorkflowDto computed = workflows.computeWorkflow(stored, List.of(), "owner", true);
            assertThat(names(computed.getWorkflowSteps().get(0))).containsExactlyInAnyOrder("owner", "replacement", "expired", "member");
            assertThat(names(computed.getWorkflowSteps().get(1))).containsExactly("replacement");
            assertThat(em.contains(stored)).isTrue();
            assertThat(em.contains(actor)).isTrue();
            assertThat(Hibernate.isInitialized(stored.getWorkflowSteps().get(0).getUsers())).isFalse();
            computed.getWorkflowSteps().get(0).setMultiSign(false);
            assertThat(stored.getWorkflowSteps().get(0).getMultiSign()).isTrue();
            em.flush();
        });
        transaction.executeWithoutResult(status -> {
            WorkflowStep source = em.find(WorkflowStep.class, firstStepId);
            assertThat(source.getMultiSign()).isTrue();
            assertThat(steps.getUserViews(List.of(firstStepId)).get(firstStepId)).extracting(WorkflowStepUserDto::getEppn)
                    .containsExactlyInAnyOrder("creator", "generic", "active", "expired", "group");
        });
    }

    @Test
    void submittedOptionsAndExternalProfileAreAppliedWithoutUpdatingTheModel() {
        WorkflowStepDto choice = choice(1, "external@example.org");
        choice.setMultiSign(false);
        choice.getRecipients().get(0).setName("Updated external");
        ComputedWorkflowDto computed = workflows.computeWorkflow(model, List.of(choice), "owner", false);
        assertThat(names(computed.getWorkflowSteps().get(0))).containsExactly("external");
        assertThat(computed.getWorkflowSteps().get(0).getMultiSign()).isFalse();
        transaction.executeWithoutResult(status -> {
            assertThat(users.getByEppn("external").getName()).isEqualTo("Updated external");
            assertThat(em.find(WorkflowStep.class, firstStepId).getMultiSign()).isTrue();
        });
    }

    @Test
    void importKeepsSourceLinksAutomaticStepsAndTheRecipientDtoSideEffect() {
        ComputedWorkflowDto computed = workflows.computeWorkflow(model, List.of(), "owner", false);
        WorkflowStepDto submitted = choice(1, "creator");
        Long bookId = transaction.execute(status -> {
            SignBook book = book();
            try { workflows.importWorkflow(book, computed, List.of(submitted), "owner"); }
            catch (Exception exception) { throw new RuntimeException(exception); }
            return book.getId();
        });
        assertThat(submitted.getRecipients()).extracting(RecipientWsDto::getEmail).doesNotContain("creator").hasSize(4);
        transaction.executeWithoutResult(status -> {
            SignBook book = em.find(SignBook.class, bookId);
            assertThat(book.getLiveWorkflow().getLiveWorkflowSteps()).hasSize(3);
            LiveWorkflowStep first = book.getLiveWorkflow().getLiveWorkflowSteps().get(0);
            assertThat(first.getWorkflowStep().getId()).isEqualTo(firstStepId);
            assertThat(first.getRecipients()).extracting(recipient -> recipient.getUser().getEppn())
                    .containsExactlyInAnyOrder("owner", "replacement", "expired", "member");
            LiveWorkflowStep last = book.getLiveWorkflow().getLiveWorkflowSteps().get(2);
            assertThat(last.getAutoSign()).isTrue();
            assertThat(last.getRecipients()).isEmpty();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"BasicClassWorkflow", "CreatorAndOneStepClassWorkflow", "CreatorAndTwoStepsClassWorkflow", "CreatorAndManagerClassWorkflow", "VisaAndSignClassWorkflow"})
    void generatedWorkflowsAreCalculatedWithoutMutatingSingletonDefinitionsAndKeepImportBehavior(String name) {
        transaction.executeWithoutResult(status -> {
            Workflow stored = workflows.getWorkflowByName(name);
            ClassWorkflow definition = (ClassWorkflow) workflows.getWorkflowByClassName(name);
            List<WorkflowStep> prototypes = definition.getWorkflowSteps();
            List<Set<String>> before = prototypes.stream().map(step -> step.getUsers().stream().map(User::getEppn).collect(java.util.stream.Collectors.toSet())).toList();
            ComputedWorkflowDto computed = workflows.computeWorkflow(stored, List.of(), "owner", true);
            assertThat(computed.getWorkflowSteps()).hasSize(stored.getWorkflowSteps().size());
            assertThat(computed.getWorkflowSteps()).allSatisfy(step -> assertThat(names(step)).doesNotContain("generic", "creator"));
            assertThat(prototypes.stream().map(step -> step.getUsers().stream().map(User::getEppn).collect(java.util.stream.Collectors.toSet())).toList()).isEqualTo(before);
            List<WorkflowStepDto> choices = new ArrayList<>();
            for (int i = 1; i <= computed.getWorkflowSteps().size(); i++) choices.add(choice(i, "member@example.org"));
            SignBook book = book();
            try { workflows.importWorkflow(book, computed, choices, "owner"); }
            catch (Exception exception) { throw new RuntimeException(exception); }
            em.flush();
            assertThat(book.getLiveWorkflow().getLiveWorkflowSteps()).hasSize(choices.size());
            assertThat(book.getLiveWorkflow().getLiveWorkflowSteps()).allSatisfy(step -> {
                assertThat(step.getWorkflowStep().getId()).isNotNull();
                assertThat(step.getRecipients()).anySatisfy(recipient -> assertThat(recipient.getUser().getEppn()).isEqualTo("member"));
            });
        });
    }

    @Test
    void modelWithoutStepsKeepsSubmittedSourceStepsOutsideTheSharedModel() {
        Workflow empty = transaction.execute(status -> {
            Workflow source = new Workflow();
            source.setFromCode(false);
            em.persist(source);
            return source;
        });
        ComputedWorkflowDto computed = workflows.computeWorkflow(empty, List.of(), "owner", false);
        computed.getWorkflowSteps().add(workflows.createComputedStep(choice(1, "member@example.org")));
        transaction.executeWithoutResult(status -> {
            try { workflows.importWorkflow(book(), computed, List.of(), "owner"); }
            catch (Exception exception) { throw new RuntimeException(exception); }
        });
        transaction.executeWithoutResult(status -> assertThat(em.find(Workflow.class, empty.getId()).getWorkflowSteps()).isEmpty());
    }

    @Test
    void jsonAndSetupExportKeepUserFieldsAndWorkflowStepOrder() throws Exception {
        String json = workflows.getByIdJson(model.getId().toString());
        assertThat(mapper.readTree(json).path("workflowSteps").get(0).path("id").asLong()).isEqualTo(firstStepId);
        assertThat(mapper.readTree(json).path("workflowSteps").get(0).path("users")).hasSize(5);
        assertThat(json).contains("hidedPhone", "creator@example.org", "favoriteSignRequestParams");
        String setup = new String(workflows.getJsonWorkflowSetup(model.getId()).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(mapper.readTree(setup).path("workflowSteps").get(0).path("users")).hasSize(5);
        assertThat(workflows.getAllWorkflowsJson()).contains("creator@example.org");
    }

    @Test
    void businessRemovalAndAnonymizationAreExplicitAndAtomic() {
        transaction.executeWithoutResult(status -> {
            steps.removeStepRecipient(model.getId(), firstStepId, "active");
            steps.anonymize("active");
            em.flush();
            assertThat(em.createQuery("select count(s) from WorkflowStep s join s.users u where u.eppn = 'active'", Long.class).getSingleResult()).isZero();
            status.setRollbackOnly();
        });
        transaction.executeWithoutResult(status -> assertThat(em.createQuery("select count(s) from WorkflowStep s join s.users u where u.eppn = 'active'", Long.class).getSingleResult()).isEqualTo(2));
    }

    @Test
    void wizardReadsSnapshotsOutsideTheServiceTransaction() {
        org.esupportail.esupsignature.dto.page.user.wiz.WorkflowViewDto view = transaction.execute(status -> new UiWorkflowMapper(workflows).toWorkflowViewDto(em.find(Workflow.class, model.getId()), null, "owner"));
        assertThat(view.getWorkflowSteps().get(0).getUsers()).hasSize(5);
        assertThat(view.getWorkflowSteps().get(0).getUsers()).anySatisfy(user -> {
            assertThat(user.getEppn()).isEqualTo("active");
            assertThat(user.getCurrentReplaceByUser().getEppn()).isEqualTo("replacement");
        });
    }

    @Test
    void exportGraphFetchesManyUsersAndTheirSimpleRolesInOneQuery() {
        Long workflowId = transaction.execute(status -> {
            Workflow workflow = new Workflow();
            workflow.setFromCode(false);
            em.persist(workflow);
            WorkflowStep source = step(workflow);
            for (int i = 0; i < 40; i++) {
                User user = user("export-" + i, UserType.shib);
                user.getRoles().add("ROLE_EXTRA");
                SignRequestParams favorite = new SignRequestParams();
                em.persist(favorite);
                user.setFavoriteSignRequestParams(favorite);
                source.getUsers().add(user);
            }
            return workflow.getId();
        });
        sessionFactory.getStatistics().clear();
        transaction.executeWithoutResult(status -> {
            List<WorkflowStep> exported = repositories.getRepository(WorkflowRepository.class).findStepsWithUsersForExport(Set.of(workflowId));
            assertThat(exported).hasSize(1);
            assertThat(exported.get(0).getUsers()).hasSize(40);
            assertThat(exported.get(0).getUsers()).allSatisfy(user -> {
                assertThat(Hibernate.isInitialized(user.getRoles())).isTrue();
                assertThat(Hibernate.isInitialized(user.getFavoriteSignRequestParams())).isTrue();
            });
        });
        assertThat(sessionFactory.getStatistics().getPrepareStatementCount()).isEqualTo(1);
    }

    @Test
    void exportLoadsBookCreatorsViewersAndRecipientsWithTheirFavoritesInOneQuery() {
        Long bookId = transaction.execute(status -> {
            SignBook book = book();
            book.getLiveWorkflow().setWorkflow(em.find(Workflow.class, model.getId()));
            for (int i = 0; i < 30; i++) {
                User user = user("book-export-" + i, UserType.shib);
                SignRequestParams favorite = new SignRequestParams();
                favorite.setSignWidth(150 + i);
                em.persist(favorite);
                user.setFavoriteSignRequestParams(favorite);
                book.getTeam().add(user);
            }
            SignRequest request = new SignRequest();
            request.setParentSignBook(book);
            em.persist(request);
            User author = user("export-author", UserType.shib);
            request.setCreateBy(author);
            User viewer = user("export-viewer", UserType.shib);
            request.getViewedBy().add(viewer);
            Comment comment = new Comment();
            comment.setCreateBy(user("export-commenter", UserType.shib));
            em.persist(comment);
            request.getComments().add(comment);
            Recipient recipient = new Recipient();
            recipient.setUser(user("export-recipient", UserType.shib));
            em.persist(recipient);
            Action action = new Action();
            em.persist(action);
            request.getRecipientHasSigned().put(recipient, action);
            return book.getId();
        });
        sessionFactory.getStatistics().clear();
        List<User> loaded = transaction.execute(status -> repositories.getRepository(UserRepository.class)
                .findSignBookUsersForExport(Set.of(bookId)));
        assertThat(sessionFactory.getStatistics().getPrepareStatementCount()).isEqualTo(1);
        assertThat(loaded).hasSize(35);
        assertThat(loaded).extracting(User::getEppn).contains("export-author", "export-viewer", "export-commenter", "export-recipient");
        assertThat(loaded.stream().filter(user -> user.getEppn().startsWith("book-export-"))).allSatisfy(user -> {
            assertThat(Hibernate.isInitialized(user.getFavoriteSignRequestParams())).isTrue();
            assertThat(user.getFavoriteSignRequestParams().getSignWidth()).isBetween(150, 179);
        });
    }

    @Test
    void replacementProjectionHonorsStrictDateBoundsAndDoesNotFollowAReplacementChain() {
        Date now = new Date();
        Long userId = transaction.execute(status -> {
            User user = users.getByEppn("active");
            users.getByEppn("replacement").setReplaceByUser(users.getByEppn("member"));
            user.setReplaceBeginDate(now);
            user.setReplaceEndDate(null);
            return user.getId();
        });
        UserRepository repository = repositories.getRepository(UserRepository.class);
        assertThat(repository.findWorkflowUserViews(Set.of(userId), now).get(0).getReplacementId()).isNull();
        transaction.executeWithoutResult(status -> {
            User user = em.find(User.class, userId);
            user.setReplaceBeginDate(null);
            user.setReplaceEndDate(now);
        });
        assertThat(repository.findWorkflowUserViews(Set.of(userId), now).get(0).getReplacementId()).isNull();
        transaction.executeWithoutResult(status -> em.find(User.class, userId).setReplaceEndDate(null));
        WorkflowStepUserDto view = users.getWorkflowUserViews(List.of(userId)).get(userId);
        assertThat(view.getCurrentReplaceByUser().getEppn()).isEqualTo("replacement");
        assertThat(view.getCurrentReplaceByUser().getCurrentReplaceByUser()).isNull();
    }

    @Test
    void javaPrototypeParticipantsRemainVisibleInAdminLists() {
        BasicClassWorkflow definition = new BasicClassWorkflow(users);
        org.esupportail.esupsignature.dto.page.admin.AdminWorkflowListViewDto.RowDto row =
                new UiAdminWorkflowMapper(new TagService(null)).toAdminWorkflowRowDto(definition, workflows.getStepUsers(definition.getWorkflowSteps()));
        assertThat(row.getWorkflowSteps().get(0).getUsers()).hasSize(1);
    }

    @Test
    void temporaryUserFallbackDoesNotLoadWorkflowStepEntities() {
        Long bookId = transaction.execute(status -> {
            Workflow source = em.find(Workflow.class, model.getId());
            step(source, users.getByEppn("external"));
            SignBook book = book();
            book.getLiveWorkflow().setWorkflow(source);
            return book.getId();
        });
        transaction.executeWithoutResult(status -> {
            SignBook book = em.find(SignBook.class, bookId);
            sessionFactory.getStatistics().clear();
            assertThat(users.getTempUsers(book)).extracting(User::getEppn).containsExactly("external");
            assertThat(sessionFactory.getStatistics().getEntityStatistics(WorkflowStep.class.getName()).getLoadCount()).isZero();
        });
    }

    @Test
    void signRequestExportIncludesSourceStepsOutsideAnInitiallyEmptyModel() {
        Long requestId = transaction.execute(status -> {
            Workflow source = new Workflow();
            source.setFromCode(false);
            em.persist(source);
            ComputedWorkflowDto computed = workflows.computeWorkflow(source, List.of(), "owner", false);
            computed.getWorkflowSteps().add(workflows.createComputedStep(choice(1, "member@example.org")));
            SignBook book = book();
            try { workflows.importWorkflow(book, computed, List.of(), "owner"); }
            catch (Exception exception) { throw new RuntimeException(exception); }
            SignRequest request = new SignRequest();
            request.setParentSignBook(book);
            em.persist(request);
            return request.getId();
        });
        transaction.executeWithoutResult(status -> {
            List<WorkflowStep> exported = repositories.getRepository(SignRequestRepository.class).findWorkflowStepsForJson(requestId);
            assertThat(exported).hasSize(1);
            assertThat(Hibernate.isInitialized(exported.get(0).getUsers())).isTrue();
            assertThat(exported.get(0).getUsers()).extracting(User::getEppn).containsExactly("member");
        });
    }

    @Test
    void stepOrderFollowsTheOrderColumnInsteadOfStepIdentifiers() {
        Workflow source = transaction.execute(status -> {
            Workflow workflow = new Workflow();
            workflow.setFromCode(false);
            em.persist(workflow);
            step(workflow, users.getByEppn("member"));
            step(workflow, users.getByEppn("replacement"));
            Collections.reverse(workflow.getWorkflowSteps());
            return workflow;
        });
        List<Long> expected = source.getWorkflowSteps().stream().map(WorkflowStep::getId).toList();
        assertThat(expected.get(0)).isGreaterThan(expected.get(1));
        ComputedWorkflowDto computed = workflows.computeWorkflow(source, List.of(), "owner", true);
        assertThat(computed.getWorkflowSteps()).extracting(ComputedWorkflowDto.StepDto::getId).containsExactlyElementsOf(expected);
        transaction.executeWithoutResult(status -> {
            Workflow loaded = em.find(Workflow.class, source.getId());
            assertThat(new UiWorkflowMapper(workflows).toWorkflowViewDto(loaded, null, "owner").getWorkflowSteps())
                    .extracting(org.esupportail.esupsignature.dto.page.user.wiz.WorkflowViewDto.WorkflowStepDto::getId).containsExactlyElementsOf(expected);
        });
    }

    @Test
    void failedComputationRollsBackEarlierExternalProfileChanges() {
        WorkflowStepDto first = choice(1, "external@example.org");
        first.getRecipients().get(0).setName("Should roll back");
        WorkflowStepDto invalid = choice(2, "member@example.org");
        invalid.getRecipients().get(0).setStep(null);
        assertThatThrownBy(() -> workflows.computeWorkflow(model, List.of(first, invalid), "owner", false))
                .isInstanceOf(org.esupportail.esupsignature.exception.EsupSignatureRuntimeException.class);
        transaction.executeWithoutResult(status -> assertThat(users.getByEppn("external").getName()).isEqualTo("External"));
    }

    @Test
    void participantAndCreatorSuggestionsRespectTeamsAndWorkflowScopes() {
        transaction.executeWithoutResult(status -> {
            User owner = users.getByEppn("owner");
            User member = users.getByEppn("member");
            User external = users.getByEppn("external");
            SignBook accessible = participantBook(owner, member, model);
            Workflow otherWorkflow = new Workflow();
            em.persist(otherWorkflow);
            SignBook outside = participantBook(external, external, otherWorkflow);
            User historical = users.getByEppn("active");
            Recipient historicalRecipient = new Recipient();
            historicalRecipient.setUser(historical);
            em.persist(historicalRecipient);
            Action action = new Action();
            em.persist(action);
            accessible.getSignRequests().getFirst().getRecipientHasSigned().put(historicalRecipient, action);
            SignBookRepository repository = repositories.getRepository(SignBookRepository.class);
            PageRequest limit = PageRequest.of(0, 20);
            em.flush();

            assertThat(repository.searchParticipants(false, null, owner, "%example%", null, limit))
                    .extracting(participant -> participant.getEmail()).containsExactlyInAnyOrder(member.getEmail(), historical.getEmail());
            assertThat(repository.searchParticipants(false, null, owner, null, external.getEmail(), limit)).isEmpty();
            assertThat(repository.searchParticipants(false, model.getId(), null, "%example%", null, limit))
                    .extracting(participant -> participant.getEmail()).containsExactlyInAnyOrder(member.getEmail(), historical.getEmail());
            assertThat(repository.searchParticipants(false, model.getId(), null, null, external.getEmail(), limit)).isEmpty();
            assertThat(repository.searchParticipants(true, null, null, "%example%", null, limit))
                    .extracting(participant -> participant.getEmail()).containsExactlyInAnyOrder(member.getEmail(), historical.getEmail(), external.getEmail());
            assertThat(repository.searchCreators(false, null, owner, null, external.getEppn(), limit)).isEmpty();
            assertThat(repository.searchCreators(false, model.getId(), null, null, external.getEppn(), limit)).isEmpty();
            assertThat(repository.findSignBooksAllPaged(member, null, false, null, null, null,
                    new Date(0), new Date(Long.MAX_VALUE / 1000), SignBookDateFilters.NONE, limit,
                    false, List.of(-1L), List.of(-1L), 0)).containsExactly(accessible);
            assertThat(repository.findSignBooksAllPaged(external, null, false, null, null, null,
                    new Date(0), new Date(Long.MAX_VALUE / 1000), SignBookDateFilters.NONE, limit,
                    false, List.of(-1L), List.of(-1L), 0)).containsExactly(outside);
        });
    }

    @Test
    void participantLoginSearchIncludesDeletedRequestsForAdminsAndKeepsUserScope() {
        transaction.executeWithoutResult(status -> {
            User owner = users.getByEppn("owner");
            User outsider = users.getByEppn("external");
            User participant = user("esupdem", UserType.shib);
            participant.setFirstname("Démo");
            participant.setName("Esup");
            participant.setEmail("demo-signature@example.org");
            SignBook signBook = participantBook(owner, participant, model);
            signBook.setStatus(SignRequestStatus.deleted);
            signBook.setDeleted(true);
            em.flush();
            SignBookRepository signBookRepository = repositories.getRepository(SignBookRepository.class);
            PageRequest limit = PageRequest.of(0, 20);

            assertThat(signBookRepository.searchParticipants(true, null, null, "%esupdem%", null, limit))
                    .extracting(result -> result.getEppn()).containsExactly("esupdem");
            assertThat(signBookRepository.searchParticipants(false, model.getId(), null, "%esupdem%", null, limit))
                    .extracting(result -> result.getEppn()).containsExactly("esupdem");
            assertThat(signBookRepository.searchParticipants(false, null, owner, "%esupdem%", null, limit)).isEmpty();

            signBook.setStatus(SignRequestStatus.pending);
            signBook.setDeleted(null);
            em.flush();
            assertThat(signBookRepository.searchParticipants(false, null, owner, "%esupdem%", null, limit))
                    .extracting(result -> result.getEmail()).containsExactly("demo-signature@example.org");
            assertThat(signBookRepository.searchParticipants(false, null, outsider, "%esupdem%", null, limit)).isEmpty();
        });
    }

    private SignBook participantBook(User owner, User participant, Workflow workflow) {
        SignBook signBook = book();
        signBook.setCreateBy(owner);
        signBook.getTeam().add(owner);
        signBook.setStatus(SignRequestStatus.pending);
        signBook.setCreateDate(new Date());
        signBook.getLiveWorkflow().setWorkflow(workflow);
        LiveWorkflowStep liveWorkflowStep = new LiveWorkflowStep();
        liveWorkflowStep.setSignType(SignType.signature);
        em.persist(liveWorkflowStep);
        signBook.getLiveWorkflow().getLiveWorkflowSteps().add(liveWorkflowStep);
        Recipient recipient = new Recipient();
        recipient.setUser(participant);
        em.persist(recipient);
        liveWorkflowStep.getRecipients().add(recipient);
        SignRequest signRequest = new SignRequest();
        signRequest.setParentSignBook(signBook);
        em.persist(signRequest);
        signBook.getSignRequests().add(signRequest);
        return signBook;
    }

    @Test
    void personalWorkflowSaveCommitsGeneralSettingsAndAllModifiedStepsTogether() {
        PersonalWorkflowUpdateDto update = personalWorkflowUpdate();
        workflows.savePersonalWorkflow(model.getId(), update);
        transaction.executeWithoutResult(status -> {
            Workflow saved = em.find(Workflow.class, model.getId());
            assertThat(saved.getDescription()).isEqualTo("Changed workflow");
            assertThat(saved.getWorkflowSteps().get(0).getDescription()).isEqualTo("Changed first");
            assertThat(saved.getWorkflowSteps().get(1).getDescription()).isEqualTo("Changed second");
            assertThat(saved.getWorkflowSteps().get(0).getAutoSign()).isFalse();
            assertThat(saved.getWorkflowSteps().get(2).getAutoSign()).isTrue();
        });
    }

    @Test
    void personalWorkflowSaveRollsBackEverythingWhenALaterStepFails() {
        PersonalWorkflowUpdateDto update = personalWorkflowUpdate();
        update.getSteps().get(1).setMinSignLevel(org.esupportail.esupsignature.entity.enums.SignLevel.qualified);
        update.getSteps().get(1).setMaxSignLevel(org.esupportail.esupsignature.entity.enums.SignLevel.simple);
        String description = transaction.execute(status -> em.find(Workflow.class, model.getId()).getDescription());
        assertThatThrownBy(() -> workflows.savePersonalWorkflow(model.getId(), update)).isInstanceOf(RuntimeException.class);
        transaction.executeWithoutResult(status -> {
            Workflow saved = em.find(Workflow.class, model.getId());
            assertThat(saved.getDescription()).isEqualTo(description);
            assertThat(saved.getWorkflowSteps().get(0).getDescription()).isNull();
            assertThat(saved.getWorkflowSteps().get(1).getDescription()).isNull();
        });
    }

    @Test
    void personalWorkflowSaveRejectsStepsOutsideTheWorkflowBeforeSaving() {
        PersonalWorkflowUpdateDto update = personalWorkflowUpdate();
        update.getSteps().get(1).setId(-1L);
        assertThatThrownBy(() -> workflows.savePersonalWorkflow(model.getId(), update)).isInstanceOf(RuntimeException.class);
        transaction.executeWithoutResult(status -> assertThat(em.find(WorkflowStep.class, firstStepId).getDescription()).isNull());
    }

    private PersonalWorkflowUpdateDto personalWorkflowUpdate() {
        PersonalWorkflowUpdateDto update = new PersonalWorkflowUpdateDto();
        update.setGeneralChanged(true);
        update.setName("Changed workflow");
        List<Long> ids = transaction.execute(status -> em.find(Workflow.class, model.getId()).getWorkflowSteps()
                .stream().map(WorkflowStep::getId).toList());
        for (int index = 0; index < 2; index++) {
            PersonalWorkflowUpdateDto.StepUpdateDto stepUpdateDto = new PersonalWorkflowUpdateDto.StepUpdateDto();
            stepUpdateDto.setId(ids.get(index));
            stepUpdateDto.setSignType(SignType.signature);
            if (index == 0) {
                stepUpdateDto.setDescription("Changed first");
            } else {
                stepUpdateDto.setDescription("Changed second");
            }
            update.getSteps().add(stepUpdateDto);
        }
        return update;
    }

    private void fixture() throws Exception {
        transaction.executeWithoutResult(status -> {
            User owner = user("owner", UserType.shib);
            User creator = user("creator", UserType.system);
            User generic = user("generic", UserType.system);
            User replacement = user("replacement", UserType.shib);
            owner.setReplaceByUser(replacement);
            User active = user("active", UserType.shib);
            active.setPhone("0123456789");
            active.setReplaceByUser(replacement);
            active.setReplaceBeginDate(new Date(0));
            active.setReplaceEndDate(new Date(System.currentTimeMillis() + 86400000));
            User expired = user("expired", UserType.shib);
            expired.setReplaceByUser(replacement);
            expired.setReplaceEndDate(new Date(0));
            User member = user("member", UserType.shib);
            member.setReplaceByUser(replacement);
            User group = user("group", UserType.group);
            user("external", UserType.external);
            user("president", UserType.shib).setEmail("president@univ-ville.fr");
            model = new Workflow();
            model.setFromCode(false);
            model.setCreateBy(owner);
            em.persist(model);
            firstStepId = step(model, creator, generic, active, expired, group).getId();
            step(model, active);
            step(model).setAutoSign(true);
            for (ClassWorkflow definition : definitions) {
                Workflow generated = new Workflow();
                generated.setName(definition.getName());
                generated.setFromCode(true);
                em.persist(generated);
                try {
                    for (WorkflowStep prototype : definition.generateWorkflowSteps("creator", null)) {
                        WorkflowStep stored = step(generated, prototype.getUsers().toArray(new User[0]));
                        stored.setSignType(prototype.getSignType());
                        stored.setChangeable(prototype.getChangeable());
                    }
                } catch (Exception exception) { throw new RuntimeException(exception); }
            }
        });
    }

    private User user(String login, UserType type) {
        User user = new User();
        user.setEppn(login);
        user.setEmail(login + "@example.org");
        user.setName(login);
        user.setUserType(type);
        user.getRoles().add("ROLE_USER");
        em.persist(user);
        return user;
    }

    private WorkflowStep step(Workflow workflow, User... members) {
        WorkflowStep step = new WorkflowStep();
        step.setSignType(SignType.signature);
        step.setChangeable(true);
        step.getUsers().addAll(Arrays.asList(members));
        em.persist(step);
        workflow.getWorkflowSteps().add(step);
        return step;
    }

    private SignBook book() {
        SignBook book = new SignBook();
        book.setCreateBy(users.getByEppn("owner"));
        LiveWorkflow live = new LiveWorkflow();
        em.persist(live);
        book.setLiveWorkflow(live);
        em.persist(book);
        return book;
    }

    private WorkflowStepDto choice(int number, String email) {
        WorkflowStepDto choice = new WorkflowStepDto();
        choice.setStepNumber(number);
        RecipientWsDto recipient = new RecipientWsDto(email);
        recipient.setStep(number);
        choice.getRecipients().add(recipient);
        return choice;
    }

    private List<String> names(ComputedWorkflowDto.StepDto step) {
        return step.getUsers().stream().map(WorkflowStepUserDto::getEppn).toList();
    }

    @SuppressWarnings("unchecked")
    private <T> T transactional(T target) {
        ProxyFactory proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactionManager, new AnnotationTransactionAttributeSource()));
        return (T) proxy.getProxy();
    }
}
