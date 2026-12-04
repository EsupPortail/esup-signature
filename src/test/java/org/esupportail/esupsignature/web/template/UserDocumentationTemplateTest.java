package org.esupportail.esupsignature.web.template;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class UserDocumentationTemplateTest {

    @ParameterizedTest
    @CsvSource({
            "fragments/layout/nav, #link-help",
            "fragments/layout/nav-otp, #link-help",
            "fragments/widgets/help-dialog, #es-user-documentation-link",
            "fragments/layout/footer-otp, #es-otp-user-documentation-link",
            "fragments/widgets/help, #es-id-help-home2help-1-template",
            "signin, #es-signin-user-documentation-link"
    })
    void helpLinksUseTheConfiguredDocumentation(String template, String selector) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n.messages");
        messages.setFallbackToSystemLocale(false);
        messages.setDefaultEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        Context context = new Context(Locale.FRENCH);
        String localGuide = "https://documentation.example.org/signature?lang=fr&version=2.0";
        context.setVariable("userDocumentationUrl", localGuide);

        Element link = Jsoup.parse(engine.process(template, Set.of(selector), context)).selectFirst("a");
        assertThat(link).isNotNull();
        assertThat(link.attr("href")).isEqualTo(localGuide);
    }
}
