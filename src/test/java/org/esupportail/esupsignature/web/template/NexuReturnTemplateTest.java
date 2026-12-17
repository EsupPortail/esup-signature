package org.esupportail.esupsignature.web.template;

import org.junit.jupiter.api.Test;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class NexuReturnTemplateTest {
    @Test
    void returnActionsFollowTheMassSignContext() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        for (boolean fullScreen : List.of(false, true)) {
            for (boolean massSign : List.of(false, true)) {
                Context context = new Context(Locale.FRENCH);
                context.setVariable("fullScreen", fullScreen);
                context.setVariable("ids", List.of(1L));
                context.setVariable("urlProfil", "user");
                if (massSign) {
                    context.setVariable("massSignReportId", 42L);
                }
                Document document = Jsoup.parse(engine.process("user/signrequests/includes/modals/nexu-process-content", context));
                String expectedLabel = messages.getMessage("nexuModal.back", null, Locale.FRENCH);
                String expectedHref = "/user/signrequests/1";
                if (massSign) {
                    expectedLabel = messages.getMessage("nexuModal.returnDashboard", null, Locale.FRENCH);
                    expectedHref = "/user/signbooks";
                }
                assertThat(document.selectFirst("#es-nexu-process-actions").hasClass("justify-content-start")).isFalse();
                assertThat(document.select(".es-nexu-process__actions .btn-secondary")).hasSize(1);
                assertThat(document.selectFirst(".es-nexu-process__actions .btn-secondary").text()).isEqualTo(expectedLabel);
                if (fullScreen) {
                    assertThat(document.selectFirst(".es-nexu-process__actions .btn-secondary").attr("href")).isEqualTo(expectedHref);
                } else {
                    assertThat(document.selectFirst(".es-nexu-process__actions .btn-secondary").attr("data-bs-dismiss")).isEqualTo("modal");
                }
            }
        }
    }
}
