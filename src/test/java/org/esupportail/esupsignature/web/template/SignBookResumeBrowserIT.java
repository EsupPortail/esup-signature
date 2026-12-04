package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.*;
import org.esupportail.esupsignature.dto.page.user.signbook.ResumeStepDto;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookLightDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.SignRequestFullDto;
import org.junit.jupiter.api.*;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;

class SignBookResumeBrowserIT {
    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void closeBrowser() {
        try {
            if (browser != null) browser.close();
        } finally {
            if (playwright != null) playwright.close();
        }
    }

    private static Playwright playwright;
    private static Browser browser;
    private Page page;
    private String submitted;
    private final List<String> errors = new ArrayList<>();

    @BeforeEach
    void setup() {
        page = browser.newPage();
        page.onPageError(errors::add);
        page.route("http://signature.test/**", route -> {
            String path = java.net.URI.create(route.request().url()).getPath();
            try {
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=utf-8").setBody(fixture(true)));
                } else if (path.equals("/user/signbooks/7/resume")) {
                    assertEquals("POST", route.request().method());
                    submitted = route.request().postData();
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("<p>ok</p>"));
                } else {
                    String resource = path.equals("/bootstrap.js")
                            ? "static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"
                            : "static/vendor/bootstrap/dist/css/bootstrap.min.css";
                    try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
                        assertNotNull(input);
                        route.fulfill(new Route.FulfillOptions().setContentType(path.endsWith(".js") ? "text/javascript" : "text/css")
                                .setBody(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
                    }
                }
            } catch (Exception e) { throw new IllegalStateException(e); }
        });
        page.navigate("http://signature.test/");
    }

    @AfterEach
    void cleanup() {
        try { assertEquals(List.of(), errors); }
        finally {
            if (page != null) page.context().close();
        }
    }

    @Test
    void opensModalExplainsUnavailableStepsAndSubmitsWithoutAComment() {
        assertThat(page.locator("#es-id-nav-tools-actions #es-id-resume-signbook-button")).hasText(translatedMessage("signbook.resume.title"));
        assertThat(page.locator("#es-id-nav-tools-actions > #es-id-resume-signbook-button:first-child")).hasCount(1);
        assertTrue(page.locator("#es-id-resume-signbook-button").getAttribute("class").contains("btn-primary"));
        page.locator("#es-id-nav-tools-actions #es-id-resume-signbook-button").click();
        assertThat(page.locator("#es-id-resume-signbook-modal")).isVisible();
        assertThat(page.locator("#es-id-resume-signbook-step option[value='2']")).isDisabled();
        assertThat(page.locator("#es-id-resume-signbook-body")).containsText("Révision indisponible");
        page.locator("#es-id-resume-signbook-submit").click();
        assertNull(submitted);
        page.locator("#es-id-resume-signbook-step").selectOption("1");
        page.locator("#es-id-resume-signbook-submit").click();
        page.waitForURL("**/user/signbooks/7/resume");
        assertTrue(submitted.contains("numStep=1"));
        assertTrue(submitted.contains("signRequestId=12"));
        assertTrue(submitted.contains("comment="));
        assertTrue(submitted.contains("_csrf=test-token"));
    }

    @Test
    void hidesControlsWithoutPermissionAndDisablesAnUnrestorableCircuit() {
        page.setContent(fixture(false));
        assertThat(page.locator("#es-id-resume-signbook-button")).hasCount(0);
        assertThat(page.locator("#es-id-resume-signbook-modal")).hasCount(0);
        page.setContent(fixture(List.of(new ResumeStepDto(1, "Visa", "Révision indisponible"))));
        assertThat(page.locator("#es-id-resume-signbook-submit")).isDisabled();
    }

    private String fixture(boolean allowed) {
        return fixture(allowed ? List.of(new ResumeStepDto(1, "Visa", null),
                new ResumeStepDto(2, "Signature", "Révision indisponible")) : List.of());
    }

    private String fixture(List<ResumeStepDto> steps) {
        SpringTemplateEngine engine = new SpringTemplateEngine();
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messages);
        SignRequestFullDto full = new SignRequestFullDto();
        full.setSignRequestId(12L);
        full.setResumeSteps(steps);
        SignBookLightDto book = new SignBookLightDto();
        book.setId(7L);
        ShowSignRequestDto show = new ShowSignRequestDto();
        show.setSignBookLight(book);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("signRequestFull", full);
        context.setVariable("showSignRequest", show);
        context.setVariable("_csrf", new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "test-token"));
        String button = engine.process("user/signrequests/includes/modals/resume-modal", Set.of("resume-button"), context);
        String modal = engine.process("user/signrequests/includes/modals/resume-modal", Set.of("resume-modal"), context);
        return "<!DOCTYPE html><html><head><link rel='stylesheet' href='/bootstrap.css'><script src='/bootstrap.js'></script></head>"
                + "<body><div id='es-id-nav-tools-actions'>" + button + "</div>" + modal + "</body></html>";
    }
}
