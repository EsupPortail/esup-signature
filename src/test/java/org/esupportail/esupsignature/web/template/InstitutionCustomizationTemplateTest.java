package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.Workflow;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.context.support.StaticMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class InstitutionCustomizationTemplateTest {

    @ParameterizedTest
    @CsvSource({"Campus Alpha, alpha.example, fr", "Institut Beta, beta.example, fr",
            "Campus Alpha, alpha.example, en", "Institut Beta, beta.example, en",
            "Campus Alpha, alpha.example, es", "Institut Beta, beta.example, es"})
    void rendersInstitutionMessagesAndContactAddresses(String institution, String domain, String language) {
        Locale locale = Locale.forLanguageTag(language);
        ResourceBundleMessageSource defaults = new ResourceBundleMessageSource();
        defaults.setBasename("i18n/messages");
        defaults.setDefaultEncoding("UTF-8");
        defaults.setFallbackToSystemLocale(false);
        StaticMessageSource messages = new StaticMessageSource();
        messages.setParentMessageSource(defaults);
        messages.addMessages(Map.of(
                "application.title", institution + " Signature",
                "application.footer", institution,
                "application.rssi", "rssi@" + domain,
                "rgpd.exploit", institution,
                "rgpd.email", "privacy@" + domain,
                "rgpd.host", institution + " Hosting",
                "help.guide.prefix", "Guide " + institution,
                "help.contact", "Assistance " + institution), locale);
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        Context context = new Context(locale);
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setApplicationEmail("support@" + domain);
        context.setVariable("globalProperties", globalProperties);
        context.setVariable("userDocumentationUrl", "https://" + domain + "/guide");
        context.setVariable("versionApp", "test");
        context.setVariable("resourceVersion", PlaywrightTestSupport.resourceVersion());
        // Use a page without the tutorial button, which requires a web security context.
        context.setVariable("currentUri", "/user/workflows");

        Document title = render(engine, context, "fragments/layout/head-lite", "title");
        assertThat(title.title()).isEqualTo(institution + " Signature");
        Document footer = render(engine, context, "fragments/layout/footer", ".es-footer-light-identity");
        assertThat(footer.text()).contains(institution);
        Document privacy = render(engine, context, "rgpd", "strong");
        assertThat(privacy.text()).contains(institution, "privacy@" + domain, institution + " Hosting");
        Document certificateHelp = render(engine, context, "user/users/update", "#es-id-alert-user-certificate-request-help");
        assertThat(certificateHelp.selectFirst("a").attr("href")).isEqualTo("mailto:rssi@" + domain);
        Document help = render(engine, context, "fragments/widgets/help-dialog", "#help");
        assertThat(help.text()).contains("Guide " + institution, "Assistance " + institution);
        assertThat(help.selectFirst("#es-user-documentation-link").attr("href")).isEqualTo("https://" + domain + "/guide");
        assertThat(help.selectFirst("a[href^='mailto:']").attr("href")).isEqualTo("mailto:support@" + domain);
        Workflow workflow = new Workflow();
        workflow.setMailFrom("workflow@" + domain);
        context.setVariable("workflow", workflow);
        Document workflowHelp = render(engine, context, "fragments/widgets/help-dialog", "#help");
        assertThat(workflowHelp.select("a[href^='mailto:']")).hasSize(1);
        assertThat(workflowHelp.selectFirst("a[href^='mailto:']").attr("href")).isEqualTo("mailto:workflow@" + domain);
    }

    private Document render(SpringTemplateEngine engine, Context context, String template, String selector) {
        return Jsoup.parse(engine.process(template, Set.of(selector), context));
    }
}
