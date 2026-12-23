package org.esupportail.esupsignature.web.template;

import eu.europa.esig.dss.model.x509.CertificateToken;
import eu.europa.esig.dss.token.DSSPrivateKeyEntry;
import org.esupportail.esupsignature.config.certificat.SealCertificatProperties;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SealCertificatesTemplateTest {
    @ParameterizedTest
    @CsvSource({"advanced,Avancé,primary", "qualified,Qualifié,success", ",Indéterminé,secondary"})
    void displaysLevelTitleAndConfigurationKey(SignLevel level, String label, String color) {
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
        SealCertificatProperties sealCertificatProperties = new SealCertificatProperties(
                "Cachet établissement", SealCertificatProperties.TokenType.PKCS12, null, null, null);
        sealCertificatProperties.sealCertificatName = "default";
        sealCertificatProperties.setEidasLevel(level);
        DSSPrivateKeyEntry dssPrivateKeyEntry = mock(DSSPrivateKeyEntry.class);
        CertificateToken certificateToken = mock(CertificateToken.class);
        when(dssPrivateKeyEntry.getCertificate()).thenReturn(certificateToken);
        when(certificateToken.getNotAfter()).thenReturn(new Date(0));
        when(certificateToken.getCreationDate()).thenReturn(new Date(0));
        // Keep the subject absent so the fixture does not need a real certificate.
        SealCertificatProperties fixture = org.mockito.Mockito.spy(sealCertificatProperties);
        org.mockito.Mockito.doReturn(null).when(fixture).getCertificateSubject();
        fixture.dssPrivateKeyEntry = dssPrivateKeyEntry;
        org.springframework.mock.web.MockServletContext mockServletContext = new org.springframework.mock.web.MockServletContext();
        org.thymeleaf.context.WebContext context = new org.thymeleaf.context.WebContext(
                org.thymeleaf.web.servlet.JakartaServletWebApplication.buildApplication(mockServletContext).buildExchange(
                        new org.springframework.mock.web.MockHttpServletRequest(mockServletContext),
                        new org.springframework.mock.web.MockHttpServletResponse()), Locale.FRENCH);
        context.setVariable("sealCertificatPropertieses", List.of(fixture));
        Document document = Jsoup.parse(engine.process("admin/certificats/list",
                Set.of("#es-seal-certificates-table-container"), context));
        assertThat(document.select("th").eachText()).containsExactly("Titre", "Certificat",
                "Date de création", "Date de fin", "Rôles", "Clé de configuration", "Secours de", "Niveau eIDAS", "Actions");
        assertThat(document.select("tbody tr td").first().text()).isEqualTo("Cachet établissement");
        assertThat(document.select("tbody tr td").get(5).text()).isEqualTo("default");
        assertThat(document.select("tbody tr td:nth-last-child(2) .badge").text()).isEqualTo(label);
        assertThat(document.select("tbody tr td:nth-last-child(2) .badge").hasClass("bg-" + color + "-subtle")).isTrue();
        assertThat(document.select("tbody tr td").get(3).select("span > span").last().text())
                .isEqualTo("Expiré");
        assertThat(document.select("tbody tr td").get(3).text()).contains("1970").endsWith("Expiré");
        assertThat(document.select("tbody tr td").get(3).select(".badge.text-danger-emphasis").text())
                .isEqualTo("Expiré");
        assertThat(document.select(".fi-rr-clock.text-danger")).isEmpty();
        assertThat(document.select(".fi-rr-cross, .fs-2")).isEmpty();
    }
}
