package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.dto.ui.global.CertificatViewDto;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RoleCertificatesTemplateTest {
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"Cachet du service"})
    void titleIsOptionalInTheFormAndFirstInTheTable(String title) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messages);
        org.springframework.mock.web.MockServletContext mockServletContext = new org.springframework.mock.web.MockServletContext();
        org.thymeleaf.context.WebContext context = new org.thymeleaf.context.WebContext(
                org.thymeleaf.web.servlet.JakartaServletWebApplication.buildApplication(mockServletContext).buildExchange(
                        new org.springframework.mock.web.MockHttpServletRequest(mockServletContext),
                        new org.springframework.mock.web.MockHttpServletResponse()), Locale.FRENCH);
        context.setVariable("certificats", List.of(new CertificatViewDto(1L, title, "CN=Service",
                new Date(0), new Date(0), Set.of("ROLE_USER"))));
        Document table = Jsoup.parse(engine.process("admin/certificats/list",
                Set.of("#es-role-certificates-table-container"), context));
        assertThat(table.select("th").first().text()).isEqualTo("Titre");
        if (title == null) {
            assertThat(table.select("tbody tr > td").first().text()).isEmpty();
        } else {
            assertThat(table.select("tbody tr > td").first().text()).isEqualTo(title);
        }
        assertThat(table.select("tbody tr > td").get(1).text()).isEqualTo("Service");
        Document form = Jsoup.parse(engine.process("admin/certificats/list",
                Set.of("#es-certificate-title-field"), context));
        assertThat(form.select("label[for=es-certificate-title]").text()).isEqualTo("Titre (facultatif)");
        assertThat(form.select("#es-certificate-title[name=title][maxlength=255]")).hasSize(1);
        assertThat(form.select("#es-certificate-title").hasAttr("required")).isFalse();
    }
}
