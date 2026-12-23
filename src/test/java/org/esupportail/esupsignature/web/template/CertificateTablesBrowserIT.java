package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.BoundingBox;
import eu.europa.esig.dss.model.x509.CertificateToken;
import eu.europa.esig.dss.token.DSSPrivateKeyEntry;
import org.esupportail.esupsignature.config.certificat.SealCertificatProperties;
import org.esupportail.esupsignature.dto.ui.global.CertificatViewDto;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class CertificateTablesBrowserIT {
    @Test
    void commonColumnsAlignAndEyeLoadsCertificateDetails() throws Exception {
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
        MockServletContext mockServletContext = new MockServletContext();
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(mockServletContext)
                .buildExchange(new MockHttpServletRequest(mockServletContext), new MockHttpServletResponse()), Locale.FRENCH);
        SealCertificatProperties sealCertificatProperties = new SealCertificatProperties();
        sealCertificatProperties.sealCertificatName = "default";
        sealCertificatProperties.setSealCertificatTitle("Cachet établissement");
        sealCertificatProperties.setSealCertificatType(SealCertificatProperties.TokenType.PKCS12);
        sealCertificatProperties.setEidasLevel(SignLevel.qualified);
        CertificateToken certificateToken = mock(CertificateToken.class, RETURNS_DEEP_STUBS);
        when(certificateToken.getSubject().getPrincipal().getName()).thenReturn("CN=Université");
        when(certificateToken.getSubject().getPrettyPrintRFC2253()).thenReturn("CN=Université,O=Université de Rouen Normandie,C=FR");
        when(certificateToken.getIssuer().getPrettyPrintRFC2253()).thenReturn("CN=Autorité de certification,O=Prestataire,C=FR");
        when(certificateToken.getSerialNumber()).thenReturn(java.math.BigInteger.valueOf(42));
        when(certificateToken.getCreationDate()).thenReturn(new Date(0));
        when(certificateToken.getNotAfter()).thenReturn(new Date(0));
        sealCertificatProperties.dssPrivateKeyEntry = mock(DSSPrivateKeyEntry.class);
        when(sealCertificatProperties.dssPrivateKeyEntry.getCertificate()).thenReturn(certificateToken);
        CertificatViewDto certificatViewDto = new CertificatViewDto(1L, "Autre certificat", "CN=Service",
                new Date(0), new Date(System.currentTimeMillis() + 86400000L), Set.of("ROLE_USER"));
        certificatViewDto.setEidasLevel(SignLevel.advanced);
        context.setVariable("sealCertificatPropertieses", List.of(sealCertificatProperties));
        context.setVariable("certificats", List.of(certificatViewDto));
        String tables = engine.process("admin/certificats/list", Set.of("#es-seal-certificates-table-container",
                "#es-role-certificates-table-container", "#es-seal-certificate-details"), context);
        context.setVariable("certificateToken", certificateToken);
        context.setVariable("certificateChain", new CertificateToken[]{certificateToken});
        String details = engine.process("admin/certificats/details", Set.of("content"), context);
        String html = "<!doctype html><html><head><meta charset='UTF-8'><link rel='stylesheet' href='/bootstrap.css'></head><body>"
                + tables + "<script src='/bootstrap.js'></script><script src='/htmx.js'></script></body></html>";
        try (Playwright playwright = Playwright.create();
             Browser browser = PlaywrightTestSupport.launchBrowser(playwright, 1900, 900);
             Page page = browser.newPage()) {
            page.setViewportSize(1900, 900);
            page.route("http://certificates.test/**", route -> {
                String path = URI.create(route.request().url()).getPath();
                String resource = null;
                if (path.equals("/bootstrap.css")) {
                    resource = "static/vendor/bootstrap/dist/css/bootstrap.min.css";
                } else if (path.equals("/bootstrap.js")) {
                    resource = "static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js";
                } else if (path.equals("/htmx.js")) {
                    resource = "static/vendor/htmx.org/dist/htmx.min.js";
                }
                if (resource != null) {
                    try {
                        String contentType = "text/javascript";
                        if (path.endsWith(".css")) {
                            contentType = "text/css";
                        }
                        route.fulfill(new Route.FulfillOptions().setContentType(contentType)
                                .setBody(new ClassPathResource(resource).getContentAsString(StandardCharsets.UTF_8)));
                    } catch (Exception exception) {
                        throw new IllegalStateException(exception);
                    }
                } else if (path.equals("/admin/certificats/1/details")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=UTF-8")
                            .setBody(details.replace("CN=Université", "CN=Service")));
                } else if (path.equals("/admin/certificats/seal/details")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=UTF-8").setBody(details));
                } else {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=UTF-8").setBody(html));
                }
            });
            page.navigate("http://certificates.test/");
            for (int width : List.of(1900, 1100)) {
                page.setViewportSize(width, 900);
                for (int index = 0; index < 5; index++) {
                    assertAligned(page, index, index);
                }
                assertAligned(page, 7, 6);
                assertAligned(page, 8, 7);
            }
            page.setViewportSize(1900, 900);
            assertThat(page.locator("#es-role-certificates-table .badge")).hasText("Avancé");
            assertThat(page.locator("#es-seal-certificates-table .text-danger-emphasis")).hasText("Expiré");
            page.locator("#es-seal-certificates-table button[hx-get]").click();
            assertThat(page.locator("#es-seal-certificate-details")).isVisible();
            assertThat(page.locator("#es-seal-certificate-details-content")).containsText("CN=Université");
            assertThat(page.locator("#es-seal-certificate-details-content")).containsText("Chaîne de certificats");
            assertThat(page.locator("#es-certificate-details-overview ul").first().locator("li"))
                    .hasText(new String[]{"CN=Université", "O=Université de Rouen Normandie", "C=FR"});
            assertThat(page.locator("#es-certificate-details-chain details > section")).isHidden();
            page.locator("#es-certificate-details-chain summary").click();
            assertThat(page.locator("#es-certificate-details-chain details > section")).isVisible();
            page.setViewportSize(390, 844);
            assertThat(page.locator("#es-certificate-details-overview")).isVisible();
            assertThat(page.locator("#es-seal-certificate-details-content")
                    .evaluate("element => element.scrollWidth <= element.clientWidth")).isEqualTo(true);
            page.setViewportSize(1900, 900);
            page.locator("#es-seal-certificate-details .btn-close").click();
            assertThat(page.locator("#es-seal-certificate-details")).isHidden();
            page.locator("#es-role-certificates-table button[hx-get]").click();
            assertThat(page.locator("#es-seal-certificate-details")).isVisible();
            assertThat(page.locator("#es-seal-certificate-details-content")).containsText("CN=Service");
            assertThat(page.locator("#es-role-certificates-table a .fi-rr-trash")).hasCount(1);
        }
    }

    private void assertAligned(Page page, int sealIndex, int roleIndex) {
        BoundingBox seal = page.locator("#es-seal-certificates-table thead th").nth(sealIndex).boundingBox();
        BoundingBox role = page.locator("#es-role-certificates-table thead th").nth(roleIndex).boundingBox();
        assertThat(seal.x).isCloseTo(role.x, org.assertj.core.data.Offset.offset(1.0));
        assertThat(seal.width).isCloseTo(role.width, org.assertj.core.data.Offset.offset(1.0));
    }
}
