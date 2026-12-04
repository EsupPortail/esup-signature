package org.esupportail.esupsignature.playwright;

import com.microsoft.playwright.BrowserContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.io.ClassPathResource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ContrastIT {
    private static Playwright playwright;
    private static Browser browser;

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void closeBrowser() {
        try {
            if (browser != null) browser.close();
        } finally {
            if (playwright != null) playwright.close();
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 1920})
    void signInResourceLinksHaveSufficientContrastAtRestWithFocusAndOnHover(int width) throws IOException {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("userDocumentationUrl", "https://documentation.example.org/signature");
        String resources = engine.process("signin", Set.of(".es-auth-resources"), context);
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setViewportSize(width, 900);
            page.route("http://contrast.test/**", route -> {
                String path = URI.create(route.request().url()).getPath();
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(
                            "<!doctype html><html lang=fr><head><link rel=stylesheet href=/bootstrap.css>"
                                    + "<link rel=stylesheet href=/css/app.css></head><body>"
                                    + "<section id=es-contrast-resources class=es-auth-overview>" + resources + "</section></body></html>"));
                    return;
                }
                String resource = "static" + path;
                if (path.equals("/bootstrap.css")) {
                    resource = "static/vendor/bootstrap/dist/css/bootstrap.min.css";
                }
                ClassPathResource file = new ClassPathResource(resource);
                if (!file.exists()) {
                    route.fulfill(new Route.FulfillOptions().setStatus(404));
                    return;
                }
                try {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/css")
                            .setBody(file.getContentAsString(StandardCharsets.UTF_8)));
                } catch (IOException exception) {
                    throw new UncheckedIOException(exception);
                }
            });
            page.navigate("http://contrast.test/");
            page.evaluate("() => document.fonts.ready.then(() => undefined)");
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(new ClassPathResource(
                    "static/vendor/axe-core/axe.min.js")
                    .getContentAsString(StandardCharsets.UTF_8)));
            for (int index = 0; index < 2; index++) {
                for (String state : List.of("rest", "focus", "hover")) {
                    page.evaluate("() => document.activeElement.blur()");
                    page.mouse().move(0, 0);
                    if (state.equals("focus")) {
                        page.keyboard().press("Tab");
                        page.locator(".es-auth-resources a").nth(index).focus();
                    } else if (state.equals("hover")) {
                        page.locator(".es-auth-resources a").nth(index).hover();
                    }
                    AccessibilityAudit.waitForVisualStability(page);
                    JsonNode result = new ObjectMapper().valueToTree(page.evaluate("""
                            async index => {
                                const result = await axe.run(document.querySelectorAll('.es-auth-resources a')[index],
                                    {runOnly:['color-contrast']});
                                return {violations:result.violations, incomplete:result.incomplete};
                            }
                            """, index));
                    assertThat(result.path("violations")).as(state + ": " + result).isEmpty();
                    assertThat(result.path("incomplete")).as(state + ": " + result).isEmpty();
                }
            }
        }
    }
}
