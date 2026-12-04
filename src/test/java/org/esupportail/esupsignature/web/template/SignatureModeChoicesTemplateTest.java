package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SignatureModeChoicesTemplateTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void expiryBadgeFollowsLevelBadgesOnlyForModesWithKnownExpiredCertificates(boolean expired) {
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
        context.setVariable("signWiths", List.of(SignWith.groupCert, SignWith.nexuCert));
        context.setVariable("signWithLevels", Map.of(SignWith.groupCert, List.of(SignLevel.qualified),
                SignWith.nexuCert, List.of(SignLevel.advanced, SignLevel.qualified)));
        context.setVariable("expiredSignWiths", expired ? Set.of(SignWith.groupCert) : Set.of());
        context.setVariable("sealCertOK", true);

        String html = engine.process("fragments/signatures/sign-validation-modal", Set.of(".es-signature-mode-choices"), context);

        if(expired) {
            assertThat(html).containsOnlyOnce("title=\"Le certificat disponible est expiré\"")
                    .containsOnlyOnce("aria-label=\"Le certificat disponible est expiré\"")
                    .containsPattern("(?s)es-signature-mode-level.*?</span>\\s*<span[^>]*class=\"badge text-bg-danger");
        } else {
            assertThat(html).doesNotContain("Le certificat disponible est expiré", "text-bg-danger");
        }
    }
}
