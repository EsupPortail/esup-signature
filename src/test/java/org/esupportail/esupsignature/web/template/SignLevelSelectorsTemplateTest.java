package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class SignLevelSelectorsTemplateTest {
    @ParameterizedTest
    @ValueSource(strings = {"fragments/sides/side-sign", "user/wizard/wiz-fast-sign",
            "user/wizard/wiz-new-step", "user/wizard/wiz-new-workflow-step"})
    void rendersTheMaximumSelectorWithQualifiedSelected(String template) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n.messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messages);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("signLevels", List.of(SignLevel.values()));

        String html = engine.process(template, Set.of(template.startsWith("user/wizard/") ? "#es-id-wiz-max-sign-level-1" : "#maxSignLevel-1"), context);

        assertThat(html).contains("data-html=", "fi-rr-badge-check")
                .containsPattern("<option[^>]*value=\"qualified\"[^>]*selected=\"selected\"[^>]*>"
                        + Pattern.quote(messages.getMessage("signlevel.qualified", null, Locale.FRENCH)) + "</option>");
    }
}
