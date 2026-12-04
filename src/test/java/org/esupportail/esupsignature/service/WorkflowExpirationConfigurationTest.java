package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.dto.mapper.UiAdminWorkflowMapper;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.repository.WorkflowRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Answers.CALLS_REAL_METHODS;
import static org.mockito.Mockito.*;


class WorkflowExpirationConfigurationTest {

    private final User user = new User();
    private final UserService userService = mock(UserService.class);
    private final SignBookRepository bookRepository = mock(SignBookRepository.class);
    private final WorkflowRepository workflowRepository = mock(WorkflowRepository.class);
    private final SignBookService service = mock(SignBookService.class, CALLS_REAL_METHODS);

    WorkflowExpirationConfigurationTest() {
        user.setId(1L);
        user.setEppn("creator");
        when(userService.getByEppn("creator")).thenReturn(user);
        ReflectionTestUtils.setField(service, "userService", userService);
        ReflectionTestUtils.setField(service, "signBookRepository", bookRepository);
        ReflectionTestUtils.setField(service, "workflowRepository", workflowRepository);
        ReflectionTestUtils.setField(service, "liveWorkflowService", mock(LiveWorkflowService.class));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {-1, 0, 1, 7, 30})
    void initializesExpirationFromTheCreationDate(Integer days) {
        Workflow workflow = new Workflow();
        workflow.setNbDaysBeforeExpire(days);

        SignBook book = service.createSignBook("Document", workflow, "Circuit", "creator", false, null);

        assertExpiration(book, days);
        verify(bookRepository).save(book);
    }

    @Test
    void createsRequestsWithoutAWorkflowWithoutExpiration() {
        SignBook book = service.createSignBook("Document", null, "Circuit", "creator", false, null);
        assertThat(book.getExpireDate()).isNull();
    }

    @Test
    void usesTheOriginalCreationDateWhenTheWizardSelectsAWorkflow() {
        Workflow workflow = new Workflow();
        workflow.setNbDaysBeforeExpire(5);
        when(workflowRepository.findById(2L)).thenReturn(Optional.of(workflow));
        SignBook book = new SignBook();
        book.setCreateBy(user);
        book.setCreateDate(new Date(1700000000000L));
        book.setLiveWorkflow(new LiveWorkflow());
        doReturn(book).when(service).getById(7L);

        service.initSignBook(7L, 2L, "creator");

        assertExpiration(book, 5);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {-1, 0, 12})
    void savesTheConfiguredDelayAndExposesItInTheAdminView(Integer days) {
        user.setRoles(Set.of("ROLE_ADMIN"));
        Workflow stored = new Workflow();
        stored.setId(2L);
        stored.setNbDaysBeforeExpire(5);
        stored.setExternalAuths(new HashSet<>());
        Workflow submitted = new Workflow();
        submitted.setId(2L);
        submitted.setNbDaysBeforeExpire(days);
        submitted.setExternalAuths(new HashSet<>());
        UserShareService shares = mock(UserShareService.class);
        when(shares.getByWorkflowId(2L)).thenReturn(List.of());
        WorkflowService workflows = mock(WorkflowService.class, CALLS_REAL_METHODS);
        doReturn(stored).when(workflows).getById(2L);
        ReflectionTestUtils.setField(workflows, "tagService", mock(TagService.class));
        ReflectionTestUtils.setField(workflows, "userService", userService);
        ReflectionTestUtils.setField(workflows, "userShareService", shares);
        ReflectionTestUtils.setField(workflows, "workflowRepository", workflowRepository);

        Workflow updated = workflows.update(submitted, user, null, null, "creator");

        assertThat(updated.getNbDaysBeforeExpire()).isEqualTo(days);
        assertThat(new UiAdminWorkflowMapper(new TagService(null)).toAdminWorkflowUpdateWorkflowDto(updated, java.util.Map.of()).getNbDaysBeforeExpire())
                .isEqualTo(days);
        verify(workflowRepository).save(stored);
    }

    private void assertExpiration(SignBook book, Integer days) {
        if (days == null || days <= 0) {
            assertThat(book.getExpireDate()).isNull();
        } else {
            Calendar expected = Calendar.getInstance();
            expected.setTime(book.getCreateDate());
            expected.add(Calendar.DAY_OF_MONTH, days);
            assertThat(book.getExpireDate()).isEqualTo(expected.getTime());
        }
    }
}
