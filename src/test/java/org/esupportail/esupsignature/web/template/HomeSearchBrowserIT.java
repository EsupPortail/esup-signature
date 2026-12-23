package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.service.I18nMessageService;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.*;
import com.microsoft.playwright.options.AriaRole;
import org.esupportail.esupsignature.dto.ui.global.UiSearchResult;
import org.esupportail.esupsignature.dto.ui.global.UiHomeDto;
import org.esupportail.esupsignature.dto.ui.global.UiDataDto;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.esupportail.esupsignature.entity.Tag;
import org.esupportail.esupsignature.entity.Form;
import org.esupportail.esupsignature.entity.Workflow;
import org.esupportail.esupsignature.web.controller.I18nController;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import io.github.wimdeblauwe.htmx.spring.boot.thymeleaf.HtmxDialect;
import tools.jackson.databind.json.JsonMapper;
import org.thymeleaf.context.Context;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import nz.net.ultraq.thymeleaf.layoutdialect.LayoutDialect;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;

class HomeSearchBrowserIT {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void favoriteStarsRenderAtTheSameSizeWithTheirActualIconFonts(boolean favorite) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        MockServletContext servlet = new MockServletContext();
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servlet)
                .buildExchange(new MockHttpServletRequest(servlet), new MockHttpServletResponse()), Locale.FRENCH);
        Workflow workflow = new Workflow();
        workflow.setId(1L);
        workflow.setDescription("Circuit");
        Form form = new Form();
        form.setId(1L);
        form.setTitle("Formulaire");
        context.setVariable("workflows", List.of(workflow));
        context.setVariable("forms", List.of(form));
        Set<Long> favoriteIds = Set.of();
        String iconClass = "fi-rr-star";
        String fontFamily = "uicons-regular-rounded";
        if (favorite) {
            favoriteIds = Set.of(1L);
            iconClass = "fi-sr-star";
            fontFamily = "uicons-solid-rounded";
        }
        context.setVariable("favoriteWorkflowIds", favoriteIds);
        context.setVariable("favoriteFormIds", favoriteIds);
        context.setVariable("resourceVersion", PlaywrightTestSupport.resourceVersion());
        String head = engine.process("user/home/index", Set.of("head"), context);
        String stylesheet = org.jsoup.Jsoup.parse(head).selectFirst("link[rel=stylesheet]").attr("href");
        assertTrue(stylesheet.contains("/css/solid/rounded.css?version=" + PlaywrightTestSupport.resourceVersion()));
        page.addStyleTag(new Page.AddStyleTagOptions().setUrl(stylesheet));
        String tiles = engine.process("user/home/includes/new-workflow", Set.of("new-workflow"), context)
                + engine.process("user/home/includes/new-form", Set.of("new-form"), context);
        page.locator("#es-id-content").evaluate("(element, html) => element.insertAdjacentHTML('afterbegin', html)", tiles);
        page.evaluate("() => document.fonts.ready.then(() => undefined)");
        for (String id : List.of("es-id-new-workflow", "es-id-new-form")) {
            Locator icon = page.locator("#" + id + " .es-favorite-icon i");
            assertThat(icon).isVisible();
            assertNotEquals("none", icon.evaluate("element => getComputedStyle(element, '::before').content"));
        }
        assertTrue((Boolean) page.evaluate("family => document.fonts.check('20px ' + family)", fontFamily));
    }

    @Test
    void controlDocumentIsOneNamedNativeButtonOnDesktopAndMobile() {
        SpringTemplateEngine engine = new SpringTemplateEngine();
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        String control = engine.process("user/home/index", Set.of("#es-id-home-control-document"), new Context(Locale.FRENCH));
        page.locator("#es-id-content").evaluate("(element, html) => element.insertAdjacentHTML('afterbegin', html)", control);
        page.evaluate("""
                document.body.insertAdjacentHTML('beforeend', '<div id="es-id-control-modal" class="modal"><div class="modal-dialog"><div class="modal-content">Document</div></div></div>')
                """);
        for (int width : List.of(1440, 390)) {
            page.setViewportSize(width, 900);
            assertThat(page.locator("#es-id-home-control-document")).hasAccessibleName("Contrôler un document");
            assertThat(page.locator("#es-id-home-control-document"))
                    .hasAccessibleDescription(messages.getMessage("home.control.title", null, Locale.FRENCH));
            assertThat(page.locator("#es-id-home-control-document"))
                    .hasAttribute("title", messages.getMessage("home.control.title", null, Locale.FRENCH));
            assertEquals("BUTTON", page.locator("#es-id-home-control-document").evaluate("element => element.tagName"));
            page.locator("#es-id-home-control-document").focus();
            page.keyboard().press("Enter");
            assertThat(page.locator("#es-id-control-modal")).isVisible();
            page.evaluate("bootstrap.Modal.getInstance(document.getElementById('es-id-control-modal')).hide()");
            assertThat(page.locator("#es-id-control-modal")).not().isVisible();
        }
    }

    @Test
    void documentFiltersAndCountsRemainVisibleWithoutHorizontalScrolling() throws Exception {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("nbToSign", 30L);
        context.setVariable("nbSignRequests", 20L);
        String filters = engine.process("user/home/index", Set.of("#es-id-home-document-filters"), context);
        page.locator("#es-id-content").evaluate("(element, html) => element.insertAdjacentHTML('afterbegin', html)", filters);
        String toolsTemplate = Files.readString(Path.of("src/main/resources/templates/user/signrequests/includes/tools.html"));
        org.jsoup.nodes.Element tools = org.jsoup.Jsoup.parse(toolsTemplate).selectFirst("#es-id-comment-tools-buttons");
        page.locator("#es-id-content").evaluate("(element, html) => element.insertAdjacentHTML('afterbegin', html)", tools.outerHtml());
        page.evaluate("document.body.classList.add('es-signrequest-page')");
        page.locator("#es-id-comment-tools-buttons").evaluate("element => { const wrapper = document.createElement('div'); wrapper.id = 'es-id-comments-tools'; element.replaceWith(wrapper); wrapper.append(element); }");
        page.locator("#es-id-add-spot-button").evaluate("element => element.classList.add('es-annotation-action-active')");
        assertThat(page.locator("#es-id-add-spot-button")).hasCSS("border-top-width", "1px");
        assertThat(page.locator("#es-id-add-comment-button")).hasCSS("border-top-width", "1px");
        String activeBorderColor = (String) page.locator("#es-id-home-document-filters .active")
                .evaluate("element => getComputedStyle(element).borderTopColor");
        assertThat(page.locator("#es-id-add-spot-button")).hasCSS("border-top-color", activeBorderColor);
        page.evaluate("document.body.classList.remove('es-signrequest-page')");
        page.evaluate("() => window.homeController.initDocumentFilters()");
        for (int width : List.of(320, 390, 768, 1440)) {
            page.setViewportSize(width, 900);
            assertTrue((Boolean) page.locator("#es-id-home-document-filters").evaluate("""
                    element => {
                        const bounds = element.getBoundingClientRect();
                        return element.scrollWidth <= element.clientWidth + 1
                            && Array.from(element.querySelectorAll('button, .badge')).every(item => {
                                const rect = item.getBoundingClientRect();
                                return rect.left >= bounds.left && rect.right <= bounds.right + 1
                                    && rect.top >= bounds.top && rect.bottom <= bounds.bottom + 1;
                            });
                    }
                    """), "Document filters at " + width);
            if (width < 768) {
                assertThat(page.locator("#es-id-home-document-filters [data-document-filter='to-sign']")).hasCSS("font-size", "13px");
            }
            for (String filter : List.of("all", "sent", "to-sign")) {
                page.locator("#es-id-home-document-filters [data-document-filter='" + filter + "']").click();
                assertThat(page.locator("#es-id-home-document-filters [data-document-filter='" + filter + "']"))
                        .hasAttribute("aria-selected", "true");
                assertThat(page.locator("#es-id-home-document-filters [data-document-filter='" + filter + "']"))
                        .hasCSS("border-top-width", "1px");
            }
            Path artifacts = Path.of("target/playwright-artifacts/rgaa-responsive");
            Files.createDirectories(artifacts);
            page.locator("#es-id-home-document-filters").screenshot(new Locator.ScreenshotOptions()
                    .setPath(artifacts.resolve("home-filters-" + width + ".png")));
        }
    }

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        BrowserType.LaunchOptions options = new BrowserType.LaunchOptions().setHeadless(true);
        if ("true".equals(System.getenv("ES_ORCA_TEST"))) {
            options.setHeadless(false).setChannel("chrome").setArgs(List.of("--force-renderer-accessibility"));
        }
        browser = playwright.chromium().launch(options);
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
    private final ObjectMapper mapper = new ObjectMapper();
    private final List<JsonNode> requests = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private final ResourceBundleMessageSource messages = new ResourceBundleMessageSource();

    @BeforeEach
    void setup() throws Exception {
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        String fixture = fixture();
        String translations = new I18nController(new I18nMessageService(messages), mapper).messages(Locale.FRENCH).getBody();
        page = browser.newPage();
        page.onPageError(errors::add);
        page.route("http://signature.test/**", route -> {
            String path = java.net.URI.create(route.request().url()).getPath();
            try {
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=utf-8").setBody(fixture));
                } else if (path.equals("/i18n.js")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody(translations));
                } else if (path.equals("/user/home/documents")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(homeHtml()));
                } else if ((path.equals("/ws-secure/ui/ui-data") || path.equals("/ws-secure/ui/ui-data-fragments"))) {
                    route.fulfill(new Route.FulfillOptions().setContentType(route.request().headers().get("accept").equals("text/html") ? "text/html" : "application/json")
                            .setBody(route.request().headers().get("accept").equals("text/html") ? uiHtml() : "{}"));
                } else if (path.equals("/ws-secure/ui/counters")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("application/json").setBody("{}"));
                } else if (path.equals("/bootstrap.js")) {
                    String resource = PlaywrightTestSupport.vendorResource("/vendor/bootstrap/dist/js/bootstrap.bundle.min.js");
                    try (InputStream stream = getClass().getClassLoader().getResourceAsStream(resource)) {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/javascript")
                                .setBody(new String(stream.readAllBytes(), StandardCharsets.UTF_8)));
                    }
                } else if (path.equals("/user/search")) {
                    JsonNode request = mapper.readTree(route.request().postData());
                    requests.add(request);
                    assertEquals("POST", route.request().method());
                    assertEquals("test-token", route.request().headers().get("x-csrf-token"));
                    String query = "";
                    boolean tag = false;
                    for (JsonNode criterion : request) {
                        String value = criterion.path("value").asText();
                        if (value.startsWith("text:")) query = value.substring(5);
                        if (value.equals("tag:1")) tag = true;
                    }
                    List<UiSearchResult> results = query.equals("absent") ? List.of() : results();
                    if (tag) results = results.stream().filter(item -> item.getType().equals("form")).toList();
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                            .setStatus(query.equals("error") ? 500 : 200).setBody(searchHtml(results)));
                } else if (path.equals("/bootstrap.css")) {
                    try (InputStream stream = getClass().getClassLoader().getResourceAsStream(
                            PlaywrightTestSupport.vendorResource("/vendor/bootstrap/dist/css/bootstrap.min.css"))) {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/css")
                                .setBody(new String(stream.readAllBytes(), StandardCharsets.UTF_8)));
                    }
                } else if (path.startsWith("/vendor/@flaticon/flaticon-uicons/")) {
                    try (InputStream stream = getClass().getClassLoader().getResourceAsStream("static" + path)) {
                        route.fulfill(new Route.FulfillOptions().setContentType(path.endsWith(".css") ? "text/css" : "font/woff2")
                                .setBodyBytes(stream.readAllBytes()));
                    }
                } else if (path.startsWith("/vendor/")) {
                    String resource = PlaywrightTestSupport.vendorResource(path);
                    try (InputStream stream = getClass().getClassLoader().getResourceAsStream(resource)) {
                        route.fulfill(new Route.FulfillOptions().setContentType(path.endsWith(".css") ? "text/css" : "text/javascript").setBodyBytes(stream.readAllBytes()));
                    }
                } else if (path.startsWith("/js/") || path.startsWith("/css/")) {
                    Path resource = Path.of("src/main/resources/static" + path);
                    route.fulfill(new Route.FulfillOptions().setContentType(path.endsWith(".js") ? "text/javascript" : "text/css")
                            .setBody(Files.readString(resource)));
                } else {
                    route.fulfill(new Route.FulfillOptions().setStatus(404));
                }
            } catch (Exception exception) {
                throw new IllegalStateException(path, exception);
            }
        });
        page.navigate("http://signature.test/");
        page.waitForFunction("() => window.searchReady === true");
        assertEquals("undefined", page.evaluate("typeof window.$"));
        assertEquals("undefined", page.evaluate("typeof window.jQuery"));
    }

    @AfterEach
    void cleanup() {
        if (page != null) {
            try {
                page.unrouteAll();
            } finally {
                page.context().close();
            }
        }
        assertEquals(List.of(), errors);
    }

    @Test
    void categoryTextHasSufficientContrastAtRestWithFocusAndOnHover() throws Exception {
        page.addScriptTag(new Page.AddScriptTagOptions().setContent(
                new ClassPathResource("static/vendor/axe-core/axe.min.js")
                        .getContentAsString(StandardCharsets.UTF_8)));
        for (int width : List.of(320, 1920)) {
            page.setViewportSize(width, 900);
            search("Convention");
            page.evaluate("() => document.fonts.ready.then(() => undefined)");
            for (String id : List.of("es-id-search-type-all", "es-id-search-type-signBook",
                    "es-id-search-type-workflow", "es-id-search-type-form")) {
                Locator button = page.locator("#" + id);
                for (String state : List.of("rest", "focus", "hover")) {
                    page.locator("#es-id-mega-search").focus();
                    page.mouse().move(0, 0);
                    if (state.equals("focus")) {
                        page.keyboard().press("Tab");
                        button.focus();
                        assertEquals(true, button.evaluate("element => element.matches(':focus-visible')"));
                    } else if (state.equals("hover")) {
                        button.hover();
                    }
                    JsonNode result = mapper.valueToTree(page.evaluate("""
                            async id => {
                                await Promise.all(document.getAnimations().filter(animation => animation.effect
                                    && Number.isFinite(animation.effect.getComputedTiming().endTime)
                                    && animation.playState === 'running').map(animation => animation.finished.catch(() => {})));
                                const result = await axe.run(document.getElementById(id), {runOnly:['color-contrast']});
                                return {violations: result.violations, incomplete: result.incomplete};
                            }
                            """, id));
                    assertEquals(0, result.path("violations").size(), id + " " + state + ": " + result);
                    assertEquals(0, result.path("incomplete").size(), id + " " + state + ": " + result);
                }
            }
        }
    }

    @Test
    void searchBarPushesContentBelowItsActualHeight() {
        for (int width : List.of(320, 768, 1200, 1440, 1920)) {
            page.setViewportSize(width, 900);
            page.locator("#es-id-mega-search").fill("Convention");
            assertThat(page.locator("#es-id-mega-result-body")).isVisible();
            page.locator("#es-id-mega-search").clear();
            assertThat(page.locator("#es-id-mega-search")).hasValue("");
        }
        page.locator("#es-id-home-search-root").evaluate("element => element.style.paddingBottom = '40px'");
        search("Convention");
        assertThat(page.locator("#es-id-mega-result-body")).isVisible();
    }

    @Test
    void homeStartsWithBothSearchAndWorkflowModalHiddenAndSearchDoesNotMoveTheContent() {
        assertThat(page.locator("#es-id-mega-search-container")).isHidden();
        assertThat(page.locator("#es-id-wiz-workflow-sign-modal")).isHidden();
        assertThat(page.locator("#es-id-mega-search")).hasAttribute("aria-controls", "es-id-mega-search-container");
        assertThat(page.locator("#es-id-search-help")).hasText(translatedMessage("home.search.instructions"));
        assertThat(page.locator("#es-id-search-state")).isHidden();
        double contentTop = page.locator("#es-id-home-test-content").boundingBox().y;
        page.locator("#es-id-mega-search").click();
        assertThat(page.locator("#es-id-mega-search-container")).isVisible();
        assertEquals(contentTop, page.locator("#es-id-home-test-content").boundingBox().y);
        assertThat(page.locator("#es-id-wiz-workflow-sign-modal")).isHidden();
        page.locator("#es-id-search-close").click();
        assertThat(page.locator("#es-id-mega-search-container")).isHidden();
        assertThat(page.locator("#es-id-mega-search")).isFocused();
        page.locator("#es-id-mega-search").click();
        page.locator("#es-id-home-test-header").click();
        assertThat(page.locator("#es-id-mega-search-container")).isHidden();
        assertEquals(0, requests.size());
    }

    @Test
    void backdropCoversOnlyTheContentAndClosesWithoutActivatingUnderlyingButtons() {
        page.locator("#es-id-home-test-content").evaluate("""
                element => {
                    element.style.marginTop = '650px';
                    window.contentClicks = 0;
                    element.addEventListener('click', () => window.contentClicks++);
                }
                """);
        for (int width : List.of(390, 1440)) {
            page.setViewportSize(width, 900);
            page.locator("#es-id-mega-search").click();
            assertTrue((Boolean) page.locator("#es-id-content").evaluate("""
                    element => {
                        const backdrop = getComputedStyle(element, '::after');
                        const button = document.getElementById('es-id-home-test-content').getBoundingClientRect();
                        return backdrop.content === '\"\"' && backdrop.position === 'absolute'
                            && backdrop.backgroundColor === 'rgba(0, 0, 0, 0.5)'
                            && document.elementFromPoint(button.left + 2, button.top + 2) === element;
                    }
                    """));
            page.locator("#es-id-search-type-form").click();
            assertThat(page.locator("#es-id-mega-search-container")).isVisible();
            page.mouse().click(page.locator("#es-id-home-test-content").boundingBox().x + 2,
                    page.locator("#es-id-home-test-content").boundingBox().y + 2);
            assertThat(page.locator("#es-id-mega-search-container")).isHidden();
            assertEquals(0, ((Number) page.evaluate("() => window.contentClicks")).intValue());
            assertFalse((Boolean) page.locator("#es-id-content")
                    .evaluate("element => element.classList.contains('es-search-open')"));
            page.locator("#es-id-mega-search").click();
            page.locator("#es-id-mega-search").press("Escape");
            assertFalse((Boolean) page.locator("#es-id-content")
                    .evaluate("element => element.classList.contains('es-search-open')"));
        }
    }

    @Test
    void explicitWorkflowStartIsConsumedAndDoesNotReopenOnReload() {
        page.navigate("http://signature.test/?workflowId=20&keep=1");
        page.waitForFunction("() => window.searchReady === true");
        assertThat(page.locator("#es-id-wiz-workflow-sign-modal")).isVisible();
        assertEquals("http://signature.test/?keep=1", page.url());
        assertThat(page.locator("#es-id-mega-search-container")).isHidden();
        page.reload();
        page.waitForFunction("() => window.searchReady === true");
        assertThat(page.locator("#es-id-wiz-workflow-sign-modal")).isHidden();
        page.navigate("http://signature.test/?workflowId=99");
        page.waitForFunction("() => window.searchReady === true");
        assertThat(page.locator("#es-id-wiz-workflow-sign-modal")).isHidden();
    }

    @Test
    void clickingNonInteractivePanelContentKeepsSearchOpenAndTabOutsideClosesIt() {
        page.locator("#es-id-mega-search").click();
        page.locator("#es-id-search-title").click();
        assertThat(page.locator("#es-id-mega-search-container")).isVisible();
        page.locator("#es-id-search-help").click();
        assertThat(page.locator("#es-id-mega-search-container")).isVisible();
        search("Convention");
        page.locator("#es-id-search-result-details-0").click();
        assertThat(page.locator("#es-id-mega-search-container")).isVisible();
        page.locator("#es-id-search-tag-select-selected").click();
        page.locator("#es-id-search-tag-select-options .ss-option").click();
        assertThat(page.locator("#es-id-search-summary")).containsText("1");
        page.locator("#es-id-search-tag-select-value-1 span").click();
        assertThat(page.locator("#es-id-mega-search-container")).isVisible();
        page.locator("#es-id-search-tag-select-remove-1").click();
        assertThat(page.locator("#es-id-search-summary")).containsText("15");
        page.locator("#es-id-search-page-next").click();
        assertThat(page.locator("#es-id-mega-search-container")).isVisible();
        page.locator("#es-id-search-page-next").press("Tab");
        assertThat(page.locator("#es-id-home-test-content")).isFocused();
        assertThat(page.locator("#es-id-mega-search-container")).isHidden();
    }

    @Test
    void liveSearchRanksExactMatchesAndCategoriesDoNotRequestTheServerAgain() {
        assertThat(page.locator("#es-id-search-toolbar")).isHidden();
        assertEquals(0, requests.size());
        page.locator("#es-id-mega-search").fill("Co");
        page.locator("#es-id-mega-search").fill("Conv");
        search("Convention");
        assertThat(page.locator("#es-id-search-summary")).containsText("15");
        assertThat(page.locator("#es-id-mega-result-body article")).hasCount(5);
        assertThat(page.locator("#es-id-search-result-0 h4 a")).hasText("Circuit Convention");
        assertThat(page.locator("#es-id-search-result-action-0")).hasAttribute("href", "/user/start-workflow/20");
        assertThat(page.locator("#es-id-search-result-action-1")).hasAttribute("href", "/user/start-form/30");
        assertThat(page.locator("#es-id-search-result-2 h4 a")).hasText("Convention");
        assertThat(page.locator("#es-id-search-help")).isHidden();
        assertThat(page.locator("#es-id-search-count-signBook")).hasText("13");
        page.locator("#es-id-search-type-signBook").click();
        assertThat(page.locator("#es-id-search-result-0 h4 a")).hasAttribute("href", "/user/signbooks/12");
        page.locator("#es-id-search-type-form").click();
        assertThat(page.locator("#es-id-search-type-form")).hasAttribute("aria-pressed", "true");
        assertThat(page.locator("#es-id-search-summary")).containsText("1");
        assertThat(page.locator("#es-id-mega-result-body article")).hasCount(1);
        assertThat(page.locator("#es-id-search-result-action-0")).hasAttribute("href", "/user/start-form/30");
        page.locator("#es-id-search-type-all").click();
        assertThat(page.locator("#es-id-mega-result-body article")).hasCount(5);
        assertEquals(1, requests.size());
        assertFalse((Boolean) page.evaluate("() => Boolean(document.querySelector('.modal-backdrop, .ss-content.ss-open'))"));
    }

    @Test
    void tagsCanBeRemovedAndCategoryChangesPreserveTheText() {
        search("Convention");
        assertThat(page.locator("#es-id-search-tag-select-selected .ss-placeholder")).hasText(translatedMessage("home.search.addTag"));
        page.locator("#es-id-search-tag-select-selected").click();
        assertThat(page.locator("#es-id-search-tag-select-options")).isVisible();
        assertEquals(page.locator("#es-id-search-tag-select-selected").boundingBox().x,
                page.locator("#es-id-search-tag-select-options").boundingBox().x, 1.0);
        assertEquals(page.locator("#es-id-search-tag-select-selected").boundingBox().width,
                page.locator("#es-id-search-tag-select-options").boundingBox().width, 1.0);
        assertEquals(page.locator("#es-id-search-tag-select-selected").boundingBox().y + page.locator("#es-id-search-tag-select-selected").boundingBox().height,
                page.locator("#es-id-search-tag-select-options").boundingBox().y, 1.0);
        page.locator("#es-id-search-tag-select-options .ss-option").click();
        assertThat(page.locator("#es-id-search-tag-select-selected")).containsText("RH <Urgent>");
        assertEquals("16px", page.locator("#es-id-search-tag-select-remove-1 i").evaluate("element => getComputedStyle(element, '::before').fontSize"));
        assertEquals("rgb(171, 205, 239)", page.locator("#es-id-search-tag-select-value-1 .badge").evaluate("element => getComputedStyle(element).backgroundColor"));
        assertEquals("rgb(171, 205, 239)", page.locator("#es-id-search-tag-select-options .ss-option .badge").evaluate("element => getComputedStyle(element).backgroundColor"));
        assertThat(page.locator("#es-id-search-summary")).containsText("1");
        assertThat(page.locator("#es-id-search-tag-select-remove-1")).hasAttribute("aria-label", "Supprimer le filtre RH <Urgent>");
        page.locator("#es-id-search-tag-select-remove-1").click();
        assertThat(page.locator("#es-id-search-summary")).containsText("15");
        assertThat(page.locator("#es-id-search-tag-select-selected .ss-value")).hasCount(0);
        page.locator("#es-id-search-tag-select-selected").click();
        page.locator("#es-id-search-tag-select-options .ss-option").click();
        assertThat(page.locator("#es-id-search-summary")).containsText("1");
        page.locator("#es-id-search-type-form").click();
        page.locator("#es-id-search-tag-select-remove-1").click();
        assertThat(page.locator("#es-id-search-type-form")).hasAttribute("aria-pressed", "true");
        page.locator("#es-id-search-type-all").click();
        assertThat(page.locator("#es-id-search-summary")).containsText("15");
        assertThat(page.locator("#es-id-mega-search")).hasValue("Convention");
        assertThat(page.locator("#es-id-search-type-all")).hasAttribute("aria-pressed", "true");
        assertThat(page.locator("#es-id-search-reset")).hasCount(0);
    }

    @Test
    void tagOptionsRemainClickableBeyondTheEmptySearchPanel() {
        page.locator("#es-id-search-tag-select").evaluate("""
                select => {
                    const option = select.slim.getData()[0];
                    select.slim.setData([option, ...['2', '3'].map(value => ({value, text: option.text, html: option.html}))]);
                }
                """);
        for (int width : List.of(390, 1440)) {
            page.setViewportSize(width, 900);
            page.locator("#es-id-mega-search").click();
            assertEquals("visible", page.locator("#es-id-mega-search-container")
                    .evaluate("element => getComputedStyle(element).overflowY"));
            page.locator("#es-id-search-tag-select-selected").click();
            assertThat(page.locator("#es-id-search-tag-select-options")).isVisible();
            page.locator("#es-id-search-tag-select-options .ss-option").last().hover();
            assertTrue((Boolean) page.locator("#es-id-search-tag-select-options .ss-option").last().evaluate("""
                    element => {
                        const rect = element.getBoundingClientRect();
                        const panel = document.getElementById('es-id-mega-search-container').getBoundingClientRect();
                        return rect.bottom > panel.bottom
                            && element.contains(document.elementFromPoint(rect.left + rect.width / 2, rect.bottom - 2));
                    }
                    """));
            page.locator("#es-id-search-tag-select-options .ss-option").first().click();
            assertThat(page.locator("#es-id-search-summary")).containsText("1");
            page.locator("#es-id-search-tag-select-remove-1").click();
            assertThat(page.locator("#es-id-search-tag-select-selected .ss-placeholder")).hasText(translatedMessage("home.search.addTag"));
        }
    }

    @Test
    void sortingAndPaginationStayLocalAndIndirectMatchesAreExplained() {
        search("Convention");
        page.locator("#es-id-search-page-next").click();
        assertThat(page.locator("#es-id-search-range")).hasText("Affichage de 6 à 10 sur 15 résultats");
        page.locator("#es-id-search-page-next").click();
        assertThat(page.locator("#es-id-search-page-2")).isFocused();
        assertThat(page.locator("#es-id-mega-result-body article")).hasCount(5);
        assertThat(page.locator("#es-id-search-range")).hasText("Affichage de 11 à 15 sur 15 résultats");
        assertThat(page.locator("#es-id-search-result-14")).containsText("Correspondance via « Circuit Convention »");
        page.locator("#es-id-search-sort").selectOption("date");
        assertThat(page.locator("#es-id-search-result-0 h4")).hasText("Annexe financière");
        page.locator("#es-id-search-sort").selectOption("title");
        assertThat(page.locator("#es-id-search-result-0 h4")).hasText("Annexe financière");
        assertEquals(1, requests.size());
    }

    @Test
    void keyboardAndTextClearPreserveTheSelectedFilters() {
        page.keyboard().press("Control+k");
        assertThat(page.locator("#es-id-mega-search")).isFocused();
        page.locator("#es-id-mega-search").fill("C");
        assertThat(page.locator("#es-id-search-state")).containsText("deux caractères");
        assertThat(page.locator("#es-id-search-help")).isVisible();
        assertEquals(0, requests.size());
        page.locator("#es-id-mega-search").press("Enter");
        assertThat(page.locator("#es-id-search-summary")).containsText("15");
        page.locator("#es-id-search-type-form").click();
        page.locator("#es-id-mega-search").press("Escape");
        assertThat(page.locator("#es-id-mega-search-container")).isHidden();
        assertThat(page.locator("#es-id-mega-search")).hasValue("C");
        page.locator("#es-id-mega-search").click();
        page.locator("#es-id-mega-search").fill("");
        assertThat(page.locator("#es-id-mega-search")).hasValue("");
        assertThat(page.locator("#es-id-search-type-form")).hasAttribute("aria-pressed", "true");
        assertThat(page.locator("#es-id-search-summary")).hasText("Résultats : 1");
        page.locator("#es-id-search-type-all").click();
        assertThat(page.locator("#es-id-search-toolbar")).isHidden();
        assertThat(page.locator("#es-id-search-help")).isHidden();
        assertThat(page.locator("#es-id-search-state")).isHidden();
    }

    @Test
    void emptyAndErrorStatesReplaceOldResultsAndCanRecover() {
        search("Convention");
        search("absent");
        assertThat(page.locator("#es-id-search-state")).containsText("Aucun résultat");
        assertThat(page.locator("#es-id-mega-result-body article")).hasCount(0);
        assertThat(page.locator("#es-id-search-pagination")).isHidden();
        search("error");
        assertThat(page.locator("#es-id-search-state")).hasText(translatedMessage("home.search.error"));
        assertThat(page.locator("#es-id-mega-result")).hasAttribute("aria-busy", "false");
        search("Convention");
        assertThat(page.locator("#es-id-mega-result-body article")).hasCount(5);
    }

    @Test
    void staleResponsesCannotOverwriteANewerQueryOrRestoreClearedResults() throws Exception {
        List<Route> delayed = new ArrayList<>();
        page.route("**/user/search", delayed::add);
        page.locator("#es-id-mega-search").fill("Ancienne");
        page.locator("#es-id-mega-search").press("Enter");
        page.waitForCondition(() -> delayed.size() == 1);
        page.locator("#es-id-mega-search").fill("Convention");
        page.locator("#es-id-mega-search").press("Enter");
        page.waitForCondition(() -> delayed.size() == 2);
        delayed.get(1).fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(searchHtml(results())));
        assertThat(page.locator("#es-id-search-summary")).containsText("Convention");
        delayed.get(0).fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(searchHtml(List.of())));
        assertThat(page.locator("#es-id-mega-result-body article")).hasCount(5);
        page.locator("#es-id-mega-search").fill("Autre");
        page.locator("#es-id-mega-search").press("Enter");
        page.waitForCondition(() -> delayed.size() == 3);
        page.locator("#es-id-mega-search").fill("");
        delayed.get(2).fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(searchHtml(results())));
        assertThat(page.locator("#es-id-search-toolbar")).isHidden();
        assertThat(page.locator("#es-id-mega-result-body article")).hasCount(0);
    }

    @Test
    void panelStaysAboveTheFooterOnShortScreensAndWhenFooterHeightChanges() {
        search("Convention");
        for (int width : List.of(320, 768, 1440)) {
            for (int height : List.of(400, 900)) {
                page.setViewportSize(width, height);
                page.waitForFunction("""
                        () => {
                            const panel = document.getElementById('es-id-mega-search-container').getBoundingClientRect();
                            const footer = document.getElementById('es-id-home-test-footer').getBoundingClientRect();
                            const bottom = footer.height > 0 ? footer.top : innerHeight;
                            return panel.bottom <= bottom - 8 && panel.height <= 640;
                        }
                        """);
                assertThat(page.locator("#es-id-mega-search-container")).isVisible();
            }
        }
        page.setViewportSize(1440, 400);
        page.evaluate("() => document.getElementById('es-id-home-test-footer').style.minHeight = '150px'");
        page.waitForFunction("""
                () => document.getElementById('es-id-mega-search-container').getBoundingClientRect().bottom
                    <= document.getElementById('es-id-home-test-footer').getBoundingClientRect().top - 8
                """);
        assertTrue((Boolean) page.locator("#es-id-search-panel-scroll")
                .evaluate("element => element.scrollHeight > element.clientHeight"));
        page.locator("#es-id-search-page-next").click();
        assertThat(page.locator("#es-id-search-range")).hasText("Affichage de 6 à 10 sur 15 résultats");
    }

    @Test
    void resultTitlesAreEscapedAndTheComponentFitsMobileAndDesktop() throws Exception {
        search("Convention");
        page.locator("#es-id-search-sort").selectOption("date");
        assertThat(page.locator("#es-id-mega-result-body img")).hasCount(0);
        assertThat(page.locator("#es-id-search-result-action-0")).hasAttribute("aria-label", "Ouvrir");
        assertThat(page.locator("#es-id-search-result-action-0 .fi-rr-overview")).hasCount(1);
        assertThat(page.locator("#es-id-search-result-meta-0 .es-badge-status")).hasText(translatedMessage("signbook.status.pending"));
        assertEquals("14px", page.locator("#es-id-search-result-meta-0 .es-badge-status i")
                .evaluate("element => getComputedStyle(element, '::before').fontSize"));
        assertEquals("20px", page.locator("#es-id-search-type-workflow i")
                .evaluate("element => getComputedStyle(element, '::before').fontSize"));
        assertThat(page.locator("#es-id-search-result-meta-0")).containsText("Créé par Jeanne Dupont");
        assertThat(page.locator("#es-id-search-result-title-0 .es-badge-status")).hasCount(0);
        assertThat(page.locator("#es-id-search-clear")).hasCount(0);
        assertNotEquals(page.locator("#es-id-search-type-workflow").evaluate("element => getComputedStyle(element).color"),
                page.locator("#es-id-search-type-form").evaluate("element => getComputedStyle(element).color"));
        assertThat(page.locator("#es-id-search-type-workflow .fi-rr-diagram-project")).hasCount(1);
        assertThat(page.locator("#es-id-search-type-form .fi-rr-poll-h")).hasCount(1);
        page.locator("#es-id-search-type-workflow").click();
        assertThat(page.locator("#es-id-search-result-title-0 .fi-rr-diagram-project")).hasCount(1);
        assertTrue((Boolean) page.locator("#es-id-search-result-title-0 .badge")
                .evaluate("element => element.classList.contains('bg-danger-subtle') && element.classList.contains('text-danger-emphasis')"));
        assertTrue((Boolean) page.locator("#es-id-search-result-title-0 .fi-rr-diagram-project")
                .evaluate("element => element.classList.contains('text-danger-emphasis')"));
        assertThat(page.locator("#es-id-search-result-meta-0")).hasCount(0);
        assertThat(page.locator("#es-id-search-result-action-0 .fi-rr-angle-right")).hasCount(1);
        page.locator("#es-id-search-type-form").click();
        assertThat(page.locator("#es-id-search-result-title-0 .fi-rr-poll-h")).hasCount(1);
        assertTrue((Boolean) page.locator("#es-id-search-result-title-0 .badge")
                .evaluate("element => element.classList.contains('bg-primary-subtle') && element.classList.contains('text-primary-emphasis')"));
        assertTrue((Boolean) page.locator("#es-id-search-result-title-0 .fi-rr-poll-h")
                .evaluate("element => element.classList.contains('text-primary-emphasis')"));
        assertThat(page.locator("#es-id-search-result-action-0 .fi-rr-angle-right")).hasCount(1);
        page.locator("#es-id-search-type-all").click();
        for (int width : List.of(320, 390, 768, 1440)) {
            page.setViewportSize(width, 900);
            assertTrue((Boolean) page.evaluate("() => document.documentElement.scrollWidth <= innerWidth"), "Overflow at " + width);
            assertThat(page.locator("#es-id-mega-search")).isVisible();
            assertThat(page.locator("#es-id-mega-search-container")).isVisible();
            assertTrue((Boolean) page.evaluate("""
                    () => document.getElementById('es-id-mega-search-container').getBoundingClientRect().top
                        >= document.getElementById('es-id-mega-search-input-group').getBoundingClientRect().bottom
                    """));
            assertTrue(page.locator("#es-id-mega-search-container").boundingBox().height <= 640);
            assertTrue(page.locator("#es-id-search-result-meta-0 .es-badge-status").boundingBox().width
                    < page.locator("#es-id-search-result-meta-0").boundingBox().width * 0.8);
            if (width == 1440) {
                assertTrue(page.locator("#es-id-search-toolbar").boundingBox().height <= 52);
                assertTrue(page.locator("#es-id-search-result-2").boundingBox().height <= 100);
            }
        }
        Path artifacts = Path.of("target/playwright-artifacts/home-search");
        Files.createDirectories(artifacts);
        page.screenshot(new Page.ScreenshotOptions().setPath(artifacts.resolve("desktop.png")).setFullPage(true));
        page.setViewportSize(390, 900);
        page.screenshot(new Page.ScreenshotOptions().setPath(artifacts.resolve("mobile.png")).setFullPage(true));
        assertFalse((Boolean) page.evaluate("() => Boolean(window.titleExecuted)"));
    }

    private void search(String text) {
        page.locator("#es-id-mega-search").fill(text);
        page.waitForFunction("() => document.getElementById('es-id-mega-result').getAttribute('aria-busy') === 'false'");
    }

    @Test
    void allResultTypesHaveEqualHeightAndLongTitlesRemainAccessible() {
        search("Convention");
        for (int width : List.of(320, 390, 768, 1440)) {
            page.setViewportSize(width, 900);
            assertTrue((Boolean) page.locator("#es-id-mega-result-body").evaluate("""
                    element => Array.from(element.querySelectorAll('article > a')).every(action => {
                        const bounds = action.getBoundingClientRect();
                        const row = action.parentElement.getBoundingClientRect();
                        return bounds.left >= row.left && bounds.right <= row.right && row.right <= innerWidth;
                    })
                    """));
        }
        page.locator("#es-id-search-type-signBook").click();
        assertThat(page.locator("#es-id-search-result-0 h4 a")).hasAttribute("title", "Convention");
        assertThat(page.locator("#es-id-search-result-meta-0")).containsText("Jeanne Dupont");
    }

    @Test
    void navbarSignatureCarouselKeepsItsSizeAndDoesNotStartCyclingAfterNavigation() {
        page.evaluate("""
                async () => {
                    const table = document.createElement('table');
                    table.style.width = '400px';
                    table.innerHTML = '<tbody><tr><td id="es-id-navbar-user-signatures-content"></td></tr></tbody>';
                    document.body.append(table);
                    const {GlobalUi} = await import('/js/modules/ui/GlobalUi.js');
                    await Object.create(GlobalUi.prototype).refreshUiFetchData();
                    window.navbarSlides = 0;
                    document.getElementById('carouselSign').addEventListener('slid.bs.carousel', () => window.navbarSlides++);
                }
                """);
        assertThat(page.locator("#carouselSign")).hasAttribute("data-bs-interval", "false");
        assertThat(page.locator("#carouselSign")).hasAttribute("data-bs-wrap", "false");
        for (int round = 0; round < 3; round++) {
            page.locator("#carouselSign .carousel-control-next").click();
            assertThat(page.locator("#carouselSign .carousel-item.active img")).hasAttribute("src", "/ws-secure/ui/signatures/102");
            page.locator("#carouselSign .carousel-control-prev").click();
            assertThat(page.locator("#carouselSign .carousel-item.active img")).hasAttribute("src", "/ws-secure/ui/signatures/101");
        }
        page.waitForTimeout(5500);
        assertThat(page.locator("#carouselSign .carousel-item.active img")).hasAttribute("src", "/ws-secure/ui/signatures/101");
        assertEquals(6, ((Number) page.evaluate("window.navbarSlides")).intValue());
    }

    @Test
    void sharedUserFragmentsRenderActionsAndCsrfWithoutRebuildingMarkup() {
        page.evaluate("""
                async () => {
                    for (const id of ['es-id-navbar-su-users-list', 'es-id-navbar-user-signatures-content', 'es-id-navbar-keystore-content', 'es-id-user-settings-signatures-body', 'es-id-user-settings-delete-sign-forms', 'es-id-user-settings-current-keystore']) {
                        const element = document.createElement('div');
                        element.id = id;
                        document.body.append(element);
                    }
                    const {GlobalUi} = await import('/js/modules/ui/GlobalUi.js');
                    const {UserUi} = await import('/js/modules/ui/users/UserUi.js');
                    await Object.create(GlobalUi.prototype).refreshUiFetchData();
                    Object.create(UserUi.prototype).applyUiMe(JSON.parse(sessionStorage.getItem('uiMe')));
                }
                """);
        assertThat(page.locator("#es-settings-signature-carousel .carousel-item")).hasCount(1);
        assertThat(page.locator("#es-settings-signature-carousel .es-signature-default-choice")).hasCount(4);
        assertThat(page.locator("#es-id-user-settings-delete-sign-forms form")).hasCount(2);
        assertThat(page.locator("#deleteForm-101")).hasAttribute("action", "/user/users/delete-sign/101");
        assertThat(page.locator("#deleteForm-101 input[name='_csrf']")).hasValue("test-token");
        assertThat(page.locator("#es-id-navbar-user-signatures-content .carousel-item")).hasCount(2);
        assertThat(page.locator("#es-id-navbar-keystore-content #es-id-nav-keystore-info")).hasText("Actif");
        assertThat(page.locator("#es-id-nav-keystore-settings-link")).hasAttribute("href", "/user/users#es-id-alert-user-electronic-signature-settings");
        assertThat(page.locator("#es-id-nav-keystore-settings-link")).hasAttribute("title", "Modifier mon certificat");
        assertThat(page.locator("#es-id-nav-keystore-settings-link .fi-rr-server-key")).hasCount(1);
        assertThat(page.locator("#es-id-navbar-su-users-list form")).hasAttribute("action", "/user/users/shares/change?eppn=shared@example.org&userShareId=3");
    }

    @Test
    void firstTabAnnouncesSkipLinkPresentInInitialHomeHtml() throws Exception {
        org.jsoup.nodes.Element link = org.jsoup.Jsoup.parse(fixture()).getElementById("es-skip-link");
        assertFalse(link.hasAttr("hidden"));
        assertFalse(link.hasAttr("tabindex"));
        page.reload();
        page.waitForFunction("() => window.searchReady === true");
        assertThat(page.locator("#es-skip-link")).hasCSS("clip", "rect(0px, 0px, 0px, 0px)");
        String label = messages.getMessage("accessibility.skip.main", null, Locale.FRENCH);
        if ("true".equals(System.getenv("ES_ORCA_TEST"))) {
            Path log = Path.of(System.getenv("ES_ORCA_LOG"));
            page.bringToFront();
            long[] activity = {Files.size(log), System.nanoTime()};
            page.waitForCondition(() -> {
                try {
                    long size = Files.size(log);
                    if (size != activity[0]) {
                        activity[0] = size;
                        activity[1] = System.nanoTime();
                    }
                    return System.nanoTime() - activity[1] >= 200_000_000;
                } catch (java.io.IOException exception) {
                    throw new java.io.UncheckedIOException(exception);
                }
            });
            int start = Files.readString(log).length();
            NativeKeyboard.pressNativeKey(0xff09);
            page.waitForCondition(() -> {
                try {
                    return Files.readString(log).substring(start).lines()
                            .anyMatch(line -> line.contains("SPEECH OUTPUT:") && line.contains(label));
                } catch (java.io.IOException exception) {
                    throw new java.io.UncheckedIOException(exception);
                }
            });
        } else {
            page.keyboard().press("Tab");
        }
        assertThat(page.locator("#es-skip-link")).isFocused();
        assertThat(page.locator("#es-skip-link")).hasAccessibleName(label);
        assertThat(page.locator("#es-skip-link")).hasCSS("clip", "auto");
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-home-documents-source")).isFocused();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "#es-skip-target", "#es-id-home-documents-source"})
    void documentSkipRouteDoesNotDependOnPreviousFragment(String fragment) {
        page.navigate("http://signature.test/?keyboard=1" + fragment);
        page.waitForFunction("() => window.searchReady === true");
        assertEquals("", page.evaluate("location.hash"));
        assertEquals("?keyboard=1", page.evaluate("location.search"));
        page.locator("#es-skip-link").focus();
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-home-documents-source")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-home-documents-source a.btn")).isFocused();
        assertEquals("", page.evaluate("location.hash"));
    }

    @Test
    void skipLinkFocusesDocumentsAndOnlyOpenActionsAreTabStops() {
        page.locator("#es-skip-link").focus();
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-home-documents-source")).isFocused();
        assertEquals("", page.evaluate("location.hash"));
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-home-documents-source a.btn")).isFocused();
        assertThat(page.locator("#es-id-home-documents-source a.btn")).hasAccessibleName("Ouvrir : Convention");
        assertEquals(1, page.locator("#es-id-home-documents-source").evaluate("element => Array.from(element.querySelectorAll('a,button,input,[tabindex]')).filter(item => item.tabIndex >= 0).length"));
        page.setViewportSize(390, 844);
        assertThat(page.locator("#es-id-home-documents-source a.btn")).isVisible();
        page.locator("#es-skip-link").focus();
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-home-documents-source")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-home-documents-source a.btn")).isFocused();
    }

    @Test
    void signatureTypeFollowsAvailableTableWidth() throws Exception {
        page.addStyleTag(new Page.AddStyleTagOptions().setContent(Files.readString(Path.of("src/main/resources/static/css/layout.css"))));
        page.setViewportSize(1440, 900);
        Locator container = page.locator("#es-id-home-documents-table-container");
        Locator signatureType = container.locator("tbody > tr[data-document-row='primary'] > .es-home-document-sign-type-column");
        container.evaluate("element => element.style.width = '1100px'");
        assertThat(signatureType).isVisible();
        assertThat(signatureType).hasText(translatedMessage("signbook.signtype.signature"));
        container.evaluate("element => element.style.width = '700px'");
        assertThat(container.locator("tbody > tr[data-document-row='primary']")).isVisible();
        assertTrue((Boolean) container.evaluate("element => element.scrollWidth <= element.clientWidth"));
    }

    @Test
    void documentTableHeaderFitsMobileAndHidesBelow430Pixels() {
        Locator container = page.locator("#es-id-home-documents-table-container");
        Locator header = container.locator("thead");
        Locator actions = header.locator(".es-home-document-actions-column");
        for (int width : List.of(430, 575, 767)) {
            page.setViewportSize(width, 900);
            assertThat(header).isVisible();
            assertThat(actions).hasCSS("white-space", "nowrap");
            assertTrue((Boolean) actions.evaluate("element => element.scrollWidth <= element.clientWidth"));
        }
        for (int width : List.of(320, 390, 429)) {
            page.setViewportSize(width, 900);
            assertThat(header).isHidden();
            assertThat(page.locator("#es-id-documents-table-body")).isVisible();
        }
    }

    @Test
    void documentNamesAndActionsHaveSpaceOnMobile() {
        Locator wrapper = page.locator("#es-id-documents-table-wrapper");
        Locator row = wrapper.locator("[data-document-row='primary']");
        Locator name = row.locator(".es-home-document-name-column");
        Locator child = wrapper.locator("[data-es-sign-request-id='41'] .es-home-document-child-title");
        String title = "Convention pluriannuelle de coopération avec les établissements partenaires";

        page.locator("#es-id-to-sign-list").evaluate("""
                list => {
                    const panel = document.createElement('div');
                    panel.id = 'es-id-to-sign-div';
                    panel.className = 'p-2';
                    panel.style.minHeight = '18rem';
                    list.before(panel);
                    panel.append(list);
                }
                """);
        name.locator("span").evaluate("(element, title) => element.textContent = title", title);
        child.evaluate("(element, title) => element.textContent = title", title);
        for (int width : List.of(320, 390)) {
            page.setViewportSize(width, 900);
            page.evaluate("() => window.homeController.applyDocumentFilters()");
            assertThat(row.locator(".es-home-document-creator-column")).isHidden();
            assertThat(name).hasText(title);
            assertThat(name).hasCSS("white-space", "normal");
            assertTrue(name.boundingBox().width > wrapper.boundingBox().width / 2);
            assertThat(row.getByRole(AriaRole.LINK)).isVisible();
            assertTrue((Boolean) wrapper.evaluate("element => element.scrollWidth <= element.clientWidth + 1"));

            wrapper.locator("[data-document-row='secondary'] .collapse").evaluate("element => element.classList.add('show')");
            assertThat(child).hasCSS("white-space", "normal");
            assertThat(child).hasText(title);
            assertTrue((Boolean) wrapper.evaluate("element => element.scrollWidth <= element.clientWidth + 1"));
        }
    }

    @Test
    void favoritesStayVisibleOnOneColumnWithDesktopPreferenceCollapsed() {
        page.locator("#es-id-content").evaluate("""
                content => content.insertAdjacentHTML('beforeend',
                    '<div id="es-id-favorites-column" class="col-12 d-none"><button type="button">Favori</button></div>')
                """);
        Locator favorites = page.locator("#es-id-favorites-column");
        page.setViewportSize(992, 900);
        assertThat(favorites).isHidden();
        page.setViewportSize(991, 900);
        assertThat(favorites).isVisible();
        page.setViewportSize(390, 900);
        assertThat(favorites).isVisible();
        page.setViewportSize(1440, 900);
        assertThat(favorites).isHidden();
    }

    @Test
    void emptyFavoriteMessagesAppearAfterRemovingLastWorkflowOrFormFavorite() {
        page.evaluate("""
                () => {
                    for (const id of ['es-id-my-favorites-workflows', 'es-id-no-favorites-workflows',
                            'es-id-my-favorites-forms', 'es-id-no-favorites-forms']) {
                        document.getElementById(id)?.remove();
                    }
                    document.body.insertAdjacentHTML('beforeend', `
                        <div id="es-id-my-favorites-workflows">
                            <div id="btn-workflow-20"></div>
                            <div id="es-id-no-favorites-workflows" class="d-none">Aucun circuit</div>
                        </div>
                        <div id="es-id-my-favorites-forms">
                            <div id="btn-form-30" class="es-form-button"><a data-es-form-id="30"></a></div>
                            <div id="es-id-no-favorites-forms" class="d-none">Aucun formulaire</div>
                        </div>`);
                }
                """);

        page.evaluate("""
                () => {
                    for (const [type, id] of [['workflow', '20'], ['form', '30']]) {
                        homeController.syncFavoriteItem(type, id, false);
                        homeController.syncFavoriteEmptyState(type);
                    }
                }
                """);

        assertThat(page.locator("#es-id-no-favorites-workflows")).isVisible();
        assertThat(page.locator("#es-id-no-favorites-forms")).isVisible();
    }

    @Test
    void homeDocumentsAreRenderedByThymeleafAndKeepNestedNavigation() {
        assertThat(page.locator("#es-id-to-sign-list [data-document-row='primary']")).hasCount(1);
        assertThat(page.locator("#es-id-to-sign-list [data-es-sign-request-id='41']")).hasAttribute("data-href", "/user/signrequests/41");
        assertThat(page.locator("#es-id-to-sign-list .es-badge-status").first()).hasText(translatedMessage("signbook.status.pending"));
        assertThat(page.locator("#es-id-home-comment-21")).hasText("1");
        assertThat(page.locator("#es-id-home-comment-21")).hasClass(java.util.regex.Pattern.compile(".*rounded-pill.*bg-success-subtle.*text-success.*"));
        assertThat(page.locator("#es-id-home-comment-21 .fi-rr-comments")).hasAttribute("aria-hidden", "true");
        assertTrue((Boolean) page.locator("#es-id-home-comment-21 + .es-comment-preview").evaluate("""
            element => {
                element.classList.add('show');
                const displayed = getComputedStyle(element).display !== 'none';
                element.classList.remove('show');
                return displayed;
            }
            """));
        assertThat(page.locator("#es-id-home-comment-21 + .es-comment-preview .es-comment-preview-text")).hasCount(2);
        assertThat(page.locator("#es-id-home-comment-21 + .es-comment-preview pre, #es-id-home-comment-21 + .es-comment-preview .dropdown-item")).hasCount(0);
        assertThat(page.locator("#es-id-to-sign-list img")).hasCount(0);
        page.evaluate("async () => await window.homeController.refreshToSignListOnce()");
        assertThat(page.locator("#es-id-to-sign-list [data-document-row='primary']")).hasCount(1);
    }

    private String uiHtml() throws Exception {
        UiDataDto data = mapper.readValue("""
                {"currentUser":{"user":{"id":1,"eppn":"owner","firstname":"Jeanne","name":"Dupont","userType":"ldap","defaultSignImageNumber":0},
                "authUser":{"eppn":"owner"},"suUsers":[{"eppn":"shared@example.org","firstname":"Partagé","name":"<img>","userShareId":3}],
                "userImagesIds":[101,102],"keystoreFileName":"certificat.p12"}}
                """, UiDataDto.class);
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addDialect(new LayoutDialect());
        engine.addDialect(new HtmxDialect(JsonMapper.builder().build()));
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("uiData", data);
        context.setVariable("uiDataJson", mapper.writeValueAsString(data));
        context.setVariable("_csrf", new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "test-token"));
        return engine.process("fragments/users/ui-data", context);
    }

    private String homeHtml() throws Exception {
        UiHomeDto home = new UiHomeDto(30L, 20L, "/ws-secure/ui/warnings/read", List.of(), List.of());
        UiHomeDto.SignBookItem book = new UiHomeDto.SignBookItem(21L, 41L, "Description", "Convention", "Circuit RH", "Jeanne Dupont", "21/03/2024", "Convention", true,
                List.of(new UiHomeDto.PostitItem("Jeanne", "Commentaire <img>")),
                List.of(new UiHomeDto.SignRequestItem(41L, "Document A", "pending", false), new UiHomeDto.SignRequestItem(42L, "Document B", "completed", true)));
        book.setSignRequestCount(2);
        book.setSignType("signature");
        home.setToSignSignBooks(List.of(book));
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addDialect(new LayoutDialect());
        engine.addDialect(new HtmxDialect(JsonMapper.builder().build()));
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("home", home);
        context.setVariable("homeJson", mapper.writeValueAsString(home));
        return engine.process("user/home/includes/documents", Set.of("documents"), context);
    }

    private String searchHtml(List<UiSearchResult> results) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addDialect(new LayoutDialect());
        engine.addDialect(new HtmxDialect(JsonMapper.builder().build()));
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("results", results);
        return engine.process("user/home/includes/search-results", Set.of("results"), context);
    }

    private String fixture() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addDialect(new LayoutDialect());
        engine.addDialect(new HtmxDialect(JsonMapper.builder().build()));
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("currentUri", "/");
        String skipLink = engine.process("fragments/layout/page", Set.of("#es-skip-link"), context);
        Tag tag = new Tag("RH <Urgent>", "#abcdef");
        tag.setId(1L);
        context.setVariable("allTags", List.of(tag));
        context.setVariable("tagLabels", java.util.Map.of(tag.getId(), tag.getName()));
        context.setVariable("selectedTags", List.of());
        String component = engine.process("user/home/index", Set.of("home-search"), context) + engine.process("fragments/widgets/client-templates", Set.of("templates"), context);
        return """
                <!doctype html><html lang="fr"><head><meta name="viewport" content="width=device-width,initial-scale=1">
                <meta name="_csrf" content="test-token"><meta name="_csrf_header" content="X-CSRF-TOKEN">
                <link rel="stylesheet" href="/bootstrap.css"><link rel="stylesheet" href="/css/app.css">
                <link rel="stylesheet" href="/vendor/@flaticon/flaticon-uicons/css/regular/rounded.css">
                <link rel="stylesheet" href="/vendor/slim-select/dist/slimselect.css">
                <script src="/vendor/slim-select/dist/slimselect.js"></script>
                <script src="/i18n.js"></script><script src="/bootstrap.js"></script>
                </head><body class="es-home-page">
                """ + skipLink + """
                <header id="es-id-home-test-header" class="fixed-top bg-primary" style="height:50px"></header>
                <div id="es-id-home-wrapper" class="es-wrapper d-flex flex-column">
                <nav id="es-id-breadcrumb" class="p-2 d-flex es-breadcrumb-nav">
                """ + component + """
                </nav><main><div id="es-id-content" class="es-content-full es-page-layout es-layout-document es-main-content flex-grow-1 p-2">
                    <button id="es-id-home-test-content" class="btn btn-light" type="button">Home content</button>
                    <button id="workflow-button-20" class="start-wizard-workflow-button" data-es-workflow-id="20" type="button" data-bs-toggle="modal" data-bs-target="#es-id-wiz-workflow-sign-modal">Workflow</button>
                <div id="es-id-to-sign-list" hx-get="/user/home/documents" hx-trigger="es-home-refresh" hx-target="this" hx-swap="innerHTML"></div></div></main></div>
                <div id="es-id-footer"><footer id="es-id-home-test-footer" class="es-footer footer-light fixed-bottom">
                    <div class="es-footer-content">Footer</div>
                </footer></div>
                <div id="es-id-wiz-workflow-sign-modal" class="modal fade" aria-hidden="true"><div class="modal-dialog"><div class="modal-content">Workflow</div></div></div>
                <script type="module">
                    import {HomeUi} from '/js/modules/ui/HomeUi.js';
                    const home = Object.create(HomeUi.prototype);
                    home.toSignRefreshIntervalMs = 60_000;
                    home.activeDocumentFilter = 'to-sign';
                    home.bootstrapUrl = '/user/home/documents';
                    window.homeController = home;
                    await home.initialize();
                    await document.fonts.ready;
                    window.searchReady = true;
                </script></body></html>
                """;
    }

    private List<UiSearchResult> results() {
        List<UiSearchResult> results = new ArrayList<>();
        for (int index = 1; index <= 12; index++) {
            String title = index == 12 ? "Convention" : "Convention " + index;
            if (index == 11) title = "Convention <img src=x onerror='window.titleExecuted=true'>";
            results.add(result("signBook", title, "/user/signbooks/" + index, index));
        }
        UiSearchResult related = result("signBook", "Annexe financière", "/user/signbooks/99", 99);
        related.setRelatedTitle("Circuit Convention");
        results.add(related);
        results.add(result("workflow", "Circuit Convention", "/user/start-workflow/20", 20));
        results.add(result("form", "Formulaire Convention", "/user/start-form/30", 0));
        return results;
    }

    private UiSearchResult result(String type, String title, String url, int day) {
        UiSearchResult result = new UiSearchResult();
        result.setType(type);
        result.setTitle(title);
        result.setUrl(url);
        result.setIcon("fi fi-rr-file");
        if (type.equals("workflow")) result.setIcon("fi fi-rr-diagram-project es-project-diagram-color");
        if (type.equals("form")) result.setIcon("fi fi-rr-poll-h es-file-alt-color");
        if (day > 0) result.setDate(new Date(1_710_000_000_000L + day * 86_400_000L));
        if (type.equals("signBook")) result.setStatus("pending");
        if (type.equals("signBook")) result.setCreateBy("Jeanne Dupont");
        result.setTags(List.of(new Tag("RH", "#eeeeee")));
        return result;
    }
}
