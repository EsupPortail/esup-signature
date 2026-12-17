package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.service.I18nMessageService;
import org.esupportail.esupsignature.web.I18nControllerAdvice;
import nz.net.ultraq.thymeleaf.layoutdialect.LayoutDialect;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.thymeleaf.IEngineConfiguration;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.extras.springsecurity6.dialect.SpringSecurityDialect;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.templateresource.ITemplateResource;
import org.thymeleaf.templateresource.StringTemplateResource;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;

class PageLayoutTemplateTest {
    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    @Test
    void applicationTemplatesUseBundledAssets() throws Exception {
        try (Stream<Path> paths = Files.walk(TEMPLATES)) {
            for (Path path : paths.filter(file -> file.toString().endsWith(".html")).toList()) {
                assertThat(Files.readString(path)).as(path.toString()).doesNotContain("/webjars/");
            }
        }
    }

    @Configuration
    @EnableWebSecurity
    static class SecurityConfiguration {
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void everyBrowserPageUsesTheSharedLayoutAndExplicitExtensionPoints() throws Exception {
        int pageCount = 0;
        try (Stream<Path> paths = Files.walk(TEMPLATES)) {
            for (Path path : paths.filter(file -> file.toString().endsWith(".html")).toList()) {
                Path relative = TEMPLATES.relativize(path);
                if (Set.of("fragments", "mail", "pdf", "export").contains(relative.getName(0).toString())) {
                    continue;
                }
                String source = Files.readString(path);
                if (!source.contains("<body")) {
                    continue;
                }
                Document page = Jsoup.parse(source);
                if (!page.selectFirst("html").hasAttr("layout:decorate") && page.select("main").isEmpty()
                        && (!page.getElementsByAttribute("th:fragment").isEmpty() || !page.getElementsByAttribute("hx-swap-oob").isEmpty())) {
                    continue;
                }
                pageCount++;
                assertThat(page.selectFirst("html").attr("layout:decorate")).as(path.toString())
                        .startsWith("~{fragments/layout/page");
                boolean settingsLayout = page.selectFirst("html").attr("layout:decorate")
                        .equals("~{fragments/layout/page-user-settings}");
                if (settingsLayout) {
                    assertThat(page.getElementsByAttributeValue("layout:fragment", "settings-content"))
                            .as(path.toString()).hasSize(1);
                } else {
                    assertThat(page.select("main[layout:fragment=page-main][role=main]")).as(path.toString()).hasSize(1);
                }
                assertThat(page.select("html > head[th:replace], body > header[th:replace]")).as(path.toString()).isEmpty();
                assertThat(page.select("#es-id-content, #es-id-main-panel, #es-id-sidebar-container"))
                        .as(path + " shared content containers").isEmpty();
                for (Element content : page.getElementsByAttribute("layout:replace")) {
                    if (content.attr("layout:replace").startsWith("~{fragments/layout/content ::")) {
                        assertThat(content.attr("layout:replace")).as(path + " shared content classes")
                                .doesNotContain("es-content-full", "es-page-layout", "es-main-content", "es-layout-viewport", "es-layout-document");
                    }
                }
                Set<String> slots = new HashSet<>();
                for (Element child : page.body().children()) {
                    String slot = child.attr("layout:fragment");
                    if (settingsLayout) {
                        assertThat(slot).as(path + " body extension point")
                                .isIn("settings-content", "page-modals", "page-footer", "page-scripts");
                    } else {
                        assertThat(slot).as(path + " body extension point")
                                .isIn("page-main", "page-modals", "page-footer", "page-scripts");
                    }
                    assertThat(slots.add(slot)).as(path + " duplicate extension point " + slot).isTrue();
                }
                for (Element script : page.select("script")) {
                    assertThat(script.closest("[layout:fragment=page-scripts]")).as(path + " script location").isNotNull();
                    assertThat(script.hasAttr("th:src")).as(path + " external script").isTrue();
                    if (script.attr("th:src").contains("/js/modules/")) {
                        assertThat(script.attr("th:src")).as(path + " module version")
                                .contains("${resourceVersion}").doesNotContain("} +", "@[");
                    }
                }
            }
        }
        assertThat(pageCount).as("Full pages checked after consolidating admin views")
                .isGreaterThanOrEqualTo(58);
    }

    @ParameterizedTest
    @CsvSource({
            "page-authenticated, ROLE_USER, nav, footer, 1, 0",
            "page-public, ROLE_ANONYMOUS, nav-empty, footer-light, 0, 0",
            "page-otp, ROLE_OTP, nav-otp, footer-light, 0, 0",
            "page-signin, ROLE_ANONYMOUS, nav-empty, footer-light, 1, 0",
            "page-full, ROLE_USER, nav, footer, 1, 1",
            "page-signature, ROLE_USER, nav, footer, 1, 1",
            "page-signature, ROLE_OTP, nav-otp, footer, 1, 1"
    })
    void renderedLayoutsPreservePageAttributesAndLoadEachScriptOnce(String layout, String role,
            String navigation, String footer, int globalScriptCount, int pdfScriptCount) {
        MockServletContext servletContext = new MockServletContext();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "test", "unused", List.of(new SimpleGrantedAuthority(role))));
        try (AnnotationConfigWebApplicationContext applicationContext = new AnnotationConfigWebApplicationContext()) {
            applicationContext.setServletContext(servletContext);
            applicationContext.register(SecurityConfiguration.class);
            applicationContext.refresh();
            servletContext.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, applicationContext);
            ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
            messages.setBasename("i18n/messages");
            messages.setDefaultEncoding("UTF-8");
            messages.setFallbackToSystemLocale(false);
            SpringTemplateEngine engine = new SpringTemplateEngine();
            engine.addDialect(new LayoutDialect());
            engine.addDialect(new SpringSecurityDialect());
            engine.setTemplateEngineMessageSource(messages);
            engine.setTemplateResolver(new LayoutFixtureResolver());
            MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
            request.addPreferredLocale(Locale.FRENCH);
            WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                    .buildExchange(request, new MockHttpServletResponse()), Locale.FRENCH);
            context.setVariable(ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                    new ThymeleafEvaluationContext(applicationContext, null));
            context.setVariable("esupMessages", new I18nControllerAdvice(new I18nMessageService(messages)).messages(Locale.FRENCH));
            context.setVariable("layoutTemplate", "fragments/layout/" + layout);
            context.setVariable("versionApp", "layout-test");
            context.setVariable("resourceVersion", "layout-resource-test");
            context.setVariable("globalProperties", new GlobalProperties());
            context.setVariable("_csrf", new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "test"));
            context.setVariable("navbarDark", false);
            context.setVariable("currentUri", "/fixture?view=details");
            Document rendered = Jsoup.parse(engine.process("layout-fixture", context));

            assertThat(rendered.select("body > #es-small-screen")).hasSize(1);
            assertThat(rendered.selectFirst("#es-small-screen-title").text())
                    .isEqualTo(translatedMessage("screen.tooSmall.title"));
            assertThat(rendered.selectFirst("#es-small-screen-logo").attr("src"))
                    .isEqualTo("/images/logo-alt.png");
            assertThat(rendered.select("html")).hasSize(1);
            assertThat(rendered.select("head")).hasSize(1);
            assertThat(rendered.select("body")).hasSize(1);
            assertThat(rendered.selectFirst("html").attr("lang")).isEqualTo("fr");
            assertThat(rendered.body().classNames()).contains("es-fixture-page", "es-fixture-ready", "d-flex", "flex-column");
            assertThat(rendered.body().id()).isEqualTo("es-id-page");
            assertThat(rendered.body().attr("data-es-fixture-version")).isEqualTo("layout-test");
            assertThat(rendered.select("header[data-navigation=" + navigation + "]")).hasSize(1);
            assertThat(rendered.select("footer[data-footer=" + footer + "]")).hasSize(1);
            assertThat(rendered.select("#es-id-fixture-main, #es-id-fixture-modal")).hasSize(2);
            assertThat(rendered.selectFirst("#es-id-fixture-main").attr("role")).isEqualTo("main");
            assertThat(rendered.select("#es-skip-link")).hasSize(1);
            assertThat(rendered.selectFirst("#es-skip-link").attr("href")).isEqualTo("/fixture?view=details#es-skip-target");
            assertThat(rendered.selectFirst("#es-skip-link").text()).isEqualTo(translatedMessage("accessibility.skip.main"));
            assertThat(rendered.body().children().first().id()).isEqualTo("es-skip-link");
            assertThat(rendered.selectFirst("#es-skip-target").nextElementSibling().id()).isEqualTo("es-id-fixture-main");
            assertThat(rendered.selectFirst("#es-id-fixture-main span").text()).isNotBlank();
            assertThat(rendered.select("#es-id-content.es-layout-viewport.es-main-content")).hasSize(1);
            assertThat(rendered.select("#es-id-sidebar-container.es-sidebar.d-flex")).hasSize(1);
            assertThat(rendered.select("#es-id-main-panel.flex-grow-1.overflow-auto")).hasSize(1);
            assertThat(rendered.select("head link[href='/fixture.css']")).hasSize(1);
            assertThat(rendered.select("head link[href='/vendor/overlayscrollbars/styles/overlayscrollbars.min.css?version=layout-resource-test']")).hasSize(1);
            assertThat(rendered.select("head title")).hasSize(1);
            assertThat(rendered.select("head meta[name=viewport]")).hasSize(1);
            List<String> scripts = rendered.select("script[src]").eachAttr("src");
            assertThat(scripts).doesNotHaveDuplicates();
            assertThat(scripts).noneMatch(script -> script.contains("/i18n/messages.js"));
            assertThat(rendered.select("script#es-i18n-messages")).hasSize(1);
            Element i18nScript = rendered.selectFirst("script#es-i18n-messages");
            assertThat(i18nScript.data()).contains("globalThis.esupLocale = \"fr\"", "globalThis.esupMessage =", "nav.status.disconnected");
            assertThat(i18nScript.nextElementSibling().attr("src"))
                    .isEqualTo("/js/modules/ui/ModalUi.js?version=layout-resource-test");
            assertThat(rendered.select("script[src^=/vendor/], link[rel=stylesheet][href^=/vendor/]")).allSatisfy(element -> {
                String url = element.attr("src") + element.attr("href");
                assertThat(url).endsWith("?version=layout-resource-test");
                assertThat(url).doesNotContainPattern("/\\d+\\.\\d+\\.\\d+/");
            });
            assertThat(scripts).noneMatch(script -> script.toLowerCase(Locale.ROOT).contains("jquery"));
            assertThat(scripts).containsSubsequence("/vendor/overlayscrollbars/browser/overlayscrollbars.browser.es6.min.js?version=layout-resource-test",
                    "/js/modules/bootstrap/ScrollbarsBootstrap.js?version=layout-resource-test");
            assertThat(scripts).containsSubsequence("/vendor/konva/konva.min.js?version=layout-resource-test",
                    "/vendor/@tarekraafat/autocomplete.js/dist/autoComplete.min.js?version=layout-resource-test",
                    "/js/modules/utils/PlacementInteractions.js?version=layout-resource-test",
                    "/js/modules/utils/Autocomplete.js?version=layout-resource-test", "/vendor/bootstrap/dist/js/bootstrap.bundle.min.js?version=layout-resource-test",
                    "/js/modules/ui/ModalUi.js?version=layout-resource-test",
                    "/js/modules/bootstrap/Fixture.js?version=layout-resource-test");
            assertThat(rendered.select("script[src*='/GlobalBootstrap.js']").size()).isEqualTo(globalScriptCount);
            assertThat(rendered.select("script[src*='/PdfJsBootstrap.js']").size()).isEqualTo(pdfScriptCount);
            assertThat(scripts).contains("/js/modules/i18n/LanguageSelector.js?version=layout-resource-test",
                    "/js/modules/utils/Htmx.js?version=layout-resource-test");
            assertThat(rendered.body().children().last().attr("src"))
                    .isEqualTo("/js/modules/bootstrap/Fixture.js?version=layout-resource-test");
        }
    }

    /** Replaces only navigation/footer data dependencies; heads and nested layouts are the real templates. */
    private static class LayoutFixtureResolver extends ClassLoaderTemplateResolver {
        LayoutFixtureResolver() {
            setPrefix("templates/");
            setSuffix(".html");
        }

        @Override
        protected ITemplateResource computeTemplateResource(IEngineConfiguration configuration, String ownerTemplate,
                String template, String resourceName, String characterEncoding, Map<String, Object> attributes) {
            if (template.equals("layout-fixture")) {
                return new StringTemplateResource("""
                        <!DOCTYPE html>
                        <html xmlns:th="http://www.thymeleaf.org" xmlns:layout="http://www.ultraq.net.nz/thymeleaf/layout"
                              layout:decorate="~{${layoutTemplate}}" th:lang="${#locale.language}" th:with="fixtureLabel=#{application.title}">
                        <head><link rel="stylesheet" href="/fixture.css"></head>
                        <body class="es-fixture-page" th:classappend="'es-fixture-ready'" th:attr="data-es-fixture-version=${versionApp}">
                        <main id="es-id-fixture-main" layout:fragment="page-main">
                            <th:block layout:replace="~{fragments/layout/content :: workspace(contentClasses='', panelClasses='overflow-auto', sidebar=true)}">
                                <div layout:fragment="content-sidebar"><nav id="es-id-fixture-sidebar"></nav></div>
                                <div layout:fragment="content-panel"><span th:text="${fixtureLabel}"></span></div>
                            </th:block>
                        </main>
                        <th:block layout:fragment="page-modals"><div id="es-id-fixture-modal" class="modal"></div></th:block>
                        <th:block layout:fragment="page-scripts"><script type="module" th:src="@{/js/modules/bootstrap/Fixture.js(version=${resourceVersion})}"></script></th:block>
                        </body></html>
                        """);
            }
            if (template.startsWith("fragments/layout/nav")) {
                String name = template.substring(template.lastIndexOf('/') + 1);
                return new StringTemplateResource("<header th:fragment=\"" + name + "\" data-navigation=\"" + name + "\"></header>");
            }
            if (template.startsWith("fragments/layout/footer")) {
                String name = template.substring(template.lastIndexOf('/') + 1);
                return new StringTemplateResource("<footer th:fragment=\"footer\" data-footer=\"" + name + "\"></footer>");
            }
            return super.computeTemplateResource(configuration, ownerTemplate, template, resourceName, characterEncoding, attributes);
        }
    }
}
