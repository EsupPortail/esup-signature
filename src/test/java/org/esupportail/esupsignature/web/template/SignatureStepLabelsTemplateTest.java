package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.entity.WorkflowStep;
import org.esupportail.esupsignature.entity.enums.SignType;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SignatureStepLabelsTemplateTest {
    @Test
    void selectorsAndSlotLabelsShareNamesAndFallbacksInRequestsAndForms() {
        List<ShowSignRequestDto.StepDto> requestSteps = new ArrayList<>();
        List<WorkflowStep> workflowSteps = new ArrayList<>();
        for (String description : Arrays.asList("Validation <direction>", "  ", null)) {
            ShowSignRequestDto.StepDto requestStep = new ShowSignRequestDto.StepDto();
            requestStep.setDescription(description);
            requestStep.setSignType(SignType.signature);
            requestStep.setAutoSign(false);
            requestStep.setRecipients(List.of());
            requestSteps.add(requestStep);
            WorkflowStep workflowStep = new WorkflowStep();
            workflowStep.setDescription(description);
            workflowStep.setSignType(SignType.signature);
            workflowStep.setMultiSign(true);
            workflowSteps.add(workflowStep);
        }
        ShowSignRequestDto.StepUserDto user = new ShowSignRequestDto.StepUserDto();
        user.setFirstname("Alice");
        user.setName("<Martin>");
        user.setEmail("alice@example.org");
        ShowSignRequestDto.StepRecipientDto recipient = new ShowSignRequestDto.StepRecipientDto();
        recipient.setId(11L);
        recipient.setUser(user);
        ShowSignRequestDto.StepUserDto external = new ShowSignRequestDto.StepUserDto();
        external.setEmail("external@example.org");
        ShowSignRequestDto.StepRecipientDto secondRecipient = new ShowSignRequestDto.StepRecipientDto();
        secondRecipient.setId(12L);
        secondRecipient.setUser(external);
        requestSteps.getFirst().setAllSignToComplete(true);
        requestSteps.getFirst().setRecipients(List.of(recipient, secondRecipient));
        requestSteps.get(1).setAllSignToComplete(false);
        requestSteps.get(1).setRecipients(List.of(recipient, secondRecipient));
        requestSteps.get(2).setAllSignToComplete(true);
        requestSteps.get(2).setRecipients(List.of(recipient));
        ShowSignRequestDto showSignRequest = new ShowSignRequestDto();
        showSignRequest.setSteps(requestSteps);
        showSignRequest.setLiveWorkflowStepCount(3);
        Workflow workflow = new Workflow();
        workflow.setWorkflowSteps(workflowSteps);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("showSignRequest", showSignRequest);
        context.setVariable("workflow", workflow);
        context.setVariable("srpMap", Map.of());
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        for (String template : List.of("user/signrequests/includes/workspace", "admin/forms/includes/workspace")) {
            String html = engine.process(template, Set.of("#es-sign-step-labels", "#es-id-spot-step-number"), context);
            assertThat(html).contains("Validation &lt;direction&gt;", "Pour l’étape 2", "Pour l’étape 3", "value=\"1\"", "value=\"2\"", "value=\"3\"");
            assertThat(html).contains("Pour l’étape 1 : Validation &lt;direction&gt;", "Pour l’étape 2");
            assertThat(html).doesNotContain("Etape ", "<direction>", "Pour l’étape 2 :", "Pour l’étape 3 :", "pour l’étape");
            if (template.startsWith("user/")) {
                assertThat(html).contains("Alice &lt;Martin&gt;", "external@example.org", "data-es-recipient-id=\"11\"");
                assertThat(html).doesNotContain("data-es-recipient-step-number=\"2\"", "data-es-recipient-step-number=\"3\"");
            }
        }
    }
}
