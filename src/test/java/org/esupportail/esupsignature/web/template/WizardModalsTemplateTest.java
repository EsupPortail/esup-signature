package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.thymeleaf.context.Context;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WizardModalsTemplateTest {

    @Test
    void customSignatureWizardShowsEmptyStepsMessageOnlyWhenNoStepIsConfigured() {
        Context context = new Context();
        String template = "<div th:replace=\"~{user/wizard/wiz-new-step :: #es-id-alert-wizard-no-configured-step}\"></div>";
        context.setVariable("signBook", Map.of("liveWorkflow", Map.of("liveWorkflowSteps", List.of())));
        Document emptyWizard = Jsoup.parse(ContentLayoutTestSupport.render(template, context));
        assertThat(emptyWizard.select("#es-id-alert-wizard-no-configured-step")).hasSize(1);
        assertThat(emptyWizard.select("#es-id-alert-wizard-no-configured-step").text()).isNotBlank();

        context.setVariable("signBook", Map.of("liveWorkflow", Map.of("liveWorkflowSteps", List.of(new Object()))));
        Document configuredWizard = Jsoup.parse(ContentLayoutTestSupport.render(template, context));
        assertThat(configuredWizard.select("#es-id-alert-wizard-no-configured-step")).isEmpty();
    }

    @Test
    void eachWizardModalUsesItsOwnVisibilitySetting() {
        GlobalProperties globalProperties = new GlobalProperties();
        Context context = new Context();
        context.setVariable("globalProperties", globalProperties);
        String template = "<div th:replace=\"~{fragments/signrequests/new-modals :: new-modals}\"></div>";

        globalProperties.setHideWizard(true);
        globalProperties.setHideWizardWorkflow(false);
        Document workflowWizardEnabled = Jsoup.parse(ContentLayoutTestSupport.render(template, context));
        assertThat(workflowWizardEnabled.select("#es-id-wiz-modal")).hasSize(1);
        assertThat(workflowWizardEnabled.select(".modal-content > .es-wiz-transition")).isEmpty();
        assertThat(workflowWizardEnabled.select(".modal-dialog-scrollable > .modal-content.es-wiz-transition"))
                .hasSameSizeAs(workflowWizardEnabled.select(".modal"));
        assertThat(workflowWizardEnabled.select(".modal[data-bs-focus=false]")).isEmpty();
        assertThat(workflowWizardEnabled.select("#es-id-wiz-custom-sign-modal")).isEmpty();

        globalProperties.setHideWizard(false);
        globalProperties.setHideWizardWorkflow(true);
        Document customWizardEnabled = Jsoup.parse(ContentLayoutTestSupport.render(template, context));
        assertThat(customWizardEnabled.select("#es-id-wiz-modal")).isEmpty();
        assertThat(customWizardEnabled.select("#es-id-wiz-custom-sign-modal")).hasSize(1);
    }
}
