package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.dto.ws.WorkflowStepDto;
import org.esupportail.esupsignature.entity.*;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WorkflowMutationRestrictionsTest {
    private final SignBookService signBookService = mock(SignBookService.class, CALLS_REAL_METHODS);
    private final SignRequestService signRequestService = mock(SignRequestService.class);
    private final UserService userService = mock(UserService.class);
    private final SignBookRepository signBookRepository = mock(SignBookRepository.class);
    private final LiveWorkflowStepService liveWorkflowStepService = mock(LiveWorkflowStepService.class);
    private final SignBook signBook = new SignBook();
    private final SignRequest signRequest = new SignRequest();
    private final Workflow workflow = new Workflow();
    private final LiveWorkflowStep liveWorkflowStep = new LiveWorkflowStep();
    private final User creator = new User();

    @BeforeEach
    void setUp() {
        creator.setEppn("creator");
        creator.setEmail("creator@example.org");
        when(userService.getByEppn("creator")).thenReturn(creator);
        when(userService.getSystemUser()).thenReturn(new User());
        when(userService.getSchedulerUser()).thenReturn(new User());
        signBook.setId(7L);
        signBook.setCreateBy(creator);
        signBook.setStatus(SignRequestStatus.pending);
        LiveWorkflow liveWorkflow = mock(LiveWorkflow.class);
        when(liveWorkflow.getWorkflow()).thenReturn(workflow);
        when(liveWorkflow.getCurrentStep()).thenReturn(liveWorkflowStep);
        when(liveWorkflow.getCurrentStepNumber()).thenReturn(1);
        signBook.setLiveWorkflow(liveWorkflow);
        liveWorkflowStep.setRepeatable(true);
        liveWorkflowStep.setRepeatableSignType(SignType.visa);
        signRequest.setParentSignBook(signBook);
        signBook.getSignRequests().add(signRequest);
        signRequest.setStatus(SignRequestStatus.pending);
        doReturn(signBook).when(signBookService).getById(7L);
        when(signRequestService.getById(42L)).thenReturn(signRequest);
        doReturn(true).when(signBookService).checkUserSignRights(signRequest, "creator", "creator");
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        ReflectionTestUtils.setField(signBookService, "messageSource", messageSource);
        ReflectionTestUtils.setField(signBookService, "userService", userService);
        ReflectionTestUtils.setField(signBookService, "signRequestService", signRequestService);
        ReflectionTestUtils.setField(signBookService, "signBookRepository", signBookRepository);
        ReflectionTestUtils.setField(signBookService, "liveWorkflowStepService", liveWorkflowStepService);
    }

    @Test
    void creatorCannotRemoveStepsWhenUpdatesAreDisabled() {
        workflow.setDisableUpdateByCreator(true);
        assertThatThrownBy(() -> signBookService.removeStep(7L, 0, "creator"))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(liveWorkflowStepService);
    }

    @Test
    void wizardDeletionRequiresDraftAndUpdatePermission() {
        assertThat(signBookService.removeWizardStep(7L, 1L, "creator")).isFalse();
        signBook.setStatus(SignRequestStatus.draft);
        workflow.setDisableUpdateByCreator(true);
        assertThat(signBookService.removeWizardStep(7L, 1L, "creator")).isFalse();
        verifyNoInteractions(liveWorkflowStepService);
    }

    @Test
    void definitiveDeletionHonorsCreatorLockBeforeAnyMutation() {
        workflow.setDisableDeleteByCreator(true);
        assertThatThrownBy(() -> signBookService.deleteDefinitive(7L, "creator"))
                .isInstanceOf(AccessDeniedException.class);
        verify(signBook.getLiveWorkflow(), never()).setCurrentStep(any());
        verifyNoInteractions(signBookRepository, liveWorkflowStepService, signRequestService);
    }

    @Test
    void individualDefinitiveDeletionHonorsCreatorLock() {
        SignRequestService requestService = mock(SignRequestService.class, CALLS_REAL_METHODS);
        doReturn(signRequest).when(requestService).getById(42L);
        doReturn(false).when(requestService).isDeletetable(signRequest, "creator");
        ReflectionTestUtils.setField(requestService, "userService", userService);
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        ReflectionTestUtils.setField(requestService, "messageSource", messageSource);
        assertThatThrownBy(() -> requestService.deleteDefinitive(42L, "creator"))
                .isInstanceOf(AccessDeniedException.class);
        verify(requestService, never()).deleteDefinitive(42L, "creator", true);
    }

    @Test
    void updateLockStillAllowsWorkflowManager() {
        workflow.setDisableUpdateByCreator(true);
        assertThat(signBookService.checkUserUpdateRights(7L, "creator")).isFalse();
        workflow.getManagers().add(creator.getEmail());
        assertThat(signBookService.checkUserUpdateRights(7L, "creator")).isTrue();
    }

    @Test
    void repeatableAdditionRejectsNonRepeatableStepsAndWrongPositions() throws Exception {
        WorkflowStepDto step = new WorkflowStepDto();
        step.setSignType(SignType.visa);
        doNothing().when(signBookService).addLiveStep(anyLong(), any(), anyInt(), anyString());
        liveWorkflowStep.setRepeatable(false);
        assertThatThrownBy(() -> signBookService.addRepeatableStep(42L, step, "creator", "creator"))
                .isInstanceOf(AccessDeniedException.class);
        liveWorkflowStep.setRepeatable(true);
        step.setStepNumber(0);
        assertThatThrownBy(() -> signBookService.addRepeatableStep(42L, step, "creator", "creator"))
                .isInstanceOf(AccessDeniedException.class);
        step.setStepNumber(1);
        step.setSignType(SignType.hiddenVisa);
        assertThatThrownBy(() -> signBookService.addRepeatableStep(42L, step, "creator", "creator"))
                .isInstanceOf(AccessDeniedException.class);
        verify(signBookService, never()).addLiveStep(anyLong(), any(), anyInt(), anyString());
        step.setSignType(SignType.visa);
        step.setRepeatable(false);
        signBookService.addRepeatableStep(42L, step, "creator", "creator");
        assertThat(step.getRepeatable()).isTrue();
        verify(signBookService).addLiveStep(7L, step, 1, "creator");
    }

    @Test
    void repeatableAdditionChecksSignerAndRequestStatus() throws Exception {
        WorkflowStepDto step = new WorkflowStepDto();
        step.setSignType(SignType.visa);
        doNothing().when(signBookService).addLiveStep(anyLong(), any(), anyInt(), anyString());
        signRequest.setStatus(SignRequestStatus.completed);
        assertThatThrownBy(() -> signBookService.addRepeatableStep(42L, step, "creator", "creator"))
                .isInstanceOf(AccessDeniedException.class);
        signRequest.setStatus(SignRequestStatus.pending);
        doReturn(false).when(signBookService).checkUserSignRights(signRequest, "creator", "creator");
        assertThatThrownBy(() -> signBookService.addRepeatableStep(42L, step, "creator", "creator"))
                .isInstanceOf(AccessDeniedException.class);
        verify(signBookService, never()).addLiveStep(anyLong(), any(), anyInt(), anyString());
    }
}
