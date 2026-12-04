package org.esupportail.esupsignature.playwright;

import com.microsoft.playwright.BrowserContext;
import org.junit.jupiter.api.AfterAll;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.Workflow;
import org.junit.jupiter.api.BeforeAll;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.Locale;
import java.util.List;
import java.util.Collections;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

class AccessibilityDisplayIT {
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
    @CsvSource({"320, light", "1440, light", "320, dark", "1440, dark"})
    void contrastSwitchPreservesThemeAndPersistsKeyboardSelection(int width, String theme) {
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
        MockServletContext servletContext = new MockServletContext();
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse()), Locale.FRENCH);
        context.setVariable("navbarDark", "dark".equals(theme));
        String navbar = engine.process("fragments/layout/nav-empty", context);
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setViewportSize(width, 900);
            page.route("http://accessibility.test/**", route -> serve(route, navbar, theme));
            page.navigate("http://accessibility.test/");
            Locator control = page.locator("#es-id-accessibility-contrast-switch");
            assertThat(control).hasCount(1);
            assertThat(control).not().isChecked();
            String navbarBackground = page.locator("#es-id-navbar").evaluate("e => getComputedStyle(e).backgroundColor").toString();
            String originalBorder = page.locator("#es-test-input").evaluate("e => getComputedStyle(e).borderColor").toString();
            control.focus();
            page.keyboard().press("Space");
            assertThat(control).isChecked();
            assertThat(page.locator("html")).hasAttribute("data-es-high-contrast", "");
            assertThat(page.locator("#es-test-input")).hasCSS("border-color", "rgb(85, 97, 110)");
            assertThat(page.locator("#es-test-muted")).hasCSS("color", "rgb(73, 81, 90)");
            assertThat(page.locator("#es-id-navbar")).hasCSS("background-color", navbarBackground);
            assertThat(control).hasCSS("outline-style", "solid");
            assertThat(page.evaluate("() => document.documentElement.scrollWidth <= innerWidth")).isEqualTo(true);
            page.reload();
            assertThat(control).isChecked();
            assertThat(page.locator("html")).hasAttribute("data-es-high-contrast", "");
            page.locator("label[for=es-id-accessibility-contrast-switch]").click();
            assertThat(control).not().isChecked();
            assertThat(page.locator("#es-test-input")).hasCSS("border-color", originalBorder);
            page.reload();
            assertThat(control).not().isChecked();
            page.locator("#es-test-input").focus();
            AccessibilityAudit.enableAccessibilityContrast(page);
            assertThat(control).isChecked();
            assertThat(page.locator("html")).hasAttribute("data-es-high-contrast", "");
            assertThat(page.locator("#es-test-input")).isFocused();
            AccessibilityAudit.enableAccessibilityContrast(page);
            assertThat(control).isChecked();
            page.reload();
            assertThat(control).isChecked();
            control.uncheck();
            // A blocked browser storage must not prevent switching the display.
            page.evaluate("() => { Storage.prototype.setItem = () => { throw new Error('blocked'); }; }");
            control.check();
            assertThat(page.locator("html")).hasAttribute("data-es-high-contrast", "");
        }
    }

    @ParameterizedTest
    @CsvSource({"320, light", "1440, light", "320, dark", "1440, dark"})
    void activeNavigationRemainsDistinctWithAndWithoutHighContrast(int width, String theme) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setFallbackToSystemLocale(false);
        messages.setDefaultEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setTemplateEngineMessageSource(messages);
        MockServletContext servletContext = new MockServletContext();
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse()), Locale.FRENCH);
        context.setVariable("currentPage", Collections.singletonMap(true, "page"));
        context.setVariable("activeMenu", "home");
        String activeLink = engine.process("fragments/layout/nav", Set.of("#es-id-link-home"), context);
        context.setVariable("activeMenu", "signbooks");
        String inactiveLink = engine.process("fragments/layout/nav", Set.of("#es-id-link-home"), context)
                .replace("es-id-link-home", "es-test-inactive-link");
        String navbar = "<header id=es-id-header class=fixed-top><nav id=es-id-navbar>"
                + "<div id=es-id-navbar-toggle class='collapse show'><ul id=es-id-navbar-buttons class=navbar-nav><li class=nav-item>"
                + activeLink + "</li><li class=nav-item>" + inactiveLink + "</li></ul></div></nav></header>";
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            page.setViewportSize(width, 900);
            page.route("http://accessibility.test/**", route -> serve(route, navbar, theme));
            page.navigate("http://accessibility.test/");
            Locator navigation = page.locator("#es-id-navbar-toggle");
            Locator header = page.locator("#es-id-header");
            if (width == 320) {
                assertThat(navigation).hasCSS("border-top-width", "1px");
                assertThat(header.evaluate("element => getComputedStyle(element, '::before').position")).isEqualTo("fixed");
                navigation.evaluate("element => element.classList.remove('show')");
                assertThat(header.evaluate("element => getComputedStyle(element, '::before').content")).isEqualTo("none");
                navigation.evaluate("element => element.classList.add('show')");
            } else {
                assertThat(navigation).hasCSS("border-top-width", "0px");
                assertThat(header.evaluate("element => getComputedStyle(element, '::before').content")).isEqualTo("none");
            }
            Locator active = page.locator("#es-id-link-home");
            Locator inactive = page.locator("#es-test-inactive-link");
            assertThat(active).hasAttribute("aria-current", "page");
            assertThat(inactive.getAttribute("aria-current")).isNull();
            assertThat(active.evaluate("e => getComputedStyle(e).backgroundColor"))
                    .isNotEqualTo(inactive.evaluate("e => getComputedStyle(e).backgroundColor"));
            page.locator("html").evaluate("e => e.setAttribute('data-es-high-contrast', '')");
            assertThat(active).hasCSS("border-top-width", "1px");
            assertThat(active).hasCSS("border-top-color", "rgb(23, 33, 43)");
            assertThat(active).hasCSS("background-color", "rgb(232, 240, 255)");
            assertThat(inactive).hasCSS("background-color", "rgb(255, 255, 255)");
            active.hover();
            assertThat(active).hasCSS("background-color", "rgb(232, 240, 255)");
            active.focus();
            assertThat(active).isFocused();
            assertThat(active).hasCSS("border-top-width", "1px");
        }
    }

    @ParameterizedTest
    @CsvSource({"false, none", "true, none", "false, autofocus", "true, autofocus",
            "false, load", "true, load", "false, released", "true, released"})
    void skipRespectsInitialFocusAndNormalTabOrder(boolean contrast, String initialFocus) {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = skipPage(browserContext, contrast, initialFocus, false);
            Locator skip = page.locator("#es-skip-link");
            if ("none".equals(initialFocus)) {
                page.waitForFunction("() => !document.getElementById('es-skip-link').hidden");
                assertThat(skip).not().isFocused();
                assertThat(skip).hasCSS("clip", "rect(0px, 0px, 0px, 0px)");
                assertThat(skip.boundingBox().width).isEqualTo(1);
                page.keyboard().press("Tab");
                assertThat(skip).isFocused();
                assertThat(skip).hasCSS("position", "fixed");
                assertThat(skip.boundingBox().width).isLessThan(400);
                assertThat(skip.boundingBox().x).isGreaterThanOrEqualTo(0);
                page.keyboard().press("Tab");
                assertThat(page.locator("#es-test-first")).isFocused();
                page.keyboard().press("Shift+Tab");
                assertThat(skip).isFocused();
                page.keyboard().press("Tab");
                assertThat(page.locator("#es-test-first")).isFocused();
                page.keyboard().press("Tab");
                assertThat(page.locator("#es-id-document-navigation-link")).isFocused();
            } else {
                page.waitForFunction("() => document.readyState === 'complete'");
                page.evaluate("() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))");
                assertThat(skip).not().isFocused();
                assertThat(skip).hasCSS("clip", "rect(0px, 0px, 0px, 0px)");
                if (!"released".equals(initialFocus)) {
                    assertThat(page.locator("#es-test-first")).isFocused();
                    page.keyboard().press("Tab");
                    assertThat(page.locator("#es-id-document-navigation-link")).isFocused();
                }
            }
            if (!"released".equals(initialFocus)) {
                for (String id : new String[]{"es-id-add-sign-button", "es-id-page-text_1",
                        "es-id-page-text_2", "es-id-document-signature-link"}) {
                    page.keyboard().press("Tab");
                    assertThat(page.locator("#" + id)).isFocused();
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"false", "true"})
    void skipPreservesShowDocumentAndSignatureNavigation(boolean contrast) {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = skipPage(browserContext, contrast, "none", false);
            page.waitForFunction("() => !document.getElementById('es-skip-link').hidden");
            assertThat(page.locator("#es-skip-link")).not().isFocused();
            page.keyboard().press("Tab");
            assertThat(page.locator("#es-skip-link")).isFocused();
            page.keyboard().press("Enter");
            assertThat(page.locator("#es-id-page-text_1")).isFocused();
            page.keyboard().press("Tab");
            assertThat(page.locator("#es-id-page-text_2")).isFocused();
            page.keyboard().press("Shift+Tab");
            assertThat(page.locator("#es-id-page-text_1")).isFocused();
            page.keyboard().press("Tab");
            assertThat(page.locator("#es-id-page-text_2")).isFocused();
            page.keyboard().press("Tab");
            assertThat(page.locator("#es-id-document-signature-link")).isFocused();
            page.keyboard().press("Enter");
            assertThat(page.locator("#es-id-add-sign-button")).isFocused();
            assertThat(page.evaluate("() => window.esTestNavigation.insertionContext({detail: 0, currentTarget: document.activeElement}).bottomRight"))
                    .isEqualTo(true);
            page.locator("#es-id-page-text_1").focus();
            page.keyboard().press("Escape");
            assertThat(page.locator("#es-id-document-signature-link")).isFocused();
        }
    }

    @ParameterizedTest
    @CsvSource({"false", "true"})
    void skipPrecedesHomePageOrderAndRemainsReachableBackwards(boolean contrast) {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = skipPage(browserContext, contrast, "none", true);
            Locator skip = page.locator("#es-skip-link");
            page.waitForFunction("() => !document.getElementById('es-skip-link').hidden");
            assertThat(skip).not().isFocused();
            assertThat(skip).hasCSS("clip", "rect(0px, 0px, 0px, 0px)");
            page.keyboard().press("Tab");
            assertThat(skip).isFocused();
            page.keyboard().press("Tab");
            assertThat(page.locator("#es-test-first")).isFocused();
            assertThat(page.locator("#workflow-button-1").evaluate("element => element.tabIndex")).isEqualTo(0);
            page.keyboard().press("Shift+Tab");
            assertThat(skip).isFocused();
            assertThat(skip).hasCSS("position", "fixed");
            for (String id : new String[]{"es-test-first", "workflow-button-1", "workflow-button-2",
                    "es-id-document-navigation-link"}) {
                page.keyboard().press("Tab");
                assertThat(page.locator("#" + id)).isFocused();
            }
            for (String id : new String[]{"workflow-button-2", "workflow-button-1", "es-test-first", "es-skip-link"}) {
                page.keyboard().press("Shift+Tab");
                assertThat(page.locator("#" + id)).isFocused();
            }
            // Compare with the browser's existing order when no skip link is present.
            page.reload();
            page.waitForFunction("() => !document.getElementById('es-skip-link').hidden");
            skip.evaluate("element => element.remove()");
            for (String id : new String[]{"es-test-first", "workflow-button-1", "workflow-button-2",
                    "es-id-document-navigation-link"}) {
                page.keyboard().press("Tab");
                assertThat(page.locator("#" + id)).isFocused();
            }
        }
    }

    private Page skipPage(BrowserContext browserContext, boolean contrast, String initialFocus, boolean home) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setFallbackToSystemLocale(false);
        messages.setDefaultEncoding("UTF-8");
        engine.setTemplateEngineMessageSource(messages);
        org.thymeleaf.context.Context context = new org.thymeleaf.context.Context(Locale.FRENCH);
        context.setVariable("currentUri", "/");
        String skip = engine.process("fragments/layout/page", Set.of("#es-skip-link", "#es-skip-target"), context);
        String featured = "";
        if (home) {
            User creator = new User();
            creator.setEppn("creator");
            Workflow first = new Workflow();
            first.setId(1L);
            first.setDescription(messages.getMessage("home.quickAccess", null, Locale.FRENCH));
            first.setCreateBy(creator);
            Workflow second = new Workflow();
            second.setId(2L);
            second.setDescription(first.getDescription());
            second.setCreateBy(creator);
            context.setVariable("featuredWorkflows", List.of(first, second));
            context.setVariable("featuredForms", List.of());
            context.setVariable("userEppn", "viewer");
            featured = engine.process("user/home/includes/new-featured", Set.of("#es-id-new-featured"), context);
        }
        String startup = "";
        String autofocus = "";
        if ("autofocus".equals(initialFocus)) {
            autofocus = " autofocus";
        } else if ("load".equals(initialFocus)) {
            startup = "window.addEventListener('load', () => document.getElementById('es-test-first').focus());";
        } else if ("released".equals(initialFocus)) {
            startup = "const first = document.getElementById('es-test-first'); first.focus(); first.blur();";
        }
        String html = "<!doctype html><html lang=fr><head><link rel=stylesheet href=/bootstrap.css>"
                + "<link rel=stylesheet href=/css/accessibility.css>"
                + "<script src=/js/modules/ui/AccessibilityDisplay.js></script></head><body>"
                + skip + "<button id=es-test-first" + autofocus + ">Navigation</button>" + featured
                + "<a id=es-id-document-navigation-link href=#es-id-page-text_1>Document</a>"
                + "<button id=es-id-add-sign-button>Signature</button><main id=es-id-pdf>"
                + "<div id=es-id-page_1 class=es-pdf-page page-num=1><div id=es-id-page-text_1 tabindex=0>Page 1</div></div>"
                + "<div id=es-id-page_2 class=es-pdf-page page-num=2><div id=es-id-page-text_2 tabindex=0>Page 2</div></div></main>"
                + "<a id=es-id-document-signature-link href=#es-id-add-sign-button>Signature</a>"
                + "<script>" + startup + "</script><script type=module>"
                + "import {SignKeyboardNavigation} from '/js/modules/ui/signrequests/SignKeyboardNavigation.js';"
                + "window.esTestNavigation = new SignKeyboardNavigation({pdfViewer: {numPages: 2, "
                + "textLayerPageNums: new Set([1, 2]), scrollToPage() {}}});</script></body></html>";
        browserContext.addInitScript("localStorage.setItem('es-accessibility-contrast', '" + contrast + "');");
        Page page = browserContext.newPage();
        page.route("http://accessibility.test/**", route -> {
            if ("/".equals(URI.create(route.request().url()).getPath())) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(html));
            } else {
                serve(route, "", "light");
            }
        });
        page.navigate("http://accessibility.test/");
        if (contrast) {
            assertThat(page.locator("html")).hasAttribute("data-es-high-contrast", "");
        } else {
            assertThat(page.locator("html")).not().hasAttribute("data-es-high-contrast", "");
        }
        return page;
    }

    private static void serve(Route route, String navbar, String theme) {
        String path = URI.create(route.request().url()).getPath();
        if (path.equals("/")) {
            route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(
                    "<!doctype html><html lang=fr><head><meta charset=UTF-8><link rel=stylesheet href=/bootstrap.css>"
                            + "<link rel=stylesheet href=/css/app.css><link rel=stylesheet href=/css/navbar-" + theme + ".css>"
                            + "<link rel=stylesheet href=/css/accessibility.css>"
                            + "<link rel=stylesheet href=/icons/css/regular/rounded.css>"
                            + "<script src=/js/modules/ui/AccessibilityDisplay.js></script></head><body>"
                            + navbar + "<main class=p-3 style='margin-top:100px'><label for=es-test-input>Champ</label>"
                            + "<input id=es-test-input class=form-control><p id=es-test-muted class=text-muted>Texte secondaire</p>"
                            + "</main></body></html>"));
            return;
        }
        String resource = "static" + path;
        if (path.equals("/bootstrap.css")) {
            resource = "static/vendor/bootstrap/dist/css/bootstrap.min.css";
        } else if (path.startsWith("/icons/")) {
            resource = "static/vendor/@flaticon/flaticon-uicons/" + path.substring(7);
        }
        ClassPathResource file = new ClassPathResource(resource);
        if (!file.exists()) {
            route.fulfill(new Route.FulfillOptions().setStatus(404));
            return;
        }
        String contentType = "text/css";
        if (path.endsWith(".js")) {
            contentType = "application/javascript";
        } else if (!path.endsWith(".css")) {
            contentType = "application/octet-stream";
        }
        try {
            route.fulfill(new Route.FulfillOptions().setContentType(contentType).setBodyBytes(file.getContentAsByteArray()));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
