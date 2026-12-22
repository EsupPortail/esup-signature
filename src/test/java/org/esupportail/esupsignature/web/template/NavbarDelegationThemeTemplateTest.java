package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.web.PageControllerAdvice;
import nz.net.ultraq.thymeleaf.layoutdialect.LayoutDialect;
import org.esupportail.esupsignature.dto.ui.global.UiGlobalPropertiesDto;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.extras.springsecurity6.dialect.SpringSecurityDialect;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NavbarDelegationThemeTemplateTest {
    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @CsvSource({
            "false,,,false,light", "true,,,false,dark",
            "false,owner,,false,light", "true,owner,,false,dark",
            "false,,actor,false,light", "true,,actor,false,dark",
            "false,owner,actor,false,light", "true,owner,actor,false,dark",
            "false,actor,actor,true,light", "true,actor,actor,true,dark",
            "false,owner,actor,true,dark", "true,owner,actor,true,light"
    })
    void onlyAuthenticatedDelegationInvertsTheConfiguredTheme(boolean configuredDark, String userEppn,
                                                             String authUserEppn, boolean authenticated,
                                                             String expectedTheme) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new SpringSecurityDialect());
        engine.addDialect(new LayoutDialect());
        MockServletContext servletContext = new MockServletContext();
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse()));
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setNavbarDark(configuredDark);
        context.setVariable("globalProperties", UiGlobalPropertiesDto.fromGlobalProperties(globalProperties));
        context.setVariable("navbarDark", new PageControllerAdvice(null, globalProperties).navbarDark());
        context.setVariable("resourceVersion", "test");
        context.setVariable("versionApp", "test");
        context.setVariable("userEppn", userEppn);
        context.setVariable("authUserEppn", authUserEppn);
        context.setVariable("_csrf", new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "test"));
        if (authenticated) {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    "actor", "unused", List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        }
        if (!authenticated && userEppn != null) {
            SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                    "test", "anonymousUser", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));
        }
        String configuredTheme = "light";
        if (configuredDark) {
            configuredTheme = "dark";
        }
        for (String head : List.of("head", "head-full", "head-lite")) {
            for (String navigation : List.of("nav", "nav-empty", "nav-otp")) {
                context.setVariable("navigationTemplate", navigation);
                String theme = configuredTheme;
                if ("nav".equals(navigation)) {
                    theme = expectedTheme;
                }
                String html = engine.process("fragments/layout/" + head, context);
                assertThat(Jsoup.parse(html).select("link[href*='/css/navbar-']").eachAttr("href"))
                        .as(head + " with " + navigation).containsExactly("/css/navbar-" + theme + ".css?version=test");
            }
        }
        if (!authenticated) {
            context.setVariable("currentUri", "/logged-out");
            context.setVariable("otpLoggedOut", false);
            context.setVariable("unsubscribed", false);
            String loggedOut = engine.process("logged-out", context);
            assertThat(Jsoup.parse(loggedOut).select("link[href*='/css/navbar-']").eachAttr("href"))
                    .as("complete logged-out page").containsExactly("/css/navbar-" + configuredTheme + ".css?version=test");
            String html = engine.process("fragments/layout/nav-empty", context);
            assertThat(Jsoup.parse(html).selectFirst("#es-id-navbar").attr("data-bs-theme"))
                    .isEqualTo(configuredTheme);
            String logo = "/images/logo-alt.png";
            if (configuredDark) {
                logo = "/images/logo.svg";
            }
            assertThat(Jsoup.parse(html).selectFirst("#logo").attr("src")).isEqualTo(logo);
        }
    }
}
