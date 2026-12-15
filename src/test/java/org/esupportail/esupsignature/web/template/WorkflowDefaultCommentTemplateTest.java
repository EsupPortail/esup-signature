package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.dto.page.user.wiz.WorkflowViewDto;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.thymeleaf.TemplateSpec;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class WorkflowDefaultCommentTemplateTest {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void prefillsCommentWhenAWorkflowIsSelected(boolean selected) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        Context context = new Context();
        if (selected) {
            WorkflowViewDto workflow = new WorkflowViewDto();
            workflow.setDefaultCommentMessage("Default <comment>\nSecond line");
            context.setVariable("workflow", workflow);
        }
        String html = engine.process(new TemplateSpec("user/wizard/wiz-workflow-sign",
                Set.of("#es-id-comment-wiz"), org.thymeleaf.templatemode.TemplateMode.HTML, null), context);
        if (selected) {
            assertThat(html).contains("Default &lt;comment&gt;\nSecond line");
        } else {
            assertThat(html).contains("</textarea>").doesNotContain("Default");
        }
    }
}
