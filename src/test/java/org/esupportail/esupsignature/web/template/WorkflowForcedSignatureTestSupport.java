package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.dto.mapper.UiAdminWorkflowMapper;
import org.esupportail.esupsignature.dto.mapper.UiWorkflowMapper;
import org.esupportail.esupsignature.dto.ui.global.WorkflowStepUserDto;
import org.esupportail.esupsignature.service.WorkflowService;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.WorkflowStep;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.extras.springsecurity6.dialect.SpringSecurityDialect;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.util.List;
import java.util.Locale;

import org.esupportail.esupsignature.service.TagService;

class WorkflowForcedSignatureTestSupport implements AutoCloseable {
    @TestConfiguration
    @EnableWebSecurity
    static class SecurityConfiguration {
    }

    private AnnotationConfigWebApplicationContext applicationContext;
    private MockServletContext servletContext;

    WorkflowForcedSignatureTestSupport() {
        servletContext = new MockServletContext();
        applicationContext = new AnnotationConfigWebApplicationContext();
        applicationContext.setServletContext(servletContext);
        applicationContext.register(SecurityConfiguration.class);
        applicationContext.refresh();
        servletContext.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, applicationContext);
    }

    @Override
    public void close() {
        SecurityContextHolder.clearContext();
        applicationContext.close();
    }

    String render(boolean enabled, boolean automatic) {
        return render(enabled, automatic, true);
    }

    String renderExportLink() {
        return render(false, false, false, java.util.Set.of("#es-id-export-workflow"));
    }

    String renderAddStepModal(boolean configuratorMode) {
        return render(false, false, configuratorMode, java.util.Set.of("#es-id-add-workflow-step-modal"));
    }

    String renderUserStepEditor() {
        return renderUserStepEditor(false);
    }

    String renderUserStepEditor(boolean enabled) {
        return render(enabled, false, false, java.util.Set.of("#es-id-workflow-stepscard",
                "#es-id-add-workflow-step-modal", "#saveButton", "#es-workflow-save-feedback"));
    }

    String render(boolean enabled, boolean automatic, boolean configuratorMode) {
        return render(enabled, automatic, configuratorMode, java.util.Set.of());
    }

    private String render(boolean enabled, boolean automatic, boolean configuratorMode, java.util.Set<String> userSelectors) {
        Workflow workflow = new Workflow();
        workflow.setId(10L);
        WorkflowStep step = new WorkflowStep();
        step.setId(20L);
        step.setDescription("First step");
        step.setSignType(SignType.signature);
        step.setAutoSign(automatic);
        if (enabled) {
            SignRequestParams params = new SignRequestParams();
            params.setExtraName(true);
            params.setExtraText("Text <test>");
            step.setForceSignRequestParams(params);
        }
        for (String eppn : List.of("first@example.org", "second@example.org")) {
            User participant = new User();
            participant.setEppn(eppn);
            participant.setEmail(eppn);
            participant.setFirstname("Test");
            participant.setName(eppn);
            step.getUsers().add(participant);
        }
        workflow.getWorkflowSteps().add(step);
        WorkflowStep secondStep = new WorkflowStep();
        secondStep.setId(21L);
        secondStep.setDescription("Second step");
        secondStep.setSignType(SignType.signature);
        workflow.getWorkflowSteps().add(secondStep);
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new SpringSecurityDialect());
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messages);
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                "template-test", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        SecurityContextHolder.getContext().setAuthentication(authentication);
        MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        request.setUserPrincipal(authentication);
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(request, new MockHttpServletResponse()), Locale.FRENCH);
        context.setVariable(ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(applicationContext, null));
        context.setVariable("workflow", new UiAdminWorkflowMapper(new TagService(null)).toAdminWorkflowUpdateWorkflowDto(workflow, java.util.Map.of()));
        if (configuratorMode) {
            context.setVariable("workflowRole", "admin");
        } else {
            context.setVariable("workflowRole", "user");
        }
        context.setVariable("stepConfiguratorMode", configuratorMode);
        context.setVariable("signTypes", List.of(SignType.signature, SignType.visa, SignType.hiddenVisa));
        context.setVariable("signLevels", List.of(SignLevel.simple, SignLevel.advanced, SignLevel.qualified));
        context.setVariable("certificats", List.of());
        context.setVariable("sealCertificatPropertieses", List.of());
        context.setVariable("allSteps", workflow.getWorkflowSteps());
        if (!userSelectors.isEmpty()) {
            if (configuratorMode) {
                return engine.process("admin/workflows/steps", userSelectors, context);
            }
            WorkflowService workflowService = mock(WorkflowService.class);
            when(workflowService.getStepUsers(workflow.getWorkflowSteps())).thenReturn(java.util.Map.of(
                    step, step.getUsers().stream().map(WorkflowStepUserDto::from).toList(), secondStep, List.of()));
            context.setVariable("workflow", new UiWorkflowMapper(workflowService).toWorkflowViewDto(workflow, null, "template-test"));
            return engine.process("user/workflows/show", userSelectors, context);
        }
        return engine.process("admin/workflows/cards/stepscard", context);
    }
}
