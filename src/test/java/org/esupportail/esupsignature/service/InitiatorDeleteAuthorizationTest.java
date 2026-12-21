package org.esupportail.esupsignature.service;

import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.repository.SignRequestRepository;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InitiatorDeleteAuthorizationTest {
    private final SignBookService signBookService = mock(SignBookService.class, CALLS_REAL_METHODS);
    private final SignRequestService signRequestService = mock(SignRequestService.class, CALLS_REAL_METHODS);
    private final UserService userService = mock(UserService.class);
    private final WorkflowService workflowService = mock(WorkflowService.class);
    private final Workflow workflow = new Workflow();
    private final SignBook signBook = new SignBook();
    private final SignRequest signRequest = new SignRequest();
    private final User owner = user("system");
    private final User initiator = user("initiator");
    private final PreAuthorizeService preAuthorizeService = new PreAuthorizeService(userService, signBookService,
            null, signRequestService, null, null, workflowService, null, null, null);

    @BeforeEach
    void setUp() {
        workflow.setId(3L);
        workflow.setOwnerSystem(true);
        workflow.setFromCode(false);
        workflow.setDisableDeleteByCreator(true);
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.setWorkflow(workflow);
        signBook.setId(1L);
        signBook.setLiveWorkflow(liveWorkflow);
        signBook.setCreateBy(owner);
        signBook.setInitiateBy(initiator);
        signRequest.setId(2L);
        signRequest.setParentSignBook(signBook);
        signRequest.setCreateBy(owner);
        signRequest.setInitiateBy(initiator);
        ReflectionTestUtils.setField(signBookService, "userService", userService);
        ReflectionTestUtils.setField(signRequestService, "userService", userService);
        doReturn(signBook).when(signBookService).getById(1L);
        doReturn(false).when(signBookService).checkUserManageRights(anyLong(), anyString());
        doReturn(signRequest).when(signRequestService).getById(2L);
        when(workflowService.getById(3L)).thenReturn(workflow);
        when(userService.getByEppn(anyString())).thenAnswer(invocation -> user(invocation.getArgument(0)));
    }

    @ParameterizedTest
    @CsvSource({"true,initiator,true", "false,initiator,false", "true,other,false", "true,system,false"})
    void grantsOnlyTheConfiguredInitiatorDeletionRights(boolean enabled, String userEppn, boolean allowed) {
        workflow.setAllowDeleteByInitiator(enabled);
        assertThat(preAuthorizeService.signBookDelete(1L, userEppn)).isEqualTo(allowed);
        assertThat(preAuthorizeService.signRequestDelete(2L, userEppn)).isEqualTo(allowed);
        assertThat(signBookService.canInitiatorDelete(signBook, userEppn)).isEqualTo(allowed);
        assertThat(signRequestService.isDeletetable(signRequest, userEppn)).isEqualTo(allowed);
        assertThat(preAuthorizeService.signBookManage(1L, userEppn)).isFalse();
        ReflectionTestUtils.setField(signBookService, "signBookRepository", mock(SignBookRepository.class));
        ReflectionTestUtils.invokeMethod(signBookService, "buildSignBookListItemContext", List.of(signBook), "represented", userEppn, true);
        assertThat(signBook.getDeleteableByCurrentUser()).isEqualTo(allowed);
    }

    @Test
    void keepsLegacyOwnerFallbackAndRejectsMissingWorkflow() {
        workflow.setAllowDeleteByInitiator(true);
        signBook.setInitiateBy(null);
        signRequest.setInitiateBy(null);
        assertThat(preAuthorizeService.signRequestDelete(2L, "initiator")).isFalse();
        assertThat(preAuthorizeService.signRequestDelete(2L, "system")).isTrue();
        assertThat(preAuthorizeService.signBookDelete(1L, "system")).isTrue();
        signBook.setLiveWorkflow(null);
        assertThat(signBookService.canInitiatorDelete(signBook, "initiator")).isFalse();
        assertThat(signRequestService.canInitiatorDelete(signRequest, "initiator")).isFalse();
    }

    @Test
    void allowsInitiatorToPermanentlyDeleteEvenWhenOwnerDeletionIsDisabled() {
        workflow.setAllowDeleteByInitiator(true);
        when(userService.getSystemUser()).thenReturn(owner);
        when(userService.getSchedulerUser()).thenReturn(user("scheduler"));
        SignBookRepository signBookRepository = mock(SignBookRepository.class);
        DataService dataService = mock(DataService.class);
        ReflectionTestUtils.setField(signBookService, "signBookRepository", signBookRepository);
        ReflectionTestUtils.setField(signBookService, "dataService", dataService);
        assertThat(signBookService.deleteDefinitive(1L, "initiator")).isTrue();
        verify(signBookRepository).delete(signBook);
        verify(dataService).deleteBySignBook(signBook);
        assertThat(signBookService.deleteDefinitive(1L, "other")).isFalse();
        verifyNoMoreInteractions(signBookRepository);
    }

    @Test
    void recordsAuthenticatedInitiatorSeparatelyFromOwnerAtCreation() {
        when(userService.getByEppn("system")).thenReturn(owner);
        when(userService.getByEppn("initiator")).thenReturn(initiator);
        ReflectionTestUtils.setField(signBookService, "liveWorkflowService", mock(LiveWorkflowService.class));
        ReflectionTestUtils.setField(signBookService, "signBookRepository", mock(SignBookRepository.class));
        SignBook created = signBookService.createSignBook("Title", workflow, "Workflow", "system", "initiator", false, null);
        assertThat(created.getCreateBy()).isSameAs(owner);
        assertThat(created.getInitiateBy()).isSameAs(initiator);

        ReflectionTestUtils.setField(signRequestService, "signRequestRepository", mock(SignRequestRepository.class));
        doReturn(null).when(signRequestService).updateStatus(nullable(Long.class), any(), any(BusinessActionType.class),
                anyString(), nullable(String.class), anyString(), isNull(), isNull(), isNull(), isNull(), anyString(), anyString());
        SignRequest createdRequest = signRequestService.createSignRequest("Title", created, "system", "initiator");
        assertThat(createdRequest.getCreateBy()).isSameAs(owner);
        assertThat(createdRequest.getInitiateBy()).isSameAs(initiator);
    }

    private static User user(String eppn) {
        User user = new User();
        user.setEppn(eppn);
        user.setEmail(eppn + "@example.org");
        return user;
    }
}
