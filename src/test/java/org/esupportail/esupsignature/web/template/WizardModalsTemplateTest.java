package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.thymeleaf.context.Context;

import static org.assertj.core.api.Assertions.assertThat;

class WizardModalsTemplateTest {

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
