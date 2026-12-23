package org.esupportail.esupsignature.web.template;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;

class WorkflowForcedSignatureTemplateTest {
    private WorkflowForcedSignatureTestSupport support;

    @BeforeEach
    void setUp() {
        support = new WorkflowForcedSignatureTestSupport();
    }

    @AfterEach
    void cleanUp() {
        support.close();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void rendersAllSettingsInsideOneStepForm(boolean enabled) {
        String html = support.render(enabled, false);

        assertThat(html).contains("action=\"/admin/workflows/update-step/10/0\"",
                "id=\"es-id-step-form-20\"", "id=\"es-id-step-forced-signature-enabled-20\"")
                .doesNotContain("update-step-signature-params", "es-id-step-forced-signature-form-", "??");
        assertThat(html.indexOf("name=\"addWatermark\"")).isLessThan(html.indexOf("name=\"extraType\""));
        assertThat(html.indexOf("name=\"extraType\"")).isLessThan(html.indexOf("name=\"extraName\""));
        assertThat(html.indexOf("name=\"extraName\"")).isLessThan(html.indexOf("name=\"extraDate\""));
        assertThat(html.indexOf("name=\"extraDate\"")).isLessThan(html.indexOf("name=\"extraText\""));
        assertThat(html).contains("fi-rr-background", "fi-rr-shield-plus", "fi-rr-user", "fi-rr-clock", "fi-rr-text");
        assertThat(html).contains(translatedMessage("workflow.step.general"), translatedMessage("workflow.step.signatureSettings"), translatedMessage("workflow.step.rules"), translatedMessage("workflow.step.forcedSignature.title"));
        Matcher fieldset = Pattern.compile("<fieldset[^>]*id=\"es-id-step-forced-signature-fields-20\"[^>]*>").matcher(html);
        assertThat(fieldset.find()).isTrue();
        assertThat(fieldset.group().contains("disabled=\"disabled\"")).isEqualTo(!enabled);
        if (enabled) {
            assertThat(html).contains("Text &lt;test&gt;");
        }
    }

    @Test
    void userWorkflowViewShowsForcedSignatureControlsWithoutAutomaticExecution() {
        String html = support.renderUserStepEditor(true);
        assertThat(html).contains("es-is-workflow-step-navigation-card", "es-id-workflow-step-panels", "action=\"/user/workflows/update-step/10/0\"")
                .contains("es-id-step-forced-signature-enabled-20", "Text &lt;test&gt;")
                .doesNotContain("es-id-step-auto-sign-", "??");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void signatureTypeRadioDescriptionsAreShownForAllWorkflows(boolean configuratorMode) {
        String html = support.render(false, false, configuratorMode);
        assertThat(html).contains("type=\"radio\"", translatedMessage("signbook.signtype.signature"),
                translatedMessage("signHelp.signature.description"), translatedMessage("signHelp.visa.description"),
                translatedMessage("signHelp.validation.description"));
    }

    @Test
    void personalWorkflowExportLinkUsesTheUserEndpoint() {
        assertThat(support.renderExportLink()).contains("id=\"es-id-export-workflow\"",
                "href=\"/user/workflows/export/10\"", translatedMessage("adminWorkflow.export"));
    }

    @Test
    void personalWorkflowAddStepModalUsesTheAdminPresentation() {
        String userModal = support.renderAddStepModal(false);
        String adminModal = support.renderAddStepModal(true);
        assertThat(userModal).isEqualTo(adminModal.replace("/admin/workflows/add-step/", "/user/workflows/add-step/"));
        assertThat(userModal).contains("id=\"es-id-add-step-description\"", "id=\"es-id-add-step-changeable\"",
                "id=\"es-id-add-step-all-sign\"", "class=\"es-signature-mode-choice");
    }

    @Test
    void automaticStepsKeepASingleSaveAndCertificateSettings() {
        String html = support.render(true, true);
        assertThat(html).contains("id=\"es-id-step-form-20\"", "name=\"certificatId\"", "name=\"autoSign\" value=\"true\"")
                .doesNotContain("id=\"es-id-step-auto-sign-20\"", "??");
    }

}
