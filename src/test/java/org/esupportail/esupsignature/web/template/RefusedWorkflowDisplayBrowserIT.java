package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.*;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookLightDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.junit.jupiter.api.*;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

class RefusedWorkflowDisplayBrowserIT {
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
    private final List<String> errors = new ArrayList<>();

    @BeforeEach
    void setup() {
        page = browser.newPage(new Browser.NewPageOptions().setViewportSize(1600, 1000));
        page.onPageError(errors::add);
        page.route("http://signature.test/**", route -> {
            String path = java.net.URI.create(route.request().url()).getPath();
            try {
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=utf-8").setBody(fixture(SignRequestStatus.refused)));
                    return;
                }
                String resource = path.equals("/bootstrap.css")
                        ? "static/vendor/bootstrap/dist/css/bootstrap.min.css" : "static" + path;
                try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
                    if (input == null) {
                        route.fulfill(new Route.FulfillOptions().setStatus(404));
                        return;
                    }
                    route.fulfill(new Route.FulfillOptions().setContentType("text/css")
                            .setBody(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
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
    void archivedRefusalDisplaysARedCrossAndRedDocumentTabsWithTheActualStylesheets() {
        assertThat(page.locator("#liveStep-1")).hasClass(java.util.regex.Pattern.compile(".*\\bcomplete\\b.*"));
        assertThat(page.locator("#liveStep-1 .es-step-vertical-icon .fi-rr-check")).hasCount(1);
        assertThat(page.locator("#liveStep-2")).hasClass(java.util.regex.Pattern.compile(".*\\brefused\\b.*"));
        assertThat(page.locator("#liveStep-2 .es-step-vertical-icon .fi-rr-cross-small")).hasCount(1);
        assertThat(page.locator("#liveStep-2 .es-step-vertical-icon .fi-rr-check")).hasCount(0);
        assertEquals(page.locator("#es-id-test-danger-reference").evaluate("element => getComputedStyle(element).color"),
                page.locator("#liveStep-2 .es-step-vertical-icon").evaluate("element => getComputedStyle(element).color"));
        assertThat(page.locator("#ws-tabs .es-ws-tab > .bg-danger-subtle")).hasCount(3);
        assertThat(page.locator("#ws-tabs .dropdown-item.bg-danger-subtle")).hasCount(3);
        assertThat(page.locator("#ws-tabs .bg-success-subtle")).hasCount(0);
        assertEquals(page.locator("#es-id-test-danger-background-reference").evaluate("element => getComputedStyle(element).backgroundColor"),
                page.locator("#ws-tabs .es-ws-tab.active > .nav-link").evaluate("element => getComputedStyle(element).backgroundColor"));
    }

    @Test
    void anActiveCircuitKeepsTheIndividualDocumentTabStatuses() {
        page.setContent(fixture(SignRequestStatus.pending));
        assertThat(page.locator("#ws-tabs .es-ws-tab > .bg-success-subtle")).hasCount(2);
        assertThat(page.locator("#ws-tabs .es-ws-tab > .bg-warning-subtle")).hasCount(1);
        assertThat(page.locator("#ws-tabs .es-ws-tab > .bg-danger-subtle")).hasCount(0);
    }

    private String fixture(SignRequestStatus bookStatus) {
        SpringTemplateEngine engine = new SpringTemplateEngine();
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setFallbackToSystemLocale(false);
        messages.setDefaultEncoding("UTF-8");
        engine.setTemplateEngineMessageSource(messages);
        SignBookLightDto book = new SignBookLightDto();
        book.setId(6542L);
        book.setStatus(bookStatus);
        book.setEditable(false);
        ShowSignRequestDto.SignRequestLightDto request = new ShowSignRequestDto.SignRequestLightDto();
        request.setId(6543L);
        request.setStatus(SignRequestStatus.completed);
        ShowSignRequestDto show = new ShowSignRequestDto();
        show.setSignBookLight(book);
        show.setSignRequestLight(request);
        show.setUrlProfil("user");
        List<ShowSignRequestDto.SignRequestTabDto> tabs = List.of(tab(6540L, SignRequestStatus.signed),
                tab(6543L, SignRequestStatus.completed), tab(6545L, SignRequestStatus.pending));
        show.setSignRequestTabs(tabs);
        show.setSignRequestTabCount(3);
        show.setCurrentSignRequestTabIndex(1);
        show.setCurrentSignRequestTab(tabs.get(1));
        show.setPreviousSignRequestTab(tabs.get(0));
        show.setNextSignRequestTab(tabs.get(2));
        Context context = new Context(Locale.FRENCH);
        context.setVariable("showSignRequest", show);
        context.setVariable("signRequestLight", request);
        context.setVariable("tabsId", "ws-tabs");
        String tabHtml = engine.process("user/signrequests/includes/ws-tabs", Set.of("ws-tabs"), context);
        String steps = new ExpiredStepsTemplateTest().render("stepscard", SignRequestStatus.completed, 3, bookStatus, false);
        return "<!DOCTYPE html><html><head><link rel='stylesheet' href='/bootstrap.css'>"
                + "<link rel='stylesheet' href='/css/style.css'><link rel='stylesheet' href='/css/overrides.css'></head>"
                + "<body class='es-signrequest-page'><div class='d-flex'><aside id='es-id-sidebar' class='w-25'>" + steps
                + "</aside><main class='flex-grow-1'>" + tabHtml + "</main></div>"
                + "<span id='es-id-test-danger-reference' class='text-danger'></span>"
                + "<span id='es-id-test-danger-background-reference' class='bg-danger-subtle'></span></body></html>";
    }

    private ShowSignRequestDto.SignRequestTabDto tab(Long id, SignRequestStatus status) {
        ShowSignRequestDto.SignRequestTabDto tab = new ShowSignRequestDto.SignRequestTabDto();
        tab.setId(id);
        tab.setTitle("Document " + id);
        tab.setStatus(status);
        tab.setViewedByCurrentUser(true);
        return tab;
    }
}
