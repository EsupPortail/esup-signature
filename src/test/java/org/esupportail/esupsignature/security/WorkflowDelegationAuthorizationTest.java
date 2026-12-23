package org.esupportail.esupsignature.security;

import org.esupportail.esupsignature.dto.page.user.wiz.PersonalWorkflowUpdateDto;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.ui.ExtendedModelMap;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.service.WorkflowService;
import org.esupportail.esupsignature.service.security.PreAuthorizeService;
import org.esupportail.esupsignature.web.controller.user.WorkflowController;
import org.esupportail.esupsignature.web.controller.user.WizardController;
import org.esupportail.esupsignature.web.wssecure.GlobalWsSecureController;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.http.HttpStatus;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class WorkflowDelegationAuthorizationTest {
    @Test
    void everyPersonalWorkflowGuardUsesTheAuthenticatedIdentity() {
        int checked = 0;
        for (Class<?> controller : List.of(WorkflowController.class, WizardController.class, GlobalWsSecureController.class)) {
            for (Method method : controller.getDeclaredMethods()) {
                PreAuthorize preAuthorize = method.getAnnotation(PreAuthorize.class);
                if (preAuthorize != null && preAuthorize.value().contains("workflowEdit")) {
                    assertThat(preAuthorize.value()).as(method.toString())
                            .contains("#authUserEppn").doesNotContain("#userEppn");
                    boolean authenticatedAttribute = false;
                    for (Parameter parameter : method.getParameters()) {
                        ModelAttribute modelAttribute = parameter.getAnnotation(ModelAttribute.class);
                        if (modelAttribute != null && "authUserEppn".equals(modelAttribute.value())) {
                            authenticatedAttribute = true;
                        }
                    }
                    assertThat(authenticatedAttribute).as(method.toString()).isTrue();
                    checked++;
                }
            }
        }
        assertThat(checked).isEqualTo(16);
    }

    @Test
    void authenticatedDelegateCannotRenameDeleteOrExportTheOwnersWorkflow() throws Exception {
        WorkflowService workflowService = mock(WorkflowService.class);
        User owner = new User();
        owner.setEppn("owner");
        owner.setUserType(UserType.ldap);
        Workflow workflow = new Workflow();
        workflow.setCreateBy(owner);
        workflow.setDescription("Personal workflow");
        when(workflowService.getById(7L)).thenReturn(workflow);
        PreAuthorizeService preAuthorizeService = new PreAuthorizeService(null, null, null, null, null,
                null, workflowService, null, null, null);
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(MethodSecurityConfiguration.class);
            context.registerBean("preAuthorizeService", PreAuthorizeService.class, () -> preAuthorizeService);
            context.registerBean(WorkflowController.class, () -> new WorkflowController(workflowService, null, null, null, null));
            context.refresh();
            WorkflowController workflowController = context.getBean(WorkflowController.class);
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken("delegate", null, List.of()));
            assertThatThrownBy(() -> workflowController.rename("delegate", 7L, null, null, false, "updated"))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> workflowController.delete("delegate", 7L, new RedirectAttributesModelMap()))
                    .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> workflowController.exportWorkflowSetup("delegate", 7L, new MockHttpServletResponse()))
                    .isInstanceOf(AccessDeniedException.class);
            verify(workflowService, never()).getJsonWorkflowSetup(anyLong());
            PersonalWorkflowUpdateDto personalWorkflowUpdateDto = new PersonalWorkflowUpdateDto();
            assertThatThrownBy(() -> workflowController.save("delegate", 7L, personalWorkflowUpdateDto,
                    new BeanPropertyBindingResult(personalWorkflowUpdateDto, "personalWorkflowUpdateDto"),
                    new ExtendedModelMap(), new MockHttpServletResponse())).isInstanceOf(AccessDeniedException.class);
            verify(workflowService, never()).savePersonalWorkflow(anyLong(), any());
            verify(workflowService, never()).rename(7L, "updated");
            verify(workflowService, never()).delete(7L);
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken("owner", null, List.of()));
            String exportedJson = "{\"description\":\"Personal workflow\",\"workflowSteps\":[]}";
            when(workflowService.getJsonWorkflowSetup(7L)).thenReturn(
                    new ByteArrayInputStream(exportedJson.getBytes(StandardCharsets.UTF_8)));
            MockHttpServletResponse response = new MockHttpServletResponse();
            assertThat(workflowController.exportWorkflowSetup("owner", 7L, response).getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(response.getContentType()).isEqualTo("text/json; charset=utf-8");
            assertThat(response.getHeader("Content-Disposition"))
                    .isEqualTo("attachment; filename=workflow_Personal workflow.json");
            assertThat(response.getContentAsString()).isEqualTo(exportedJson);
            verify(workflowService).getJsonWorkflowSetup(7L);
            assertThatThrownBy(() -> workflowController.exportWorkflowSetup("owner", 8L, new MockHttpServletResponse()))
                    .isInstanceOf(AccessDeniedException.class);
            verify(workflowService, never()).getJsonWorkflowSetup(8L);
            owner.setUserType(UserType.system);
            assertThatThrownBy(() -> workflowController.exportWorkflowSetup("owner", 7L, new MockHttpServletResponse()))
                    .isInstanceOf(AccessDeniedException.class);
            owner.setUserType(UserType.ldap);
            workflowController.rename("owner", 7L, null, null, false, "updated");
            verify(workflowService).rename(7L, "updated");
            workflowController.delete("owner", 7L, new RedirectAttributesModelMap());
            verify(workflowService).delete(7L);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Configuration
    @EnableMethodSecurity
    static class MethodSecurityConfiguration {
    }
}
