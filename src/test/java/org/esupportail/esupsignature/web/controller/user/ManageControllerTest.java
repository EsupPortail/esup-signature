package org.esupportail.esupsignature.web.controller.user;

import org.esupportail.esupsignature.dto.page.user.signbook.SignBookDateFilters;
import org.esupportail.esupsignature.dto.projection.jpa.SignRequestWorkflowProjectionDto;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookTagColumnDto;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.service.*;
import org.esupportail.esupsignature.service.export.DataExportService;
import org.esupportail.esupsignature.service.export.WorkflowExportService;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

class ManageControllerTest {

    @Test
    void participantAndCreatorSearchRequireRightsOnTheRequestedWorkflow() {
        SignBookService signBookService = mock(SignBookService.class);
        PreAuthorizeService preAuthorizeService = mock(PreAuthorizeService.class);
        when(preAuthorizeService.workflowManage(42L, "manager")).thenReturn(true);
        try (AnnotationConfigApplicationContext context =
                     new AnnotationConfigApplicationContext()) {
            context.register(MethodSecurityConfiguration.class);
            context.registerBean("preAuthorizeService", PreAuthorizeService.class, () -> preAuthorizeService);
            context.registerBean(ManageController.class, () -> new ManageController(null, null, signBookService,
                    null, null, null, null, null, null, preAuthorizeService, null));
            context.refresh();
            SecurityContextHolder.getContext().setAuthentication(
                    UsernamePasswordAuthenticationToken.authenticated(
                            "manager", "", List.of(new SimpleGrantedAuthority("ROLE_USER"))));
            ManageController controller = context.getBean(ManageController.class);
            assertThatThrownBy(() -> controller.searchParticipants(43L, "manager", "manager", "Alice", null, new ExtendedModelMap()))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> controller.searchCreators(43L, "manager", "manager", "Alice", null, new ExtendedModelMap()))
                    .isInstanceOf(AccessDeniedException.class);
            verifyNoInteractions(signBookService);
            assertThat(controller.searchParticipants(42L, "manager", "manager", "Alice", null, new ExtendedModelMap()))
                    .isEqualTo("user/signbooks/includes/participant-filter :: options");
            verify(signBookService).searchParticipants("manager", false, 42L, "Alice", null);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableMethodSecurity
    static class MethodSecurityConfiguration {
    }

    @Test
    void indexIdentifiesFormWorkflowsAcrossSeparateEntityInstances() {
        FormService formService = mock(FormService.class);
        WorkflowService workflowService = mock(WorkflowService.class);
        ChartsService chartsService = mock(ChartsService.class);
        ManageController controller = new ManageController(mock(DataExportService.class), mock(DataService.class),
                mock(SignBookService.class), formService, mock(UserService.class), workflowService,
                mock(WorkflowExportService.class), mock(SignRequestService.class), chartsService,
                mock(PreAuthorizeService.class), mock(TagService.class));
        Workflow formWorkflow = new Workflow();
        formWorkflow.setId(42L);
        Form form = new Form();
        form.setWorkflow(formWorkflow);
        Workflow listedWorkflow = new Workflow();
        listedWorkflow.setId(42L);
        org.esupportail.esupsignature.entity.Tag tag = new org.esupportail.esupsignature.entity.Tag("RH", "blue");
        listedWorkflow.getTags().add(tag);
        Workflow standaloneWorkflow = new Workflow();
        standaloneWorkflow.setId(43L);
        standaloneWorkflow.getTags().add(tag);
        when(formService.getFormByManagersContains("manager@example.org")).thenReturn(List.of(form));
        when(workflowService.getWorkflowsForManagement("manager@example.org", Set.of(42L)))
                .thenReturn(List.of(listedWorkflow, standaloneWorkflow));
        when(chartsService.getWorkflowSignBooksCounts(42L)).thenReturn(Map.of());
        when(chartsService.getWorkflowSignBooksCounts(43L)).thenReturn(Map.of());
        ExtendedModelMap model = new ExtendedModelMap();

        assertThat(controller.index("manager@example.org", model)).isEqualTo("user/manage/list");
        assertThat(model.get("managedFormWorkflowIds")).isEqualTo(Set.of(listedWorkflow.getId()));
        assertThat(model.get("managedTags")).isEqualTo(List.of(tag));
    }

    @Test
    void subsequentRowsKeepTheWorkflowAndTheAuthenticatedSupervisor() {
        SignBookService signBookService = mock(SignBookService.class);
        WorkflowService workflowService = mock(WorkflowService.class);
        TagService tagService = mock(TagService.class);
        ManageController controller = new ManageController(null, null, signBookService, null, null,
                workflowService, null, null, null, null, tagService);
        Workflow workflow = new Workflow();
        workflow.setId(42L);
        when(workflowService.getById(42L)).thenReturn(workflow);
        Map<String, String> requestParams = Map.of("tagFilter.1", "2");
        Map<Long, Long> tagFilters = Map.of(1L, 2L);
        List<List<Long>> tagBranches = List.of(List.of(2L));
        SignBookTagColumnDto column = new SignBookTagColumnDto();
        when(tagService.getColumnFilters(requestParams)).thenReturn(tagFilters);
        when(tagService.getSignBookTagColumns(tagFilters)).thenReturn(List.of(column));
        when(tagService.getTagFilterBranches(tagFilters)).thenReturn(tagBranches);
        PageRequest pageable = PageRequest.of(1, 15);
        when(signBookService.getSignBooksForManagersListItems(SignRequestStatus.pending, null, 42L,
                null, "%", "2026-11-02", "before", SignBookDateFilters.NONE, pageable, "manager@example.org", true, tagBranches))
                .thenReturn(Page.empty(pageable));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setServletPath("/user/manage/workflow/42/signbooks/list-ws");
        ExtendedModelMap model = new ExtendedModelMap();

        assertThat(controller.list("shared@example.org", "manager@example.org", "pending", null, null,
                null, "2026-11-02", "before", true, true, pageable, 42L, requestParams, request, model))
                .isEqualTo("user/signbooks/includes/list-elem");
        assertThat(model.get("signbooksPath")).isEqualTo("/user/manage/workflow/42/signbooks");
        assertThat(model.get("hided")).isEqualTo(true);
        assertThat(model.get("tagColumns")).isEqualTo(List.of(column));
        verify(signBookService).getSignBooksForManagersListItems(SignRequestStatus.pending, null, 42L,
                null, "%", "2026-11-02", "before", SignBookDateFilters.NONE, pageable, "manager@example.org", true, tagBranches);
    }

    @Test
    void downloadRejectsRequestsFromAnotherWorkflow() {
        SignRequestService signRequestService = mock(SignRequestService.class);
        ManageController controller = new ManageController(null, null, null, null, null,
                null, null, signRequestService, null, null, null);
        SignRequestWorkflowProjectionDto context = mock(SignRequestWorkflowProjectionDto.class);
        when(context.getWorkflowId()).thenReturn(43L);
        when(signRequestService.getWorkflowContext(7L)).thenReturn(context);

        assertThat(controller.getLastFile("manager@example.org", "manager@example.org", 42L, 7L,
                new MockHttpServletResponse()).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        verify(signRequestService).getWorkflowContext(7L);
        verifyNoMoreInteractions(signRequestService);
    }
}
