package org.esupportail.esupsignature.security;

import org.esupportail.esupsignature.entity.Action;
import org.esupportail.esupsignature.entity.Data;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.LiveWorkflow;
import org.esupportail.esupsignature.entity.LiveWorkflowStep;
import org.esupportail.esupsignature.entity.Recipient;
import org.esupportail.esupsignature.entity.SignBook;
import org.esupportail.esupsignature.entity.SignRequest;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.enums.ActionType;
import org.esupportail.esupsignature.entity.enums.ShareType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.repository.DataRepository;
import org.esupportail.esupsignature.repository.FormRepository;
import org.esupportail.esupsignature.repository.LiveWorkflowStepRepository;
import org.esupportail.esupsignature.repository.SignBookRepository;
import org.esupportail.esupsignature.repository.WorkflowRepository;
import org.esupportail.esupsignature.service.CommentService;
import org.esupportail.esupsignature.service.DataService;
import org.esupportail.esupsignature.service.DocumentService;
import org.esupportail.esupsignature.service.FieldPropertieService;
import org.esupportail.esupsignature.service.FieldService;
import org.esupportail.esupsignature.service.FormService;
import org.esupportail.esupsignature.service.LiveWorkflowService;
import org.esupportail.esupsignature.service.LiveWorkflowStepService;
import org.esupportail.esupsignature.service.RecipientService;
import org.esupportail.esupsignature.service.ReportService;
import org.esupportail.esupsignature.service.SignBookService;
import org.esupportail.esupsignature.service.SignRightsService;
import org.esupportail.esupsignature.service.SignRequestParamsService;
import org.esupportail.esupsignature.service.SignRequestService;
import org.esupportail.esupsignature.service.UserService;
import org.esupportail.esupsignature.service.UserPropertieService;
import org.esupportail.esupsignature.service.UserShareService;
import org.esupportail.esupsignature.service.TargetService;
import org.esupportail.esupsignature.service.TagService;
import org.esupportail.esupsignature.service.WorkflowService;
import org.esupportail.esupsignature.service.WorkflowStepService;
import org.esupportail.esupsignature.service.interfaces.fs.FsAccessFactoryService;
import org.esupportail.esupsignature.service.interfaces.prefill.PreFillService;
import org.esupportail.esupsignature.service.interfaces.listsearch.UserListService;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.service.utils.WebUtilsService;
import org.esupportail.esupsignature.service.utils.pdf.PdfService;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ManagerAuthorizationTest {

    @Test
    void workflowManagementUsesManagerRoleInsteadOfDistributionRoles() {
        UserService userService = mock(UserService.class);
        WorkflowService workflowService = mock(WorkflowService.class);
        FormService formService = mock(FormService.class);
        PreAuthorizeService preAuthorizeService = preAuthorizeService(userService, workflowService, formService);
        Workflow workflow = new Workflow();
        workflow.setManagerRole("ROLE_MANAGED");
        workflow.getRoles().add("ROLE_DISTRIBUTION");
        when(workflowService.getById(42L)).thenReturn(workflow);
        when(userService.canManageRole("manager@example.org", "ROLE_MANAGED")).thenReturn(true);

        assertThat(preAuthorizeService.workflowManager(42L, "manager@example.org")).isTrue();
        verify(userService).canManageRole("manager@example.org", "ROLE_MANAGED");
    }

    @Test
    void workflowCreatorIsNotAuthorizedWithoutCurrentManagerRole() {
        UserService userService = mock(UserService.class);
        WorkflowService workflowService = mock(WorkflowService.class);
        FormService formService = mock(FormService.class);
        PreAuthorizeService preAuthorizeService = preAuthorizeService(userService, workflowService, formService);
        User creator = new User();
        creator.setEppn("manager@example.org");
        Workflow workflow = new Workflow();
        workflow.setCreateBy(creator);
        workflow.setManagerRole("ROLE_REVOKED");
        when(workflowService.getById(42L)).thenReturn(workflow);
        when(userService.canManageRole("manager@example.org", "ROLE_REVOKED")).thenReturn(false);

        assertThat(preAuthorizeService.workflowManager(42L, "manager@example.org")).isFalse();
    }

    @Test
    void managerFormCreationForcesValidatedRoleAndPrivateUsage() throws Exception {
        UserService userService = mock(UserService.class);
        FormRepository formRepository = mock(FormRepository.class);
        WorkflowRepository workflowRepository = mock(WorkflowRepository.class);
        Workflow workflow = new Workflow();
        User manager = new User();
        manager.setEppn("manager@example.org");
        manager.setRoles(Set.of("ROLE_USER"));
        when(userService.getByEppn("manager@example.org")).thenReturn(manager);
        when(userService.canManageRole("manager@example.org", "ROLE_MANAGED")).thenReturn(true);
        when(workflowRepository.findById(7L)).thenReturn(Optional.of(workflow));
        FormService formService = formService(userService, formRepository, workflowRepository);

        Form form = formService.createForm(null, "form", "Form", 7L, null,
                List.of("ROLE_FORGED"), true, null, null, "manager@example.org", "ROLE_MANAGED");

        assertThat(form.getManagerRole()).isEqualTo("ROLE_MANAGED");
        assertThat(form.getRoles()).containsExactly("ROLE_MANAGED");
        assertThat(form.getPublicUsage()).isFalse();
        verify(formRepository).save(form);
    }

    @Test
    void managerCannotCreateFormForAnotherManagerRole() {
        UserService userService = mock(UserService.class);
        FormRepository formRepository = mock(FormRepository.class);
        WorkflowRepository workflowRepository = mock(WorkflowRepository.class);
        User manager = new User();
        manager.setRoles(Set.of("ROLE_USER"));
        when(userService.getByEppn("manager@example.org")).thenReturn(manager);
        when(userService.canManageRole("manager@example.org", "ROLE_FORGED")).thenReturn(false);
        when(workflowRepository.findById(7L)).thenReturn(Optional.of(new Workflow()));
        FormService formService = formService(userService, formRepository, workflowRepository);

        assertThatThrownBy(() -> formService.createForm(null, "form", "Form", 7L, null,
                List.of(), false, null, null, "manager@example.org", "ROLE_FORGED"))
                .isInstanceOf(AccessDeniedException.class);
        verify(formRepository, never()).save(org.mockito.ArgumentMatchers.any(Form.class));
    }

    @Test
    void managerCannotCreateWorkflowForAnotherManagerRole() {
        UserService userService = mock(UserService.class);
        WorkflowRepository workflowRepository = mock(WorkflowRepository.class);
        User manager = new User();
        manager.setRoles(Set.of("ROLE_USER"));
        when(userService.getByEppn("manager@example.org")).thenReturn(manager);
        when(userService.canManageRole("manager@example.org", "ROLE_FORGED")).thenReturn(false);
        WorkflowService workflowService = workflowService(userService, workflowRepository);

        assertThatThrownBy(() -> workflowService.createManagedWorkflow(
                "workflow", "Workflow", "manager@example.org", "ROLE_FORGED"))
                .isInstanceOf(AccessDeniedException.class);
        verify(workflowRepository, never()).save(org.mockito.ArgumentMatchers.any(Workflow.class));
    }

    @Test
    void personalWorkflowEditorRequiresTheCreatorOfAnExistingPersonalWorkflow() {
        WorkflowService workflowService = mock(WorkflowService.class);
        User owner = new User();
        owner.setEppn("owner");
        owner.setUserType(UserType.ldap);
        Workflow personalWorkflow = new Workflow();
        personalWorkflow.setCreateBy(owner);
        User system = new User();
        system.setEppn("system");
        system.setUserType(UserType.system);
        Workflow systemWorkflow = new Workflow();
        systemWorkflow.setCreateBy(system);
        when(workflowService.getById(1L)).thenReturn(personalWorkflow);
        when(workflowService.getById(2L)).thenReturn(systemWorkflow);
        PreAuthorizeService authorization = preAuthorizeService(null, workflowService, null);

        assertThat(authorization.workflowEdit(1L, "owner")).isTrue();
        assertThat(authorization.workflowEdit(1L, "other")).isFalse();
        assertThat(authorization.workflowEdit(2L, "system")).isFalse();
        assertThat(authorization.workflowEdit(3L, "owner")).isFalse();
    }

    @Test
    void formInstanceUpdateRequiresMatchingFormAndPermissionAtTheCurrentStep() {
        DataRepository dataRepository = mock(DataRepository.class);
        SignBookRepository bookRepository = mock(SignBookRepository.class);
        UserShareService shares = mock(UserShareService.class);
        SignRightsService signRightsService = new SignRightsService(shares);
        UserService userService = mock(UserService.class);
        PreFillService preFillService = mock(PreFillService.class);
        DataService service = new DataService(dataRepository, bookRepository, signRightsService,
                mock(FormService.class), preFillService, mock(PdfService.class), userService, mock(FieldPropertieService.class));

        Form form = new Form();
        form.setId(1L);
        SignBook book = new SignBook();
        book.setId(2L);
        SignRequest request = new SignRequest();
        request.setStatus(SignRequestStatus.pending);
        request.setParentSignBook(book);
        book.getSignRequests().add(request);
        Data data = new Data();
        data.setId(3L);
        data.setForm(form);
        data.setSignBook(book);
        User signer = new User();
        signer.setEppn("signer");
        Recipient recipient = new Recipient();
        recipient.setUser(signer);
        LiveWorkflowStep currentStep = new LiveWorkflowStep();
        currentStep.getRecipients().add(recipient);
        LiveWorkflow liveWorkflow = new LiveWorkflow();
        liveWorkflow.setCurrentStep(currentStep);
        book.setLiveWorkflow(liveWorkflow);
        Action action = new Action();
        request.setRecipientHasSigned(Map.of(recipient, action));
        User delegate = new User();
        when(dataRepository.findSignBookIdByDataId(3L)).thenReturn(2L);
        when(dataRepository.findByIdForUpdate(3L)).thenReturn(data);
        when(bookRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(book));
        when(userService.getByEppn("signer")).thenReturn(signer);
        when(userService.getByEppn("delegate")).thenReturn(delegate);
        when(preFillService.getPreFilledFieldsByServiceName(form.getPreFillType(), form.getFields(), signer, request))
                .thenReturn(List.of());
        Map<String, String> values = new LinkedHashMap<>(Map.of("field", "value"));

        assertThatThrownBy(() -> service.addData(4L, 3L, values, "signer", "delegate"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.addData(1L, 3L, values, "signer", "delegate"))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(data.getDatas()).isEmpty();

        when(shares.checkShareForSignRequest("signer", "delegate", book, ShareType.sign)).thenReturn(true);
        action.setActionType(ActionType.signed);
        assertThatThrownBy(() -> service.addData(1L, 3L, values, "signer", "delegate"))
                .isInstanceOf(AccessDeniedException.class);
        action.setActionType(ActionType.none);
        assertThat(service.addData(1L, 3L, values, "signer", "delegate")).isSameAs(data);
        assertThat(data.getDatas()).containsExactlyEntriesOf(values);
        assertThat(data.getForm()).isSameAs(form);
    }

    private PreAuthorizeService preAuthorizeService(UserService userService, WorkflowService workflowService, FormService formService) {
        return new PreAuthorizeService(
                userService,
                mock(SignBookService.class),
                mock(DataService.class),
                mock(SignRequestService.class),
                mock(DocumentService.class),
                mock(CommentService.class),
                workflowService,
                formService,
                mock(ReportService.class),
                mock(UserShareService.class)
        );
    }

    private FormService formService(UserService userService, FormRepository formRepository, WorkflowRepository workflowRepository) {
        return new FormService(
                mock(ApplicationContext.class),
                formRepository,
                mock(PdfService.class),
                mock(UserShareService.class),
                mock(FieldService.class),
                workflowRepository,
                mock(DocumentService.class),
                mock(FieldPropertieService.class),
                userService,
                mock(SignRequestParamsService.class),
                mock(DataRepository.class),
                mock(WebUtilsService.class),
                mock(LiveWorkflowStepRepository.class),
                mock(com.fasterxml.jackson.databind.ObjectMapper.class),
                mock(org.springframework.context.MessageSource.class)
        );
    }

    private WorkflowService workflowService(UserService userService, WorkflowRepository workflowRepository) {
        return new WorkflowService(
                List.of(),
                workflowRepository,
                mock(WorkflowStepService.class),
                mock(LiveWorkflowService.class),
                mock(LiveWorkflowStepService.class),
                mock(FsAccessFactoryService.class),
                userService,
                mock(UserShareService.class),
                mock(UserPropertieService.class),
                mock(TargetService.class),
                mock(FieldService.class),
                mock(SignBookRepository.class),
                mock(UserListService.class),
                mock(FormRepository.class),
                mock(com.fasterxml.jackson.databind.ObjectMapper.class),
                mock(RecipientService.class),
                mock(TagService.class),
                mock(org.esupportail.esupsignature.service.CertificatService.class)
        );
    }
}
