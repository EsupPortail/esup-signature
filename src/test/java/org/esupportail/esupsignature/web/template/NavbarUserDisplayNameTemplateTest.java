package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.entity.User;
import org.jsoup.Jsoup;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class NavbarUserDisplayNameTemplateTest {
    @ParameterizedTest
    @CsvSource({
            "David,Lemaignent,david@example.org,David Lemaignent",
            "Démo,Esup,demo@example.org,Démo Esup",
            ",Esup,demo@example.org,demo@example.org",
            "Démo,,demo@example.org,demo@example.org",
            "'','',demo@example.org,demo@example.org"
    })
    void displaysTheNameExpectedAfterLoginOrFallsBackToEmail(String firstname, String name, String email,
                                                            String expectedDisplayName) {
        User user = new User();
        if (firstname != null) {
            user.setFirstname(firstname);
        }
        if (name != null) {
            user.setName(name);
        }
        user.setEmail(email);
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        Context context = new Context();
        context.setVariable("user", user);

        String html = engine.process("fragments/layout/nav", Set.of("#es-id-navbar-user-display-name"), context);

        assertThat(Jsoup.parse(html).selectFirst("#es-id-navbar-user-name").wholeText().trim()).isEqualTo(expectedDisplayName);
    }
}
