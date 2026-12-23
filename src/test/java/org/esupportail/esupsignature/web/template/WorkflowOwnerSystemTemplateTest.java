package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.dto.page.admin.AdminWorkflowUpdateViewDto;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.StringTemplateResolver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class WorkflowOwnerSystemTemplateTest {

    @ParameterizedTest
    @NullSource
    @ValueSource(booleans = {false, true})
    void enablesInitiatorDeletionOnlyForSystemOwner(Boolean ownerSystem) throws IOException {
        Element input = Jsoup.parse(Files.readString(Path.of(
                "src/main/resources/templates/admin/workflows/update.html")))
                .selectFirst("#es-allow-delete-by-initiator-input");
        assertThat(input).isNotNull();
        // Isolate the disabled condition from the form's Spring MVC binding.
        input.removeAttr("th:field");
        AdminWorkflowUpdateViewDto.WorkflowDto workflow = new AdminWorkflowUpdateViewDto.WorkflowDto();
        workflow.setOwnerSystem(ownerSystem);
        Context context = new Context();
        context.setVariable("workflow", workflow);
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(new StringTemplateResolver());

        Element rendered = Jsoup.parse(engine.process(input.outerHtml(), context))
                .selectFirst("#es-allow-delete-by-initiator-input");

        assertThat(rendered).isNotNull();
        assertThat(rendered.hasAttr("disabled")).isEqualTo(!Boolean.TRUE.equals(ownerSystem));
    }
}
