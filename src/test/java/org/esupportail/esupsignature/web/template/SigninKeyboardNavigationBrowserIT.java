package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.*;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.FileTemplateResolver;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNull;

class SigninKeyboardNavigationBrowserIT {
    private static Playwright playwright;
    private static Browser browser;

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void closeBrowser() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void skipFocusesFirstLoginButtonAfterRequiredCaptcha(boolean captcha) throws Exception {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setFallbackToSystemLocale(false);
        messages.setDefaultEncoding("UTF-8");
        FileTemplateResolver resolver = new FileTemplateResolver();
        resolver.setPrefix("src/main/resources/templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        GlobalProperties globalProperties = new GlobalProperties();
        globalProperties.setEnableCaptcha(captcha);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("globalProperties", globalProperties);
        context.setVariable("currentUri", "/signin-keyboard");
        context.setVariable("redirect", "/");
        context.setVariable("securityServices", List.of(
                Map.of("title", "CAS", "code", "CasSecurityServiceImpl", "loginUrl", "/login/casentry"),
                Map.of("title", "OIDC", "code", "OidcSecurityServiceImpl", "loginUrl", "/login/oidc")));
        String link = engine.process("fragments/layout/page", Set.of("#es-skip-link"), context);
        String controls = engine.process("signin", Set.of("#es-id-captcha-form", "#es-id-login-block"), context);
        String html = "<!doctype html><html lang='fr'><head><link rel='stylesheet' href='/bootstrap.css'></head><body>"
                + link + controls + "<script type='module' src='/signin.js'></script></body></html>";
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.route("http://signin.test/**", route -> {
                String path = java.net.URI.create(route.request().url()).getPath();
                try {
                    if (path.equals("/signin.js")) {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody(
                                Files.readString(Path.of("src/main/resources/static/js/modules/bootstrap/SigninBootstrap.js"))));
                    } else if (path.equals("/bootstrap.css")) {
                        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(
                                PlaywrightTestSupport.vendorResource("/vendor/bootstrap/dist/css/bootstrap.min.css"))) {
                            route.fulfill(new Route.FulfillOptions().setContentType("text/css")
                                    .setBody(new String(stream.readAllBytes(), StandardCharsets.UTF_8)));
                        }
                    } else {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(html));
                    }
                } catch (Exception exception) {
                    throw new IllegalStateException(exception);
                }
            });
            page.navigate("http://signin.test/signin-keyboard");
            page.keyboard().press("Tab");
            assertThat(page.locator("#es-skip-link")).isFocused();
            assertThat(page.locator("#es-skip-link")).hasAttribute("href", "/signin-keyboard#es-id-login-block");
            page.keyboard().press("Enter");
            if (captcha) {
                assertThat(page.locator("#es-id-captcha-input")).isFocused();
                String challenge = page.locator("#es-id-captcha-challenge").textContent();
                String[] numbers = challenge.split("\\D+");
                page.locator("#es-id-captcha-input").fill(Integer.toString(Integer.parseInt(numbers[0]) + Integer.parseInt(numbers[1])));
                page.keyboard().press("Enter");
                page.locator("#es-skip-link").focus();
                page.keyboard().press("Enter");
            }
            assertThat(page.locator("#es-id-login-block button").first()).isFocused();
            page.keyboard().press("Tab");
            assertThat(page.locator("#es-id-login-block button").nth(1)).isFocused();
            assertNull(java.net.URI.create(page.url()).getFragment());
        }
    }
}
