package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto;
import org.esupportail.esupsignature.entity.SignRequestParams;
import org.esupportail.esupsignature.entity.User;
import org.jsoup.Jsoup;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import nz.net.ultraq.thymeleaf.layoutdialect.LayoutDialect;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class UserSignaturePreferencesTemplateTest {

    @ParameterizedTest
    @CsvSource({"true, false", "true, true", "false, false", "false, true"})
    void rendersPreferencesUsingTheGlobalPropertiesDto(boolean enabled, boolean hasFavorite) {
        GlobalProperties properties = new GlobalProperties();
        properties.setEnableFavoriteSignRequestParams(enabled);
        User user = new User();
        if (hasFavorite) {
            user.setFavoriteSignRequestParams(new SignRequestParams());
        }
        Context context = new Context();
        context.setVariable("globalProperties", UiGlobalPropertiesDto.fromGlobalProperties(properties));
        context.setVariable("user", user);
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addDialect(new LayoutDialect());
        engine.setTemplateResolver(resolver);

        String html = engine.process("user/users/update", Set.of(
                "#es-id-favorite-sign-request-params-options", "#es-id-save-sign-request-params-disabled"), context);

        if (enabled) {
            assertThat(Jsoup.parse(html).select("fieldset#es-id-favorite-sign-request-params-options > legend")).hasSize(1);
            assertThat(Jsoup.parse(html).select("fieldset#es-id-favorite-sign-request-params-options input[type=radio]"))
                    .hasSize(2);
            assertThat(html).contains("id=\"es-id-save-sign-request-params-yes\"",
                            "id=\"es-id-save-sign-request-params-no\"")
                    .doesNotContain("id=\"es-id-save-sign-request-params-disabled\"");
        } else {
            assertThat(html).contains("id=\"es-id-save-sign-request-params-disabled\"", "value=\"true\"")
                    .doesNotContain("id=\"es-id-save-sign-request-params-no\"",
                            "id=\"es-id-save-sign-request-params-yes\"");
        }
    }
}
