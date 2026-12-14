package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.security.web.authentication.switchuser.SwitchUserGrantedAuthority;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.extras.springsecurity6.dialect.SpringSecurityDialect;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class NavbarThemeTemplateTest {

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @CsvSource({"signbooks, true", "home, false", "manage, false", "admin, false"})
    void signbooksNavigationOffersTheSidebarFromTheNavbar(String activeMenu, boolean visible) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        engine.setTemplateEngineMessageSource(messages);
        MockServletContext servletContext = new MockServletContext();
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse()));
        context.setVariable("activeMenu", activeMenu);

        String html = engine.process("fragments/layout/nav", Set.of("#es-id-navbar-circuit-toggle"), context);

        if (visible) {
            assertThat(Jsoup.parse(html).select("#es-id-navbar-circuit-toggle[aria-controls=es-id-sidebar]")).hasSize(1);
            assertThat(Jsoup.parse(html).select("#es-id-navbar-circuit-toggle").attr("aria-label"))
                    .isEqualTo(messages.getMessage("signbooks.filters.open", null, context.getLocale()));
        } else {
            assertThat(Jsoup.parse(html).select("#es-id-navbar-circuit-toggle")).isEmpty();
        }
    }

    @ParameterizedTest
    @CsvSource({"default, light", "false, light", "true, dark"})
    void configurationSelectsMatchingStylesheetAndBootstrapThemeWithAccessibleBranding(String configuredValue,
                                                                    String theme) {
        GlobalProperties properties = new GlobalProperties();
        if (!"default".equals(configuredValue)) {
            properties = new Binder(new MapConfigurationPropertySource(
                    Map.of("global.navbar-dark", configuredValue)))
                    .bind("global", GlobalProperties.class).get();
        }
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        MockServletContext servletContext = new MockServletContext();
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse()));
        context.setVariable("navbarDark", Boolean.TRUE.equals(properties.getNavbarDark()));
        context.setVariable("globalProperties", UiGlobalPropertiesDto.fromGlobalProperties(properties));
        context.setVariable("versionApp", "test");
        context.setVariable("resourceVersion", PlaywrightTestSupport.resourceVersion());
        context.setVariable("_csrf", new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "test"));

        String navbar = engine.process("fragments/layout/nav-empty", context);
        assertThat(navbar).contains("id=\"es-id-header\"", "id=\"es-id-navbar\"",
                "data-bs-theme=\"" + theme + "\"")
                .doesNotContain("id=\"header\"", "id=\"navbar\"");
        assertThat(Jsoup.parse(navbar).select("header img, header svg[role=img]")).isNotEmpty().allSatisfy(logo -> {
            String accessibleName = logo.attr("aria-label");
            if (accessibleName.isBlank()) {
                accessibleName = logo.attr("alt");
            }
            assertThat(accessibleName).isNotBlank();
            if ("img".equals(logo.tagName())) {
                assertThat(logo.attr("src")).isNotBlank();
            }
        });
        for (String head : new String[]{"head", "head-full"}) {
            String html = engine.process("fragments/layout/" + head, context);
            assertThat(html).contains("/css/navbar-" + theme + ".css?version=" + PlaywrightTestSupport.resourceVersion())
                    .doesNotContain("/css/navbar-" + ("dark".equals(theme) ? "light" : "dark") + ".css");
        }
    }

    @Test
    void switchUserDisplaysOriginalIdentityAndExplicitExit() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new SpringSecurityDialect());
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setFallbackToSystemLocale(false);
        messages.setDefaultEncoding("UTF-8");
        engine.setTemplateEngineMessageSource(messages);
        MockServletContext servletContext = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        request.addPreferredLocale(Locale.FRENCH);
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(request, new MockHttpServletResponse()), Locale.FRENCH);
        User target = user("target");
        target.setFirstname("Démo");
        target.setName("Esup");
        context.setVariable("user", target);
        UsernamePasswordAuthenticationToken original = new UsernamePasswordAuthenticationToken(
                "administrator", "unused", List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "target", "unused", List.of(new SwitchUserGrantedAuthority(
                        "ROLE_PREVIOUS_ADMINISTRATOR", original))));

        String html = engine.process("fragments/layout/nav", Set.of("#es-id-switch-user-alert"), context);
        Document document = Jsoup.parse(html);
        assertThat(document.selectFirst("#es-id-switch-user-actors").text())
                .isEqualTo("administrator agit pour Démo Esup");
        assertThat(document.selectFirst("#es-id-switch-user-alert strong").text()).isEqualTo("Mode switch user actif");
        assertThat(document.selectFirst("form").attr("action")).isEqualTo("/su-logout");
        assertThat(document.selectFirst("form").attr("method")).isEqualToIgnoringCase("post");
        assertThat(document.selectFirst("#es-id-link-su").text()).isEqualTo("Revenir à mon compte");
        assertThat(document.selectFirst("#es-id-link-su").hasClass("btn-danger")).isTrue();
    }

    @Test
    void sharedAccountsDropdownComparesDelegatesAgainstTheContextUser() {
        User currentUser = user("owner");
        User delegatedUser = user("delegate");
        GlobalProperties properties = new GlobalProperties();
        properties.setShareMode(1);
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new SpringSecurityDialect());
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setFallbackToSystemLocale(false);
        messages.setDefaultEncoding("UTF-8");
        engine.setTemplateEngineMessageSource(messages);
        MockServletContext servletContext = new MockServletContext();
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse()));
        context.setVariable("user", currentUser);
        context.setVariable("userEppn", currentUser.getEppn());
        context.setVariable("authUserEppn", currentUser.getEppn());
        context.setVariable("suUsers", List.of(currentUser, delegatedUser));
        context.setVariable("globalProperties", UiGlobalPropertiesDto.fromGlobalProperties(properties));
        context.setVariable("activeMenu", "home");
        context.setVariable("currentPage", Map.of(false, "page"));
        context.setVariable("currentSection", Map.of(false, "true"));
        context.setVariable("navbarDark", false);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("owner", "password", Set.of(new SimpleGrantedAuthority("ROLE_USER"))));

        String link = engine.process("fragments/layout/nav", Set.of("#es-id-link-rigths"), context);

        assertThat(link).contains("id=\"es-id-link-rigths\"");
    }

    private User user(String eppn) {
        User user = new User();
        user.setEppn(eppn);
        user.setEmail(eppn + "@example.org");
        user.setUserType(UserType.ldap);
        return user;
    }
}
