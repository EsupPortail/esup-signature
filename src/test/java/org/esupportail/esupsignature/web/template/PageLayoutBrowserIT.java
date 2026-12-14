package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import org.esupportail.esupsignature.dto.page.admin.FlywayStatusDto;
import org.esupportail.esupsignature.entity.Log;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.BusinessActionType;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.Context;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.dialect.springdata.SpringDataDialect;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;

/** Tests the page shells independently of included fragments and application data. */
class PageLayoutBrowserIT {
    @ParameterizedTest
    @ValueSource(strings = {"", "es-sign-buttons-expanded"})
    void restoreActionKeepsPrimaryColor(String panelClass) {
        String html = """
                <!doctype html><html><head>
                <link rel="stylesheet" href="/bootstrap.css"><link rel="stylesheet" href="/css/app.css">
                </head><body>
                <div id="es-test-restore-actions" class="es-sign-buttons %s" style="--es-action-color: rgb(1, 2, 3)">
                    <button id="es-test-restore-button" class="btn es-btn-transparent text-primary">
                        <i class="fi fi-rr-trash-restore"></i>
                    </button>
                </div>
                <span id="es-test-primary-reference" class="text-primary"></span>
                </body></html>
                """.formatted(panelClass);
        try (Page page = browser.newPage()) {
            page.route("http://layout.test/**", route -> serveResource(route, html));
            page.navigate("http://layout.test/");
            String primaryColor = (String) page.locator("#es-test-primary-reference")
                    .evaluate("element => getComputedStyle(element).color");
            PlaywrightAssertions.assertThat(page.locator("#es-test-restore-button")).hasCSS("color", primaryColor);
            PlaywrightAssertions.assertThat(page.locator("#es-test-restore-button i")).hasCSS("color", primaryColor);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"tags/list.html", "users/list.html", "forms/list.html", "workflows/list.html", "ws-access-token/list.html", "certificats/list.html", "messages.html", "roles-managers.html", "forms/fields.html", "forms/signs.html", "workflows/targets.html", "tasks.html", "currentsessions.html", "configs/list.html"})
    void adminTablesUseConsistentActions(String template) throws Exception {
        Document document = Jsoup.parse(Files.readString(TEMPLATES.resolve("admin/" + template)));
        List<Element> headers = document.select("th").stream()
                .filter(element -> element.attr("th:text").equals("#{common.label.actions}"))
                .toList();
        assertThat(headers).isNotEmpty();
        for (Element header : headers) {
            assertThat(header.classNames()).contains("text-end", "text-nowrap", "ps-3");
        }
        if (template.equals("workflows/list.html")) {
            Document actions = Jsoup.parse(Files.readString(TEMPLATES.resolve("admin/signbooks/includes/actions.html")));
            assertThat(actions.select("div.dropdown").first().attr("th:if")).isEqualTo("${hasMenu}");
            assertThat(actions.select("div.d-flex").first().attr("th:unless")).isEqualTo("${hasMenu}");
            assertThat(actions.select("div.d-flex a")).hasSize(2);
            assertThat(actions.select("div.d-flex form")).hasSize(1);
        }
        if (template.equals("tags/list.html") || template.equals("users/list.html")) {
            assertThat(document.select("[data-bs-toggle=dropdown]")).isEmpty();
            assertThat(document.select(".d-flex.justify-content-end.gap-1")).isNotEmpty();
        }
        for (Element button : document.select("td .btn")) {
            boolean modalButton = button.parents().stream().anyMatch(parent -> parent.hasClass("modal"));
            Element icon = button.selectFirst("i.fi");
            if (!modalButton && icon != null) {
                assertThat(button.classNames()).contains("btn-sm", "es-btn-transparent");
                assertThat(icon.attr("aria-hidden")).isEqualTo("true");
                if (icon.hasClass("fi-rr-trash")) {
                    assertThat(button.hasClass("text-danger")).isTrue();
                }
                if (icon.hasClass("fi-rr-pencil")) {
                    assertThat(button.hasClass("text-dark")).isTrue();
                }
            }
        }
        for (Element menu : document.select("ul.dropdown-menu")) {
            assertThat(menu.select(":scope > li").size()).isGreaterThan(2);
            assertThat(menu.hasClass("dropdown-menu-end")).isTrue();
        }
    }

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static Playwright playwright;
    private static Browser browser;

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void closeBrowser() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void signatureEditorShowsQrCodeOnlyWithFinePointer(boolean touch) throws Exception {
        Document template = Jsoup.parse(Files.readString(TEMPLATES.resolve("fragments/signatures/editor.html")));
        Element drawingMethods = template.getElementById("es-id-sign-drawing-methods");
        String html = "<html><head><link rel='stylesheet' href='/bootstrap.css'>"
                + "<link rel='stylesheet' href='/css/app.css'></head><body>"
                + drawingMethods.outerHtml() + "</body></html>";
        try (Page page = browser.newPage(new Browser.NewPageOptions().setHasTouch(touch))) {
            page.route("http://layout.test/**", route -> serveResource(route, html));
            for (int width : List.of(320, 390, 1024, 1440)) {
                page.setViewportSize(width, 900);
                page.navigate("http://layout.test/");
                assertThat(page.evaluate("() => matchMedia('(pointer: coarse)').matches")).isEqualTo(touch);
                Locator qrCode = page.locator("#es-id-sign-request-mobile-sign-modal-qr");
                if (touch) {
                    PlaywrightAssertions.assertThat(qrCode).isHidden();
                } else {
                    PlaywrightAssertions.assertThat(qrCode).isVisible();
                }
                PlaywrightAssertions.assertThat(page.locator("#es-id-local-signature-editor")).isVisible();
                PlaywrightAssertions.assertThat(page.locator("#es-id-canvas")).isVisible();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"home", "settings", "signbooks"})
    void mobileNavbarCentersTheLogoAcrossPages(String section) throws Exception {
        Document template = Jsoup.parse(Files.readString(TEMPLATES.resolve("fragments/layout/nav.html")));
        Element navbar = template.getElementById("es-id-navbar");
        navbar.select("#es-id-navbar-toggle, :scope > img").remove();
        if (!section.equals("settings")) navbar.getElementById("es-settings-menu-toggle").remove();
        if (!section.equals("signbooks")) navbar.getElementById("es-id-navbar-circuit-toggle").remove();
        Element brand = navbar.selectFirst(".navbar-brand");
        brand.html("<span id='logo'>Esup Signature</span>");
        String html = "<html><head><link rel='stylesheet' href='/bootstrap.css'>"
                + "<link rel='stylesheet' href='/css/app.css'></head><body><header class='fixed-top'>"
                + navbar.outerHtml() + "</header></body></html>";
        try (Page page = browser.newPage()) {
            page.route("http://layout.test/**", route -> serveResource(route, html));
            for (int width : List.of(320, 390, 767, 991)) {
                page.setViewportSize(width, 900);
                page.navigate("http://layout.test/");
                com.microsoft.playwright.options.BoundingBox navBounds = page.locator("#es-id-navbar").boundingBox();
                com.microsoft.playwright.options.BoundingBox logoBounds = page.locator(".navbar-brand").boundingBox();
                assertThat(Math.abs(logoBounds.x + logoBounds.width / 2 - navBounds.width / 2)).isLessThan(1.0);
                com.microsoft.playwright.options.BoundingBox menuBounds = page.locator(".navbar-toggler").boundingBox();
                assertThat(menuBounds.x).isGreaterThan(logoBounds.x + logoBounds.width);
                if (section.equals("settings")) {
                    com.microsoft.playwright.options.BoundingBox sidebarBounds = page.locator("#es-settings-menu-toggle").boundingBox();
                    assertThat(sidebarBounds.x + sidebarBounds.width).isLessThan(logoBounds.x);
                }
                assertThat(page.evaluate("() => document.documentElement.scrollWidth <= innerWidth")).isEqualTo(true);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {390, 1600})
    void otpPrefixStaysOutsideTheSixDigitInput(int width) throws Exception {
        Document template = Jsoup.parse(Files.readString(TEMPLATES.resolve("otp/signin.html")));
        Element controls = template.getElementById("es-id-otp-confirm-controls");
        controls.getElementById("es-id-otp-prefix").text("000 -");
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setFallbackToSystemLocale(false);
        messages.setDefaultEncoding("UTF-8");
        controls.selectFirst(".es-auth-button-label").text(messages.getMessage("common.action.confirm", null, Locale.FRENCH));
        String html = "<html><head><link rel='stylesheet' href='/bootstrap.css'>"
                + "<link rel='stylesheet' href='/css/app.css'></head><body>"
                + "<div class='d-flex flex-column' style='max-width:640px;margin:auto;padding:16px'>" + controls.outerHtml() + "</div></body></html>";
        try (Page page = browser.newPage()) {
            page.setViewportSize(width, 900);
            page.route("http://layout.test/**", route -> serveResource(route, html));
            page.navigate("http://layout.test/");
            Locator prefix = page.locator("#es-id-otp-prefix");
            Locator input = page.locator("#es-id-otp-password");
            double initialInputX = input.boundingBox().x;
            double initialInputWidth = input.boundingBox().width;
            PlaywrightAssertions.assertThat(prefix).hasCSS("visibility", "hidden");
            prefix.evaluate("el => { el.textContent = '042 -'; el.classList.remove('invisible'); }");
            PlaywrightAssertions.assertThat(prefix).hasText("042 -");
            assertThat(input.boundingBox().x).isEqualTo(initialInputX);
            assertThat(input.boundingBox().width).isEqualTo(initialInputWidth);
            Locator confirm = page.locator("#es-id-otp-confirm");
            assertThat(Math.abs(confirm.boundingBox().height - input.boundingBox().height)).isLessThan(2.0);
            PlaywrightAssertions.assertThat(input).hasCSS("border-radius", "16px");
            PlaywrightAssertions.assertThat(confirm).hasCSS("border-radius", "16px");
            assertThat(page.locator("#es-id-otp-confirm-controls").evaluate("""
                    el => {
                        const group = el.getBoundingClientRect();
                        const parent = el.parentElement.getBoundingClientRect();
                        const prefix = document.getElementById('es-id-otp-prefix').getBoundingClientRect();
                        const input = document.getElementById('es-id-otp-password').getBoundingClientRect();
                        const button = document.getElementById('es-id-otp-confirm').getBoundingClientRect();
                        return Math.abs((group.left + group.right) / 2 - (parent.left + parent.right) / 2) < 2
                            && group.width <= parent.width
                            && group.width > parent.width * 0.9
                            && input.right < (parent.left + parent.right) / 2
                            && button.left > (parent.left + parent.right) / 2
                            && prefix.right < input.left && input.right < button.left
                            && Math.abs(prefix.top + prefix.height / 2 - input.top - input.height / 2) < 2
                            && Math.abs(button.top + button.height / 2 - input.top - input.height / 2) < 2;
                    }
                    """)).isEqualTo(true);
            PlaywrightAssertions.assertThat(input).hasValue("");
            assertThat(prefix.boundingBox().x + prefix.boundingBox().width).isLessThan(input.boundingBox().x);
            assertThat(input.boundingBox().width).isGreaterThan(70.0);
            assertThat(prefix.evaluate("el => getComputedStyle(el).fontSize"))
                    .isEqualTo(input.evaluate("el => getComputedStyle(el).fontSize"));
            assertThat(page.locator("#es-id-otp-confirm-controls").evaluate("el => el.scrollWidth <= el.clientWidth"))
                    .isEqualTo(true);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {390, 1600})
    void otpAuthenticationStartsAtTheTop(int width) throws Exception {
        Document template = Jsoup.parse(Files.readString(TEMPLATES.resolve("otp/signin.html")));
        Element portal = template.selectFirst("#es-id-otp-portal");
        portal.empty().appendElement("div").attr("id", "es-test-otp-content").text("OTP");
        String html = "<html><head><link rel='stylesheet' href='/bootstrap.css'>"
                + "<link rel='stylesheet' href='/css/style.css'></head><body>"
                + "<div style='display:flex;height:800px'>" + portal.outerHtml() + "</div></body></html>";
        try (Page page = browser.newPage()) {
            page.setViewportSize(width, 900);
            page.route("http://layout.test/**", route -> serveResource(route, html));
            page.navigate("http://layout.test/");
            Locator content = page.locator("#es-test-otp-content");
            assertThat(content.boundingBox().y - page.locator("#es-id-otp-portal").boundingBox().y)
                    .isBetween(15.0, 17.0);
            PlaywrightAssertions.assertThat(page.locator("#es-id-otp-portal")).hasCSS("align-items", "center");
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {390, 1600})
    void customPageAndInternalScrollbarsKeepTheFixedHeaderAligned(int width) {
        String html = """
            <!doctype html><html><head>
            <link rel="stylesheet" href="/vendor/overlayscrollbars/styles/overlayscrollbars.min.css">
            <link rel="stylesheet" href="/bootstrap.css"><link rel="stylesheet" href="/css/app.css">
            <script src="/vendor/overlayscrollbars/browser/overlayscrollbars.browser.es6.min.js"></script>
            <script type="module" src="/js/modules/bootstrap/ScrollbarsBootstrap.js"></script>
            </head><body class="es-home-page">
            <header id="es-id-header" class="fixed-top">ESUP-Signature</header>
            <main id="es-test-content" style="min-height:200vh">
                <div id="es-id-search-panel-scroll" class="overflow-y-auto" style="height:100px">
                    <div style="height:300px"></div>
                </div>
            </main></body></html>
            """;
        try (Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(width, 900))) {
            page.route("http://layout.test/**", route -> serveResource(route, html));
            page.navigate("http://layout.test/");
            PlaywrightAssertions.assertThat(page.locator("body > .os-scrollbar-vertical.es-scrollbar")).hasCSS("width", "6px");
            assertVerticalScrollbarWidth(page.locator("#es-id-search-panel-scroll"));
            page.evaluate("""
                () => {
                    window.scrollTo(0, 160);
                    document.getElementById('es-id-search-panel-scroll').scrollTop = 50;
                }
                """);
            page.waitForFunction("() => window.scrollY === 160 && document.getElementById('es-id-search-panel-scroll').scrollTop === 50");
            assertThat(page.evaluate("""
                () => {
                    const header = document.getElementById('es-id-header').getBoundingClientRect();
                    const content = document.getElementById('es-test-content').getBoundingClientRect();
                    return [header.top, header.left - content.left, header.right - content.right, window.innerWidth - header.right];
                }
                """)).isEqualTo(List.of(0, 0, 6, 0));

            page.evaluate("""
                document.getElementById('es-id-search-panel-scroll').outerHTML =
                    '<div id="es-test-admin-table" class="es-table-fix-head" style="height:100px"><div style="height:300px"></div></div>';
                """);
            assertVerticalScrollbarWidth(page.locator("#es-test-admin-table"));

            page.evaluate("document.body.style.overflow = 'hidden'");
            PlaywrightAssertions.assertThat(page.locator("html")).hasCSS("overflow-y", "hidden");
            page.evaluate("document.body.style.removeProperty('overflow')");
            PlaywrightAssertions.assertThat(page.locator("html")).hasCSS("overflow-y", "scroll");
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {390, 1600})
    void actionPanelScrollbarsStaySixPixelsWide(int width) {
        String html = """
            <!doctype html><html><head>
            <link rel="stylesheet" href="/vendor/overlayscrollbars/styles/overlayscrollbars.min.css">
            <link rel="stylesheet" href="/bootstrap.css"><link rel="stylesheet" href="/css/app.css">
            <script src="/vendor/overlayscrollbars/browser/overlayscrollbars.browser.es6.min.js"></script>
            <script type="module" src="/js/modules/bootstrap/ScrollbarsBootstrap.js"></script>
            </head><body>
            <div id="es-test-signature-actions" class="es-sign-buttons offcanvas-sm offcanvas-end show d-flex flex-column es-fixed-action-btns active" style="height:100px">
                <div class="d-flex flex-column flex-shrink-0">
                    <div style="height:300px"></div>
                </div>
            </div>
            <div id="es-test-signbooks-actions" class="es-sign-buttons d-flex flex-column es-fixed-action-btns active" style="height:100px">
                <ul class="list-unstyled flex-shrink-0"><li style="height:300px"></li></ul>
            </div>
            <div id="es-test-admin-actions" class="es-sign-buttons es-sign-buttons-expanded es-fixed-action-btns active" style="height:100px">
                <ul class="list-unstyled"><li style="height:300px"></li></ul>
            </div>
            </body></html>
            """;
        try (Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(width, 900))) {
            page.route("http://layout.test/**", route -> serveResource(route, html));
            page.navigate("http://layout.test/");
            assertVerticalScrollbarWidth(page.locator("#es-test-signature-actions"));
            assertVerticalScrollbarWidth(page.locator("#es-test-signbooks-actions"));
            assertVerticalScrollbarWidth(page.locator("#es-test-admin-actions"));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 390, 575, 576, 767, 768, 991, 992, 1199, 1200, 1201, 1399, 1400, 1401, 1600})
    void workspaceActionsFollowTheAvailableHeightAndFooterWrapping(int width) throws Exception {
        Element footer = Jsoup.parse(Files.readString(TEMPLATES.resolve("fragments/layout/footer.html")))
                .getElementById("es-id-footer").clone();
        footer.select(".es-footer-light-notices").remove();
        footer.select(".es-footer-light-identity").first().empty().appendElement("div")
                .attr("id", "es-test-footer-identity").attr("style", "height:60px;width:100%");
        footer.select(".es-footer-light-links").first().empty();
        Element actions = Jsoup.parse(Files.readString(TEMPLATES.resolve("user/signrequests/includes/show-sections.html")))
                .getElementById("es-id-sign-buttons").clone().empty();
        actions.appendElement("div").attr("id", "es-test-actions-content")
                .attr("style", "height:1200px;flex-shrink:0")
                .appendElement("button").attr("id", "es-test-last-action")
                .addClass("btn").attr("style", "margin-top:1150px;height:40px");
        String html = "<!doctype html><html><head>"
                + "<link rel='stylesheet' href='/bootstrap.css'><link rel='stylesheet' href='/css/app.css'>"
                + "<link rel='stylesheet' href='/vendor/overlayscrollbars/styles/overlayscrollbars.min.css'>"
                + "<script src='/vendor/overlayscrollbars/browser/overlayscrollbars.browser.es6.min.js'></script>"
                + "<script type='module' src='/js/modules/bootstrap/ScrollbarsBootstrap.js'></script>"
                + "<script src='/bootstrap.js'></script></head><body class='es-signrequest-page'>"
                + "<header class='fixed-top' style='height:var(--es-navbar-height)'></header><main>"
                + "<div id='es-id-content' class='es-page-layout es-layout-viewport es-main-content es-layout-signrequest d-flex'>"
                + "<div id='es-id-workspace' class='es-workspace d-flex flex-column'></div>"
                + actions.outerHtml() + "</div></main><div id='es-id-page-footer' class='flex-shrink-0'>"
                + footer.outerHtml() + "</div></body></html>";
        try (Page page = browser.newPage()) {
            page.route("http://layout.test/**", route -> serveResource(route, html));
            for (int height : List.of(480, 900)) {
                page.setViewportSize(width, height);
                page.navigate("http://layout.test/");
                page.waitForFunction("() => document.getElementById('es-id-sign-buttons').hasAttribute('data-overlayscrollbars')");
                if (width < 576) {
                    page.evaluate("bootstrap.Offcanvas.getOrCreateInstance(document.getElementById('es-id-sign-buttons')).show()");
                    PlaywrightAssertions.assertThat(page.locator("#es-id-sign-buttons")).hasClass(java.util.regex.Pattern.compile(".*\\bshow\\b.*"));
                }
                assertThat(page.locator("#es-id-sign-buttons").evaluate("""
                        element => {
                            const bounds = element.getBoundingClientRect();
                            const footer = document.querySelector('#es-id-footer footer');
                            let expectedBottom = innerHeight;
                            if (innerWidth >= 1200) expectedBottom = footer.getBoundingClientRect().top;
                            return Math.abs(bounds.bottom - expectedBottom) <= 1;
                        }
                        """)).as("actions bottom at %s x %s", width, height).isEqualTo(true);
                page.locator("#es-test-last-action").scrollIntoViewIfNeeded();
                assertThat(page.locator("#es-test-last-action").evaluate("""
                        element => {
                            const bounds = element.getBoundingClientRect();
                            const panel = document.getElementById('es-id-sign-buttons').getBoundingClientRect();
                            return bounds.top >= panel.top && bounds.bottom <= panel.bottom;
                        }
                        """)).as("last action accessible at %s x %s", width, height).isEqualTo(true);
                assertThat(page.evaluate("() => document.documentElement.scrollHeight <= innerHeight + 1"))
                        .as("no document overflow at %s x %s", width, height).isEqualTo(true);
                if (width >= 1200) {
                    double previousBottom = page.locator("#es-id-content").boundingBox().height;
                    page.locator("#es-test-footer-identity").evaluate("element => element.style.height = '100px'");
                    assertThat(page.locator("#es-id-content").boundingBox().height).isEqualTo(previousBottom - 40);
                    assertThat(page.locator("#es-id-sign-buttons").boundingBox().height).isEqualTo(
                            page.locator("#es-id-workspace").boundingBox().height);
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {390, 768, 1200})
    void administrativeFooterNoticesReserveTheirActualHeight(int width) throws Exception {
        Element footer = Jsoup.parse(Files.readString(TEMPLATES.resolve("fragments/layout/footer.html")))
                .getElementById("es-id-footer").clone();
        String html = "<!doctype html><html><head>"
                + "<link rel='stylesheet' href='/bootstrap.css'><link rel='stylesheet' href='/css/app.css'>"
                + "</head><body><main><div id='es-id-content' "
                + "class='es-page-layout es-layout-viewport es-main-content d-flex'>"
                + "<div id='es-id-main-panel' class='flex-grow-1'></div></div></main>"
                + "<div id='es-id-page-footer' class='flex-shrink-0'>" + footer.outerHtml() + "</div></body></html>";
        try (Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(width, 480))) {
            page.route("http://layout.test/**", route -> serveResource(route, html));
            page.navigate("http://layout.test/");
            PlaywrightAssertions.assertThat(page.locator("#es-id-alert-admin-footer-notices")).isVisible();
            assertThat(page.locator("#es-id-content").evaluate("""
                    element => {
                        const footer = document.querySelector('#es-id-footer footer').getBoundingClientRect();
                        const notice = document.getElementById('es-id-alert-admin-footer-notices').getBoundingClientRect();
                        return Math.abs(element.getBoundingClientRect().bottom - footer.top) <= 1
                            && Math.abs(footer.bottom - innerHeight) <= 1
                            && notice.height > 0 && notice.bottom <= footer.bottom;
                    }
                    """)).as("footer notices at %s", width).isEqualTo(true);
        }
    }

    private static void assertVerticalScrollbarWidth(Locator panel) {
        Locator scrollbar = panel.locator(":scope > .os-scrollbar-vertical.es-scrollbar");
        PlaywrightAssertions.assertThat(scrollbar).isVisible();
        PlaywrightAssertions.assertThat(scrollbar).hasCSS("width", "6px");
        PlaywrightAssertions.assertThat(scrollbar.locator(".os-scrollbar-track")).hasCSS("width", "6px");
    }

    @Test
    void fullPagesUseTheSharedShellOrAnExplicitAuthenticationException() throws Exception {
        try (Stream<Path> paths = Files.walk(TEMPLATES)) {
            for (Path path : paths.filter(file -> file.toString().endsWith(".html")).toList()) {
                Document template = readPageShell(path);
                Element content = template.selectFirst("main #es-id-content, main #es-id-otp-content");
                if (content == null) continue;
                if (content.hasClass("es-layout-auth")) {
                    assertThat(content.select(".es-main-content")).as(path.toString()).isEmpty();
                    continue;
                }
                assertThat(content.hasClass("es-page-layout")).as(path.toString()).isTrue();
                assertThat(content.hasClass("es-layout-viewport") ^ content.hasClass("es-layout-document"))
                        .as(path.toString()).isTrue();
                assertThat(content.hasClass("es-main-content")).as(path.toString()).isTrue();
                assertThat(template.select("#es-id-content")).as(path.toString()).hasSize(1);
                assertThat(content.select(".es-main-content")).as(path.toString()).hasSize(1);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin/certificats/list.html", "admin/users/list.html", "admin/configs/list.html", "admin/monitoring.html",
            "admin/forms/update.html", "admin/workflows/update.html", "admin/workflows/steps.html", "admin/workflows/targets.html",
            "admin/rgaa/update.html", "admin/rgaa/reference.html",
            "user/manage/list.html", "user/signbooks/list.html",
            "user/home/index.html", "user/validation/result.html", "public/control.html",
            "public/mobile-sign.html", "otp/completed.html", "user/signrequests/nexu-signature-process.html"})
    void navigationClearanceAndScrollingStayConsistentAcrossScreenSizes(String templateName) throws Exception {
        Document template = readPageShell(TEMPLATES.resolve(templateName));
        Element content = template.selectFirst("#es-id-content").clone();
        boolean documentLayout = content.hasClass("es-layout-document");
        Element originalPanel = content.children().stream().filter(element -> element.hasClass("flex-grow-1")).findFirst().orElse(null);
        boolean adminPanel = originalPanel != null && originalPanel.selectFirst(".es-main-content-admin") != null;
        Element panel;
        if (documentLayout) {
            panel = new Element("div");
        } else {
            panel = originalPanel.clone().empty();
            if (adminPanel) {
                panel.appendElement("div").addClass("flex-shrink-0").attr("style", "height:48px");
                panel = panel.appendChild(originalPanel.selectFirst(".es-main-content-admin").clone().empty())
                        .selectFirst(".es-main-content-admin");
            } else if (panel.hasClass("es-table-list-layout")) {
                panel = panel.appendElement("div").addClass("es-table-list-content m-2")
                        .appendElement("div").addClass("es-table-fix-head");
            }
        }
        panel.attr("id", "es-id-layout-test-panel").appendElement("div").attr("style", "height: 2000px; flex-shrink: 0");
        Element rootPanel = panel;
        while (rootPanel.parent() != null) rootPanel = rootPanel.parent();
        content.empty().appendChild(rootPanel);
        Element pageMain = new Element("main");
        if (templateName.equals("public/mobile-sign.html")) pageMain.attr("id", "es-id-mobile-sign-page");
        String breadcrumb = "<nav id='es-id-breadcrumb' class='es-breadcrumb-nav'></nav>";
        if (templateName.equals("user/home/index.html")) {
            Element wrapper = template.getElementById("es-id-home-wrapper").clone().empty();
            wrapper.appendElement("nav").attr("id", "es-id-breadcrumb")
                    .addClass("es-breadcrumb-nav d-flex").attr("style", "height:48px");
            wrapper.appendChild(content);
            pageMain.appendChild(wrapper);
            breadcrumb = "";
        } else {
            pageMain.appendChild(content);
        }
        String bodyClasses = template.body().className();
        String mobileStyles = templateName.equals("public/mobile-sign.html")
                ? "<link rel='stylesheet' href='/css/mobile-sign.css'>" : "";
        String html = "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<link rel='stylesheet' href='/bootstrap.css'><link rel='stylesheet' href='/css/app.css'>"
                + mobileStyles + "</head><body class='" + bodyClasses + "'>"
                + "<header class='fixed-top' style='height:var(--es-navbar-height)'></header>"
                + breadcrumb
                + pageMain.outerHtml() + "</body></html>";
        try (Page page = browser.newPage()) {
            page.route("http://layout.test/**", route -> serveResource(route, html));
            for (int width : List.of(1600, 1280, 1200, 1024, 992, 768, 640, 390, 320)) {
                page.setViewportSize(width, 900);
                page.navigate("http://layout.test/");
                double expectedTop = 51;
                if (width >= 1200 || content.hasClass("es-layout-mobile-breadcrumb")) {
                    expectedTop = 99;
                }
                if (templateName.equals("user/home/index.html")) {
                    expectedTop = 99;
                }
                if (content.hasClass("es-layout-header-only")) expectedTop = 51;
                if (templateName.equals("public/mobile-sign.html")) expectedTop = 54;
                if (adminPanel) expectedTop += 48;
                double panelTop = page.locator("#es-id-layout-test-panel").boundingBox().y;
                assertThat(panelTop).as(templateName + " at " + width).isBetween(expectedTop, expectedTop + 16);
                assertThat((Boolean) page.evaluate("() => document.documentElement.scrollWidth <= innerWidth"))
                        .as(templateName + " horizontal overflow at " + width).isTrue();
                if (templateName.equals("admin/configs/list.html")) {
                    assertThat(page.evaluate("() => getComputedStyle(document.body).overflowY")).isEqualTo("hidden");
                    assertThat(page.evaluate("() => getComputedStyle(document.body).marginBottom")).isEqualTo("0px");
                }
                if (documentLayout) {
                    assertThat((Boolean) page.evaluate("() => document.documentElement.scrollHeight > innerHeight"))
                            .as(templateName + " document scrolling at " + width).isTrue();
                } else {
                    assertThat((Boolean) page.locator("#es-id-layout-test-panel").evaluate(
                            "element => element.scrollHeight > element.clientHeight && getComputedStyle(element).overflowY === 'auto'"))
                            .as(templateName + " internal scrolling at " + width).isTrue();
                    assertThat((Boolean) page.evaluate("() => document.documentElement.scrollHeight <= innerHeight + 1"))
                            .as(templateName + " unexpected document scrolling at " + width).isTrue();
                    if (adminPanel) {
                        assertThat((Boolean) page.locator("#es-id-layout-test-panel").evaluate("""
                                element => {
                                    element.scrollTop = element.scrollHeight;
                                    const style = getComputedStyle(element);
                                    const bottom = element.getBoundingClientRect().top + element.clientHeight;
                                    const lastBlockBottom = element.lastElementChild.getBoundingClientRect().bottom;
                                    return style.overscrollBehaviorY === 'none' && element.scrollTop > 0
                                        && Math.abs(bottom - lastBlockBottom - parseFloat(style.paddingBottom)) <= 1;
                                }
                                """)).as(templateName + " end of content at " + width).isTrue();
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"forms", "workflows"})
    void editorTabsAndContentUseTheSameSpacingAtDifferentScreenSizes(String editor) throws Exception {
        List<String> views = List.of("update", "targets", "steps");
        List<String> labels = List.of("Paramètres", "Destinations", "Étapes");
        if (editor.equals("forms")) {
            views = List.of("update", "fields", "signs");
            labels = List.of("Paramètres", "Configuration des champs", "Configuration des signatures");
        }
        for (String tab : views) {
            Path path = TEMPLATES.resolve("admin/" + editor + "/" + tab + ".html");
            Document source = Jsoup.parse(Files.readString(path));
            Document shell = readPageShell(path);
            Element originalPanel = source.selectFirst("[layout:fragment=content-panel]");
            Element panel = shell.selectFirst("#es-id-content > .flex-grow-1").html(originalPanel.html());
            for (Element link : panel.select(".nav-tabs .nav-link")) {
                link.selectFirst("span").text(labels.get(link.parent().elementSiblingIndex()));
            }
            String scrollAreaSelector = ".es-main-content-admin";
            if (tab.equals("fields")) {
                panel.getElementById("es-id-alert-form-fields-workflow-required").remove();
                scrollAreaSelector = "#es-id-form-fields-container";
            }
            if (tab.equals("signs")) {
                scrollAreaSelector = "#es-id-workspace-pdf";
                panel.select(".alert[th:if]").remove();
                for (String fragment : List.of("tools", "workspace")) {
                    Element include = panel.selectFirst("[th:replace*=includes/" + fragment + "]");
                    Document fragmentSource = Jsoup.parse(Files.readString(
                            TEMPLATES.resolve("admin/forms/includes/" + fragment + ".html")));
                    include.replaceWith(fragmentSource.selectFirst("[th:fragment=" + fragment + "]"));
                }
                Document steps = Jsoup.parse(Files.readString(TEMPLATES.resolve("admin/workflows/cards/stepscard-light.html")));
                Element stepsContent = steps.getElementById("stepscard");
                stepsContent.empty().appendElement("div").attr("style", "height: 1600px");
                panel.getElementById("es-id-admin-form-signs-steps").appendChild(stepsContent);
            }
            Element scrollArea = panel.selectFirst(scrollAreaSelector);
            scrollArea.empty().appendElement("div").attr("style", "height: 1600px; flex-shrink: 0");
            String html = """
                    <!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>
                    <link rel='stylesheet' href='/bootstrap.css'><link rel='stylesheet' href='/css/app.css'>
                    </head><body class='%s'>%s</body></html>
                    """.formatted(shell.body().className(), shell.selectFirst("main").outerHtml());
            try (Page page = browser.newPage()) {
                page.route("http://layout.test/**", route -> serveResource(route, html));
                for (int width : List.of(1440, 1024, 390)) {
                    page.setViewportSize(width, 760);
                    page.navigate("http://layout.test/");
                    Locator tabs = page.locator(".nav-tabs");
                    assertThat(tabs.locator("[aria-current=page]").count()).isEqualTo(1);
                    assertThat(tabs.evaluate("""
                            element => {
                                const tabs = element.getBoundingClientRect();
                                const editor = document.getElementById('es-id-content');
                                const content = editor.getBoundingClientRect();
                                const nextBlock = element.nextElementSibling.getBoundingClientRect();
                                const links = Array.from(element.querySelectorAll('.nav-link'), link => link.getBoundingClientRect());
                                const firstLinkTop = Math.min(...links.map(link => link.top));
                                const lastLinkBottom = Math.max(...links.map(link => link.bottom));
                                const spacing = parseFloat(getComputedStyle(document.documentElement).fontSize) / 2;
                                return Math.abs(tabs.left - content.left - spacing) <= 1
                                    && Math.abs(content.right - tabs.right - spacing) <= 1
                                    && Math.abs(firstLinkTop - content.top - parseFloat(getComputedStyle(editor).paddingTop) - spacing) <= 1
                                    && Math.abs(nextBlock.top - lastLinkBottom - spacing) <= 1;
                            }
                            """)).as("editor spacing for %s at %s", tab, width).isEqualTo(true);
                    assertThat(page.locator("#" + scrollArea.id()).evaluate("""
                            element => {
                                element.scrollTop = element.scrollHeight;
                                const viewport = document.getElementById('es-id-content').getBoundingClientRect();
                                return element.scrollTop > 0
                                    && element.getBoundingClientRect().bottom < viewport.bottom
                                    && document.scrollingElement.scrollTop === 0;
                            }
                            """)).as("internal scrolling for %s at %s", tab, width).isEqualTo(true);
                    if (tab.equals("signs")) {
                        assertThat(page.locator("#es-id-admin-form-signs-workspace-row").evaluate("""
                                element => {
                                    const [steps, pdf] = [...element.children].map(child => child.getBoundingClientRect());
                                    const stepsList = document.getElementById('stepscard');
                                    stepsList.scrollTop = stepsList.scrollHeight;
                                    return stepsList.scrollTop > 0 && pdf.width > 0 && pdf.height > 0
                                        && ((innerWidth < 768 && steps.bottom < pdf.top)
                                            || (innerWidth >= 768 && steps.right < pdf.left));
                                }
                                """)).as("signature workspace at %s", width).isEqualTo(true);
                    }
                }
            }
        }
    }

    @Test
    void instanceStatusRendersFlywayHistoryAndDistinguishesUnavailableStates() throws Exception {
        Document source = Jsoup.parse(Files.readString(TEMPLATES.resolve("admin/monitoring.html")));
        Element status = source.getElementById("es-id-instance-status-content");
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        Context context = new Context(Locale.FRENCH);
        context.setVariable("versionApp", "test");
        context.setVariable("resourceVersion", PlaywrightTestSupport.resourceVersion());
        context.setVariable("globalProperties", Map.of("newVersion", "2.1.0"));
        context.setVariable("memory", Map.of("heapUsed", 1048576L, "heapCommitted", 2097152L,
                "heapMax", 4194304L, "nonHeapUsed", 1048576L));
        context.setVariable("heapPercent", 25);
        context.setVariable("databaseDisk", Map.of("free", 1073741824L, "total", 2147483648L, "path", "/postgres"));
        context.setVariable("disk", Map.of("free", 1073741824L, "total", 2147483648L, "path", "/data"));
        context.setVariable("threads", Map.of("threadCount", 5, "threadPeak", 8, "daemonCount", 3));
        context.setVariable("threadStates", Map.of(Thread.State.RUNNABLE, 5));
        context.setVariable("databaseStatus", "up");
        context.setVariable("pool", Map.of("active", 1, "idle", 2, "waiting", 0, "total", 3, "max", 5));
        context.setVariable("healthEndpointAvailable", true);
        context.setVariable("integrations", Map.of("ldap", "up", "smsu", "outOfService", "sympa", "down",
                "smb", "notConfigured", "vfs", "notConfigured", "cmis", "notConfigured"));
        context.setVariable("flywayStatus", new FlywayStatusDto(true, false, "12", 2, null,
                List.of(new FlywayStatusDto.Migration("12", "Schéma initial", "SQL", "Success", "20/11/2026", 21))));
        Document rendered = Jsoup.parse(ContentLayoutTestSupport.render(status.outerHtml(), context, Map.of(), messages));
        assertThat(rendered.select("#es-id-instance-latest-version dd").text()).isEqualTo("2.1.0");
        for (String latestVersion : List.of("", "   ")) {
            context.setVariable("globalProperties", Map.of("newVersion", latestVersion));
            Document withoutVersion = Jsoup.parse(ContentLayoutTestSupport.render(status.outerHtml(), context, Map.of(), messages));
            assertThat(withoutVersion.select("#es-id-instance-latest-version")).isEmpty();
        }
        context.setVariable("globalProperties", null);
        Document withoutVersion = Jsoup.parse(ContentLayoutTestSupport.render(status.outerHtml(), context, Map.of(), messages));
        assertThat(withoutVersion.select("#es-id-instance-latest-version")).isEmpty();
        assertThat(rendered.select("#es-monitoring-heap").attr("aria-valuenow")).isEqualTo("25");
        assertThat(rendered.select("#es-monitoring-heapUsed dd").text()).isEqualTo("1,0 Mio");
        assertThat(rendered.select("#es-monitoring-disk-free dd").text()).isEqualTo("1,0 Gio");
        assertThat(rendered.select("#es-monitoring-disk-total dd").text()).isEqualTo("2,0 Gio");
        assertThat(rendered.select("#es-monitoring-disk-path dd").text()).isEqualTo("/data");
        assertThat(rendered.select("#es-monitoring-integration-diskSpace")).isEmpty();
        assertThat(rendered.select("#es-monitoring-pool-active dd").text()).isEqualTo("1");
        assertThat(rendered.select("#es-monitoring-integration-ldap dd").text()).isEqualTo(translatedMessage("monitoring.status.up"));
        assertThat(rendered.select("#es-monitoring-integration-smsu dd").text()).isEqualTo(translatedMessage("monitoring.status.outOfService"));
        assertThat(rendered.select("#es-monitoring-integration-sympa dd").text()).isEqualTo(translatedMessage("monitoring.status.down"));
        assertThat(rendered.select("#es-monitoring-integration-smb dd").text()).isEqualTo(translatedMessage("monitoring.status.notConfigured"));
        assertThat(rendered.select("#es-monitoring-integrations").text()).doesNotContain("spring-boot-starter-actuator");
        assertThat(rendered.select("#es-id-instance-flyway-pending dd").text()).isEqualTo("2");
        assertThat(rendered.select("#es-id-instance-flyway details:not([open]) > #es-id-instance-migrations")).hasSize(1);
        assertThat(rendered.select("#es-id-instance-migrations tbody td").eachText()).containsExactly(
                "12", "Schéma initial", "SQL", "Success", "20/11/2026", "21 ms");
        assertThat(rendered.text()).doesNotContain("??");
        String flywayCard = rendered.selectFirst("#es-id-instance-flyway").outerHtml();
        assertThat(rendered.select("#es-monitoring-database-disk-free dd").text()).isEqualTo("1,0 Gio");
        assertThat(rendered.select("#es-monitoring-database-disk-total dd").text()).isEqualTo("2,0 Gio");
        assertThat(rendered.select("#es-monitoring-database-disk-path dd").text()).isEqualTo("/postgres");
        context.removeVariable("databaseDisk");
        context.removeVariable("disk");
        context.removeVariable("databaseStatus");
        context.removeVariable("pool");
        context.setVariable("healthEndpointAvailable", false);
        context.setVariable("integrations", Map.of("ldap", "unknown", "smsu", "notConfigured",
                "sympa", "notConfigured", "smb", "notConfigured", "vfs", "notConfigured", "cmis", "notConfigured"));
        context.setVariable("flywayStatus", new FlywayStatusDto(false, false, null, 0, null, List.of()));
        rendered = Jsoup.parse(ContentLayoutTestSupport.render(status.outerHtml(), context, Map.of(), messages));
        assertThat(rendered.select("#es-id-instance-migrations")).isEmpty();
        assertThat(rendered.select("#es-monitoring-disk").text()).contains(translatedMessage("monitoring.disk.unavailable"));
        assertThat(rendered.select("#es-monitoring-disk-free")).isEmpty();
        assertThat(rendered.select("#es-monitoring-database-disk")).isEmpty();
        assertThat(rendered.select("#es-monitoring-database-disk-free")).isEmpty();
        assertThat(rendered.text()).contains("Flyway est désactivé");
        assertThat(rendered.select("#es-monitoring-database").text()).contains("management.health.db.enabled", "HikariCP");
        assertThat(rendered.select("#es-monitoring-integrations").text()).contains(
                "spring-boot-starter-actuator");
        assertThat(rendered.select("#es-monitoring-integrations dt").eachText())
                .containsExactlyInAnyOrder("LDAP", "SMSU", "Sympa", "SMB", "VFS", "CMIS");
        assertThat(rendered.select("#es-monitoring-integration-ldap dd").text()).isEqualTo(translatedMessage("monitoring.status.unknown"));
        assertThat(rendered.select("#es-id-instance-flyway").text()).contains("spring.flyway.enabled");

        String html = "<!doctype html><html><head><link rel='stylesheet' href='/bootstrap.css'>"
                + "<link rel='stylesheet' href='/css/app.css'>"
                + "<script src='/vendor/sortablejs/Sortable.min.js'></script>"
                + "<script type='module' src='/js/modules/bootstrap/AdminCardOrder.js'></script>"
                + "</head><body>" + rendered.body().html() + "</body></html>";
        try (Page page = browser.newPage()) {
            page.route("http://layout.test/**", route -> serveResource(route, html));
            page.setViewportSize(1280, 900);
            page.navigate("http://layout.test/");
            assertThat(page.locator("#es-monitoring-grid > section").evaluateAll(
                    "cards => new Set(cards.map(card => card.offsetLeft)).size")).isEqualTo(2);
            assertThat(page.locator("#es-monitoring-grid > section").evaluateAll(
                    "cards => cards.every(card => card.getClientRects().length === 1)")).isEqualTo(true);
            page.locator("#es-id-instance-environment").evaluate("card => card.style.minHeight = '700px'");
            page.waitForFunction("""
                    () => {
                        const [first, second, third] = [...document.getElementById('es-monitoring-grid').children]
                            .map(card => card.getBoundingClientRect());
                        return third.x === second.x && third.top > second.bottom && third.top < first.bottom;
                    }
                    """);
            page.locator("#es-id-instance-environment").evaluate("card => card.style.removeProperty('min-height')");
            page.setViewportSize(390, 900);
            assertThat(page.locator("#es-monitoring-grid > section").evaluateAll(
                    "cards => new Set(cards.map(card => card.offsetLeft)).size")).isEqualTo(1);
            Locator monitoringCards = page.locator("#es-monitoring-grid > section");
            Locator environmentHandle = page.locator("#es-id-instance-environment .es-card-drag-handle");
            assertThat(environmentHandle.evaluate("button => button.getBoundingClientRect().left > "
                    + "button.closest('section').querySelector('h2').getBoundingClientRect().right")).isEqualTo(true);
            environmentHandle.press("ArrowDown");
            PlaywrightAssertions.assertThat(monitoringCards.first()).hasAttribute("id", "es-monitoring-jvm");
            PlaywrightAssertions.assertThat(environmentHandle).isFocused();
            page.setViewportSize(1280, 900);
            page.locator("#es-id-instance-environment .es-card-resize").click();
            page.reload();
            PlaywrightAssertions.assertThat(monitoringCards.first()).hasAttribute("id", "es-monitoring-jvm");
            PlaywrightAssertions.assertThat(monitoringCards.nth(1)).hasAttribute("id", "es-id-instance-environment");
            PlaywrightAssertions.assertThat(monitoringCards.nth(1)).hasAttribute("data-card-wide", "");
            assertThat(monitoringCards.nth(1).boundingBox().width)
                    .isEqualTo(page.locator("#es-monitoring-grid").boundingBox().width);
            page.setContent(flywayCard);
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-instance-migrations")).not().isVisible();
            page.locator("#es-id-instance-flyway details > summary").click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-instance-migrations")).isVisible();
            page.locator("#es-id-instance-flyway details > summary").click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-instance-migrations")).not().isVisible();
        }
        context.setVariable("flywayStatus", new FlywayStatusDto(true, false, null, 0, "Internal diagnostics", List.of()));
        rendered = Jsoup.parse(ContentLayoutTestSupport.render(status.outerHtml(), context, Map.of(), messages));
        assertThat(rendered.select("[role=alert]").text()).isEqualTo(translatedMessage("adminConfig.flywayUnavailable"));
        assertThat(rendered.text()).doesNotContain("Internal diagnostics");
    }

    @Test
    void configShortcutsOnlyScrollTheSettingsPanel() throws Exception {
        Path path = TEMPLATES.resolve("admin/configs/list.html");
        Document source = Jsoup.parse(Files.readString(path));
        Document shell = readPageShell(path);
        Element settings = shell.getElementById("es-id-alert-admin-configuration");
        Element layout = source.getElementById("es-id-config-layout").clone();
        List<String> themes = List.of("interface", "security", "signature", "misc");
        assertThat(layout.select("#es-id-config-sections > section")).hasSize(themes.size());
        assertThat(layout.select("#es-id-config-shortcuts details")).hasSize(themes.size());
        for (String theme : themes) {
            Element shortcutGroup = layout.getElementById("es-id-config-shortcuts-" + theme);
            Element settingsGroup = layout.getElementById("es-id-config-theme-" + theme);
            List<String> links = shortcutGroup.select("a").stream()
                    .map(link -> link.attr("th:href"))
                    .map(href -> href.substring(href.indexOf('#') + 1, href.length() - 1)).toList();
            assertThat(links).containsExactlyElementsOf(settingsGroup.select("> section").eachAttr("id"));
        }
        layout.select("#es-id-config-shortcuts a").forEach(link -> {
            String expression = link.attr("th:href");
            link.attr("href", expression.substring(2, expression.length() - 1)).text("Section");
        });
        layout.select("#es-id-config-sections > section > section").forEach(section -> {
            section.empty().text("Réglages");
            section.attr("style", "height: 260px");
        });
        settings.appendChild(layout);
        String html = "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<link rel='stylesheet' href='/bootstrap.css'><link rel='stylesheet' href='/css/app.css'>"
                + "<base href='/'></head><body class='" + shell.body().className() + "'>"
                + shell.selectFirst("main").outerHtml()
                + "<footer class='es-footer flex-shrink-0' style='height:52px'></footer></body></html>";
        try (Page page = browser.newPage()) {
            page.route("http://layout.test/**", route -> {
                if (java.net.URI.create(route.request().url()).getPath().equals("/admin/configs")) {
                    Document document = Jsoup.parse(html);
                    document.body().attr("id", "es-id-page").addClass("d-flex flex-column");
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(document.outerHtml()));
                } else {
                    serveResource(route, html);
                }
            });
            for (int width : List.of(1440, 1024, 390)) {
                page.setViewportSize(width, 760);
                for (String id : List.of("es-id-config-trashKeepDelay", "es-id-config-documentsHistoryDelay")) {
                    page.navigate("http://layout.test/admin/configs");
                    Locator shortcuts = page.locator("#es-id-config-shortcuts-misc");
                    shortcuts.locator("summary").press("Enter");
                    assertThat(shortcuts.getAttribute("open")).isNotNull();
                    assertThat(page.locator("#es-id-config-shortcuts-interface").getAttribute("open")).isNull();
                    assertThat((Boolean) page.locator("#es-id-config-sidebar").evaluate("""
                            sidebar => {
                                const style = getComputedStyle(sidebar);
                                const layout = sidebar.parentElement.getBoundingClientRect();
                                const sections = document.getElementById('es-id-config-sections').getBoundingClientRect();
                                const settingsStyle = getComputedStyle(document.getElementById('es-id-alert-admin-configuration'));
                                return style.overflowY === 'auto' && style.scrollbarGutter === 'auto'
                                    && style.scrollbarColor === settingsStyle.scrollbarColor
                                    && Math.abs(sections.right - layout.right) <= 1
                                    && (innerWidth >= 1200 || Math.abs(sections.left - layout.left) <= 1);
                            }
                            """)).as("sidebar scrollbar and settings alignment at " + width).isTrue();
                    shortcuts.locator("a[href$='#" + id + "']").press("Enter");
                    assertThat((Boolean) page.locator("#" + id).evaluate("""
                            section => {
                                const settings = document.getElementById('es-id-alert-admin-configuration');
                                const bounds = settings.getBoundingClientRect();
                                const target = section.getBoundingClientRect();
                                const last = document.getElementById('es-id-config-documentsHistoryDelay')
                                    .getBoundingClientRect();
                                return section === document.activeElement && settings.scrollTop > 0
                                    && target.top >= bounds.top - 1 && target.bottom <= bounds.bottom + 1
                                    && last.bottom >= bounds.bottom - 17
                                    && document.scrollingElement.scrollTop === 0
                                    && document.getElementById('es-id-content').scrollTop === 0
                                    && document.getElementById('es-id-main-panel').scrollTop === 0;
                            }
                            """)).as(id + " at " + width).isTrue();
                }
            }
        }
    }

    @Test
    void signBookRowsScrollInsideTheTableAtDifferentPageSizes() throws Exception {
        Path path = TEMPLATES.resolve("user/signbooks/list.html");
        Document template = readPageShell(path);
        Document source = Jsoup.parse(Files.readString(path));
        Element scrollArea = source.selectFirst("#es-id-list-sign-request-table");
        Element table = scrollArea.selectFirst("table").empty();
        table.appendElement("thead").appendElement("tr").appendElement("th").text("Dossiers");
        table.appendElement("tbody");
        table.appendElement("tfoot").attr("hidden", "").appendElement("tr").appendElement("td")
                .appendElement("button").text("Continuer le défilement");
        Element pagination = source.selectFirst("#es-id-signbooks-pagination").empty();
        pagination.appendElement("button").text("Page suivante");
        template.selectFirst("#es-id-main-panel").appendChild(scrollArea).appendChild(pagination);
        String html = "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<link rel='stylesheet' href='/bootstrap.css'><link rel='stylesheet' href='/css/app.css'>"
                + "</head><body class='signbooks-list-page'><header class='fixed-top' style='height:var(--es-navbar-height)'></header>"
                + template.selectFirst("main").outerHtml()
                + "<footer class='es-footer flex-shrink-0' style='height:52px'></footer></body></html>";
        try (Page page = browser.newPage()) {
            page.route("http://layout.test/**", route -> serveResource(route, html));
            for (int width : List.of(1600, 1024, 390)) {
                page.setViewportSize(width, 700);
                page.navigate("http://layout.test/");
                for (int rows : List.of(0, 10, 1000)) {
                    page.evaluate("""
                            count => {
                                const table = document.getElementById('es-id-list-sign-request-table');
                                table.querySelector('tbody').innerHTML = '<tr><td>Dossier</td></tr>'.repeat(count);
                                table.scrollTop = 0;
                            }
                            """, rows);
                    assertThat((Boolean) page.evaluate("""
                            () => {
                                const documentHeight = document.scrollingElement.scrollHeight;
                                const table = document.getElementById('es-id-list-sign-request-table');
                                const footer = document.querySelector('footer');
                                const bottom = footer.getClientRects().length ? footer.getBoundingClientRect().top : innerHeight;
                                const controls = document.getElementById('es-id-signbooks-pagination').getBoundingClientRect();
                                return documentHeight <= innerHeight + 1
                                    && table.getBoundingClientRect().bottom <= controls.top + 1
                                    && controls.bottom <= bottom + 1;
                            }
                            """)).as("document boundary at width %s with %s rows", width, rows).isTrue();
                }
                assertThat((Boolean) page.locator("#es-id-list-sign-request-table").evaluate("""
                        element => {
                            element.scrollTop = element.scrollHeight;
                            const bounds = element.getBoundingClientRect();
                            const header = element.querySelector('thead th').getBoundingClientRect();
                            return element.scrollTop > 0 && Math.abs(header.top - bounds.top) <= 2;
                        }
                        """)).as("table scrolls with its header pinned at width %s", width).isTrue();
                assertThat((Boolean) page.locator("#es-id-list-sign-request-table").evaluate("""
                        element => {
                            document.getElementById('es-id-signbooks-pagination').hidden = true;
                            element.querySelector('tfoot').hidden = false;
                            element.scrollTop = element.scrollHeight;
                            const action = element.querySelector('tfoot button').getBoundingClientRect();
                            return action.height > 0 && action.bottom <= element.getBoundingClientRect().bottom
                                && document.scrollingElement.scrollHeight <= innerHeight + 1;
                        }
                        """)).as("infinite-scroll button remains reachable at width %s", width).isTrue();
            }
        }
    }

    @Test
    void rgaaTableIsTheOnlyScrollableContentArea() throws Exception {
        Path path = TEMPLATES.resolve("admin/rgaa/update.html");
        Document source = Jsoup.parse(Files.readString(path));
        Element panel = source.selectFirst("#es-rgaa-admin-panel").clone();
        panel.select("#es-rgaa-admin-error, #es-rgaa-admin-saved, #es-rgaa-cell-modal").remove();
        for (Element text : panel.select("[th:text]")) text.text("Évaluation RGAA");
        for (Element block : panel.getElementsByTag("th:block")) block.unwrap();
        panel.select("#es-rgaa-theme").first().html("<option>Images</option>");
        Element grid = Jsoup.parse(Files.readString(TEMPLATES.resolve("admin/rgaa/matrix.html")))
                .selectFirst("#es-rgaa-matrix").clone();
        Element table = grid.selectFirst("table").empty();
        Element head = table.appendElement("thead").addClass("sticky-top").appendElement("tr");
        for (int column = 0; column < 20; column++) head.appendElement("th").text("Critère " + column);
        Element rows = table.appendElement("tbody");
        for (int row = 0; row < 80; row++) {
            Element line = rows.appendElement("tr");
            for (int column = 0; column < 20; column++) line.appendElement("td").text("À vérifier");
        }
        panel.selectFirst("#es-rgaa-matrix-container").empty().appendChild(grid);
        Document shell = readPageShell(path);
        Element content = shell.selectFirst("#es-id-content").clone();
        content.empty().appendChild(panel);
        String html = "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<link rel='stylesheet' href='/bootstrap.css'><link rel='stylesheet' href='/css/app.css'>"
                + "</head><body class='" + source.body().className() + "'>" + source.selectFirst("#es-id-breadcrumb").outerHtml()
                + content.outerHtml() + "</body></html>";
        try (Page page = browser.newPage()) {
            page.route("http://layout.test/**", route -> serveResource(route, html));
            for (int width : List.of(1600, 1024, 390, 320)) {
                page.setViewportSize(width, 900);
                page.navigate("http://layout.test/");
                assertThat(page.locator("#es-id-breadcrumb").evaluate("element => getComputedStyle(element).backgroundColor"))
                        .isEqualTo("rgb(255, 255, 255)");
                assertThat(page.locator("#es-id-breadcrumb a").first().evaluate("element => getComputedStyle(element).textDecorationLine"))
                        .isEqualTo("none");
                for (boolean expanded : List.of(false, true)) {
                    page.locator("#es-rgaa-admin-details").evaluate("(element, expanded) => element.open = expanded", expanded);
                    assertThat((Boolean) page.locator("#es-rgaa-matrix").evaluate(
                            "element => element.clientHeight > 0 && element.scrollHeight > element.clientHeight && getComputedStyle(element).overflowY === 'auto'"))
                            .as("table scrolling at " + width + ", expanded=" + expanded).isTrue();
                    assertThat((Boolean) page.locator("#es-rgaa-admin-panel").evaluate(
                            "element => element.scrollHeight <= element.clientHeight + 1"))
                            .as("no second panel scrollbar at " + width).isTrue();
                    assertThat((Boolean) page.evaluate("() => document.documentElement.scrollHeight <= innerHeight + 1"))
                            .as("no document scrollbar at " + width).isTrue();
                }
            }
        }
    }

    @Test
    void sessionFiltersSubmitTogetherWithoutJavascript() throws Exception {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        MockServletContext servlet = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servlet, "GET", "/admin/currentsessions");
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servlet)
                .buildExchange(request, new MockHttpServletResponse()), Locale.FRENCH);
        org.esupportail.esupsignature.dto.page.admin.HttpSessionViewDto session =
                new org.esupportail.esupsignature.dto.page.admin.HttpSessionViewDto();
        session.setSessionId("anonymous-session");
        session.setCreatedDate(new java.util.Date(0));
        session.setLastRequest(new java.util.Date(0));
        session.setExpiresAt(new java.util.Date(1800000));
        context.setVariables(Map.ofEntries(
                Map.entry("httpSessions", List.of(session)), Map.entry("httpSessionsAlive", List.of()),
                Map.entry("totalCount", 1), Map.entry("identifiedCount", 0), Map.entry("anonymousCount", 1),
                Map.entry("userCount", 0), Map.entry("singleAccessCount", 1),
                Map.entry("snapshotDate", new java.util.Date()), Map.entry("type", "all"), Map.entry("activity", "all")));
        String html = engine.process("admin/currentsessions", java.util.Set.of("[layout:fragment='content-panel']"), context);
        try (Page page = browser.newPage()) {
            page.route("http://layout.test/**", route -> route.fulfill(
                    new Route.FulfillOptions().setContentType("text/html").setBody(html)));
            page.navigate("http://layout.test/");
            assertThat(page.locator("#es-sessions-table-body tr").count()).isEqualTo(1);
            assertThat(page.locator("#es-sessions-table-body tr").getAttribute("class")).doesNotContain("d-none");
            assertThat(page.locator("#es-sessions-table-body tr td").nth(7).textContent()).contains("1970");
            page.locator("#es-sessions-type").selectOption("anonymous");
            page.locator("#es-sessions-activity").selectOption("single");
            page.locator("#es-sessions-filters button").click();
            page.waitForURL("**/admin/currentsessions?type=anonymous&activity=single");
            assertThat(page.url()).endsWith("/admin/currentsessions?type=anonymous&activity=single");
        }
    }

    @Test
    void mouseWheelOverAnAdminTableScrollsItsParentPanel() throws Exception {
        Element tableContainer = Jsoup.parse(Files.readString(TEMPLATES.resolve("admin/currentsessions.html")))
                .selectFirst("#es-sessions-table-container").clone();
        tableContainer.selectFirst("table").empty().appendElement("tbody")
                .appendElement("tr").appendElement("td").text("Session");
        String html = """
                <!doctype html><meta charset="utf-8">
                <link rel="stylesheet" href="/bootstrap.css"><link rel="stylesheet" href="/css/app.css">
                <div id="es-admin-scroll-panel" class="overflow-auto" style="height: 200px">
                """ + tableContainer.outerHtml() + """
                    <div style="height: 500px"></div>
                </div>
                """;
        try (Page page = browser.newPage()) {
            page.route("http://layout.test/**", route -> serveResource(route, html));
            page.navigate("http://layout.test/");
            page.locator("#es-sessions-table-container td").hover();
            page.mouse().wheel(0, 120);
            page.waitForFunction("() => document.getElementById('es-admin-scroll-panel').scrollTop > 0");
        }
    }

    @Test
    void adminLogsKeepColumnFiltersWhenSortingAndPaging() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new SpringDataDialect());

        MockServletContext servlet = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servlet, "GET", "/admin/logs");
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servlet)
                .buildExchange(request, new MockHttpServletResponse()), Locale.FRENCH);
        String subject = "R&D + 50% #1";
        context.setVariables(Map.of(
                "logs", new PageImpl<Log>(List.of(), PageRequest.of(1, 10, Sort.Direction.DESC, "logDate"), 50),
                "logSortParams", List.of("logDate,desc"),
                "subjectFilter", subject,
                "dateFilter", "2026-11-20",
                "dateOperator", "before",
                "actionFilter", "legacy",
                "finalStatusFilter", "archived",
                "actions", BusinessActionType.values(),
                "statuses", SignRequestStatus.values()));
        String html = engine.process("admin/logs/list", Set.of("#es-logs-filters"), context);

        try (Page page = browser.newPage()) {
            page.setContent(html);
            PlaywrightAssertions.assertThat(page.locator("#es-logs-subject-filter")).hasValue(subject);
            PlaywrightAssertions.assertThat(page.locator("#es-logs-date-filter")).hasValue("2026-11-20");
            PlaywrightAssertions.assertThat(page.locator("#es-logs-action-filter")).hasValue("legacy");

            Locator sort = page.locator("#es-logs-date-controls a");
            assertThat(sort.evaluate("link => new URL(link.getAttribute('href'), 'http://signature.test').searchParams.get('sort')"))
                    .isEqualTo("logDate,asc");
            assertThat(sort.evaluate("link => new URL(link.getAttribute('href'), 'http://signature.test').searchParams.has('page')"))
                    .isEqualTo(false);
            Locator nextPage = page.locator("#es-logs-pagination a[href*='page=2']").first();
            for (Locator link : List.of(sort, nextPage)) {
                assertThat(link.evaluate("link => new URL(link.getAttribute('href'), 'http://signature.test').searchParams.get('subjectFilter')"))
                        .isEqualTo(subject);
                assertThat(link.evaluate("link => new URL(link.getAttribute('href'), 'http://signature.test').searchParams.get('finalStatusFilter')"))
                        .isEqualTo("archived");
            }
            assertThat(nextPage.evaluate("link => new URL(link.getAttribute('href'), 'http://signature.test').searchParams.get('sort')"))
                    .isEqualTo("logDate,desc");
        }
    }

    @Test
    void adminUsersKeepMobileAndTypeFiltersWhenSortingAndPaging() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.addDialect(new SpringDataDialect());

        MockServletContext servlet = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servlet, "GET", "/admin/users");
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servlet)
                .buildExchange(request, new MockHttpServletResponse()), Locale.FRENCH);

        String mobile = "+33612345678";
        User user = new User();
        user.setId(42L);
        user.setPhone(mobile);
        user.setUserType(UserType.external);
        context.setVariables(Map.of(
                "users", new PageImpl<>(List.of(user), PageRequest.of(1, 10, Sort.Direction.ASC, "name"), 50),
                "userSortParams", List.of("name,asc"),
                "phoneFilter", mobile,
                "typeFilter", UserType.external,
                "userTypes", UserType.values()));
        String html = engine.process("admin/users/list", Set.of("#es-users-content"), context);

        try (Page page = browser.newPage()) {
            page.setContent(html);
            PlaywrightAssertions.assertThat(page.locator("tbody td").nth(5)).hasText(mobile);
            Locator search = page.locator("#es-users-filters");
            assertThat(search.evaluate("form => new FormData(form).get('phoneFilter')")).isEqualTo(mobile);
            assertThat(search.evaluate("form => new FormData(form).get('typeFilter')")).isEqualTo("external");
            PlaywrightAssertions.assertThat(page.locator("form[action='/admin/users/anonymize/42']"))
                    .hasAttribute("method", "post");

            Locator sort = page.locator("#es-users-phone-label a");
            Locator nextPage = page.locator("#es-users-pagination a[href*='page=2']").first();
            for (Locator link : List.of(sort, nextPage)) {
                assertThat(link.evaluate("link => new URL(link.getAttribute('href'), 'http://signature.test').searchParams.get('phoneFilter')"))
                        .isEqualTo(mobile);
                assertThat(link.evaluate("link => new URL(link.getAttribute('href'), 'http://signature.test').searchParams.get('typeFilter')"))
                        .isEqualTo("external");
            }
            assertThat(sort.evaluate("link => new URL(link.getAttribute('href'), 'http://signature.test').searchParams.get('sort')"))
                    .isEqualTo("phone");
            assertThat(nextPage.evaluate("link => new URL(link.getAttribute('href'), 'http://signature.test').searchParams.get('sort')"))
                    .isEqualTo("name,asc");
        }
    }

    @Test
    void adminTableHeadersMatchTheSignbooksHeader() throws Exception {
        Element sessions = Jsoup.parse(Files.readString(TEMPLATES.resolve("admin/currentsessions.html")))
                .selectFirst("#es-sessions-table-container").clone();
        for (Element label : sessions.select("thead th")) label.text("Session");
        sessions.select("tbody").empty();
        String html = """
                <!doctype html><meta charset="utf-8">
                <link rel="stylesheet" href="/bootstrap.css"><link rel="stylesheet" href="/css/app.css">
                <div id="es-id-list-sign-request-table">
                    <table class="table table-hover">
                        <thead class="bg-light"><tr class="es-signbooks-thead-loading-row">
                            <th><label class="es-signbooks-column-label d-block">Titre</label>
                                <input class="form-control form-control-sm" type="text"></th>
                        </tr></thead>
                    </table>
                </div>
                <div class="es-admin-table-container">
                    <table class="table table-sm">
                        <thead class="table-light"><tr><th>Nom</th>
                            <th><button class="btn btn-link btn-sm p-0 fw-semibold">Tri</button></th>
                            <th><label>Option <input type="checkbox"></label></th>
                        </tr></thead>
                    </table>
                </div>
                <div class="es-admin-table-container">
                    <table class="table table-sm table-bordered">
                        <thead class="sticky-top">
                            <tr><th rowspan="2">Page</th><th><button class="btn btn-link p-0">Critère</button></th></tr>
                            <tr><th><button class="btn btn-link p-0">Test</button></th></tr>
                        </thead>
                    </table>
                </div>
                """ + sessions.outerHtml();
        try (Page page = browser.newPage()) {
            page.route("http://layout.test/**", route -> serveResource(route, html));
            String typography = """
                    element => {
                        const style = getComputedStyle(element);
                        return [style.fontFamily, style.fontSize, style.fontWeight, style.lineHeight];
                    }
                    """;
            for (int width : List.of(1600, 390)) {
                page.setViewportSize(width, 700);
                page.navigate("http://layout.test/");
                Locator reference = page.locator("#es-id-list-sign-request-table thead");
                Object color = reference.locator("th").evaluate("cell => getComputedStyle(cell).backgroundColor");
                Object labelTypography = reference.locator(".es-signbooks-column-label").evaluate(typography);
                double height = reference.boundingBox().height;
                for (Locator header : page.locator(".es-admin-table-container > table > thead").all()) {
                    double adminHeight = header.boundingBox().height;
                    assertThat(Math.abs(adminHeight - height))
                            .as("Header %s at %s px: %s px versus %s px", header.innerText(), width, adminHeight, height)
                            .isLessThanOrEqualTo(1);
                    for (Locator cell : header.locator("th").all()) {
                        assertThat(cell.evaluate("element => getComputedStyle(element).backgroundColor")).isEqualTo(color);
                    }
                    for (Locator label : header.locator("th, label, .btn-link").all()) {
                        assertThat(label.evaluate(typography)).as("Typography of %s", label.innerText()).isEqualTo(labelTypography);
                    }
                }
            }
        }
    }

    @Test
    void adminHomeAndSidebarUseTheSameSectionsAndEntryOrder() throws Exception {
        Document home = Jsoup.parse(Files.readString(TEMPLATES.resolve("admin/index.html")));
        Document sidebar = Jsoup.parse(Files.readString(TEMPLATES.resolve("fragments/sides/side-admin.html")));
        List<String> expected = List.of(
                "#{sidebar.admin.management}", "/admin/signbooks", "/admin/charts", "/admin/logs",
                "/admin/users", "/admin/currentsessions", "/admin/su",
                "#{sidebar.admin.settings}", "/admin/workflows", "/admin/forms?activeVersion=true",
                "/admin/tags", "/admin/messages", "/admin/configs", "/admin/roles-managers",
                "/admin/certificats", "/admin/ws-access-token",
                "#{sidebar.admin.supervision}", "@{/admin/monitoring}", "/admin/tasks", "/admin/dss",
                "/admin/rgaa", "/swagger-ui.html");
        assertThat(home.select(".p-0.m-2 > h5, a.es-global-button"))
                .extracting(PageLayoutBrowserIT::adminNavigationEntry).containsExactlyElementsOf(expected);
        assertThat(sidebar.select("#es-id-sidebar .es-hr > span, #es-id-sidebar a"))
                .extracting(PageLayoutBrowserIT::adminNavigationEntry).containsExactlyElementsOf(expected);
    }

    private static String adminNavigationEntry(Element element) {
        if (element.hasAttr("href")) {
            return element.attr("href");
        }
        if (element.hasAttr("th:href")) {
            return element.attr("th:href");
        }
        return element.attr("th:text");
    }

    @Test
    void adminSidebarLastEntryRemainsReachableAboveTheFooter() throws Exception {
        Document template = readPageShell(TEMPLATES.resolve("admin/users/list.html"));
        Element content = template.selectFirst("#es-id-content").clone();
        Element sidebar = Jsoup.parse(Files.readString(TEMPLATES.resolve("fragments/sides/side-admin.html")))
                .selectFirst("#es-id-sidebar").clone();
        for (Element label : sidebar.select("[th:text]")) label.text("Administration");
        content.selectFirst(".es-sidebar").empty().appendChild(sidebar);
        String html = "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<link rel='stylesheet' href='/bootstrap.css'><link rel='stylesheet' href='/css/app.css'>"
                + "</head><body>" + content.outerHtml()
                + "<footer class='es-footer flex-shrink-0' style='height:52px'></footer></body></html>";
        try (Page page = browser.newPage()) {
            page.route("http://layout.test/**", route -> serveResource(route, html));
            for (int height : List.of(900, 600, 400)) {
                page.setViewportSize(1600, height);
                page.navigate("http://layout.test/");
                for (boolean collapsed : List.of(false, true)) {
                    page.locator("#es-id-sidebar").evaluate("(element, collapsed) => element.classList.toggle('active', collapsed)", collapsed);
                    page.locator("#es-id-sidebar").evaluate("element => element.scrollTop = element.scrollHeight");
                    assertThat((Boolean) page.locator("#es-id-sidebar").evaluate("""
                            element => {
                                const bounds = element.getBoundingClientRect();
                                const last = element.querySelector('a:last-child').getBoundingClientRect();
                                const footer = document.querySelector('footer').getBoundingClientRect();
                                return getComputedStyle(element).overflowY === 'auto'
                                    && bounds.bottom <= footer.top + 1
                                    && last.top >= bounds.top && last.bottom <= bounds.bottom + 1;
                            }
                            """)).as("last admin entry at height " + height + ", collapsed=" + collapsed).isTrue();
                }
            }
        }
    }

    /** Compose the real shared containers, leaving page data and included widgets out of shell tests. */
    private static Document readPageShell(Path path) throws Exception {
        Document template = Jsoup.parse(Files.readString(path));
        for (Element include : template.getElementsByAttribute("layout:replace")) {
            if (!include.attr("layout:replace").startsWith("~{fragments/layout/content ::")) {
                continue;
            }
            Element shell = include.clone();
            for (Element slot : shell.getElementsByAttribute("layout:fragment")) {
                Element adminPanel = slot.selectFirst(".es-main-content-admin");
                slot.empty();
                if (adminPanel != null && adminPanel != slot) {
                    slot.appendChild(adminPanel.clone().empty());
                }
                List<String> dataAttributes = slot.attributes().asList().stream()
                        .map(attribute -> attribute.getKey()).filter(name -> name.startsWith("th:")).toList();
                dataAttributes.forEach(slot::removeAttr);
            }
            Document rendered = Jsoup.parse(ContentLayoutTestSupport.render(shell.outerHtml(), new Context()));
            include.replaceWith(rendered.selectFirst("#es-id-content"));
        }
        return template;
    }

    @Test
    void adminBreadcrumbSeparatorsStayOutsideTitleBadges() throws Exception {
        try (Stream<Path> paths = Files.walk(TEMPLATES.resolve("admin"));
             Page page = browser.newPage()) {
            for (Path path : paths.filter(file -> file.toString().endsWith(".html")).toList()) {
                Element breadcrumb = Jsoup.parse(Files.readString(path)).selectFirst("#es-id-breadcrumb");
                if (breadcrumb == null || breadcrumb.select(".es-breadcrumb-title").isEmpty()) continue;
                assertThat(breadcrumb.select(".breadcrumb-item.es-breadcrumb-title")).as(path.toString()).isEmpty();
                Element administrationLink = breadcrumb.selectFirst(".breadcrumb-item a[th:replace]");
                if (administrationLink != null) {
                    administrationLink.attr("th:replace", administrationLink.attr("th:replace").replace("@{/admin}", "'/admin'"));
                    administrationLink.replaceWith(Jsoup.parse(ContentLayoutTestSupport.render(
                            administrationLink.outerHtml(), new Context(java.util.Locale.FRENCH, Map.of("workflowRole", "admin"))))
                            .selectFirst("a"));
                }
                assertThat(breadcrumb.selectFirst(".breadcrumb-item").select(".fi-rr-chess-queen"))
                        .as(path + " administration icon").hasSize(1);
                breadcrumb.select("[th:text]").forEach(element -> element.text("Titre"));
                String html = "<!doctype html><html><head><link rel='stylesheet' href='/bootstrap.css'>"
                        + "<link rel='stylesheet' href='/icons/css/regular/rounded.css'>"
                        + "<link rel='stylesheet' href='/css/app.css'></head><body>"
                        + breadcrumb.outerHtml() + "</body></html>";
                page.route("http://layout.test/**", route -> serveResource(route, html));
                for (int width : List.of(1600, 1280, 390)) {
                    page.setViewportSize(width, 900);
                    page.navigate("http://layout.test/");
                    page.evaluate("() => document.fonts.ready");
                    assertThat((Boolean) page.evaluate("""
                            () => [...document.querySelectorAll('.fi-rr-chess-queen')].every(icon => {
                                if (icon.getClientRects().length === 0) return true;
                                const label = icon.nextElementSibling;
                                const iconBounds = icon.getBoundingClientRect();
                                const labelBounds = label.getBoundingClientRect();
                                return getComputedStyle(icon, '::before').fontSize === getComputedStyle(label).fontSize
                                    && labelBounds.x > iconBounds.right
                                    && Math.abs(iconBounds.y + iconBounds.height / 2 - labelBounds.y - labelBounds.height / 2) < 1;
                            })
                            """)).as(path + " administration icon at " + width).isTrue();
                    assertThat((Boolean) page.evaluate("""
                            () => [...document.querySelectorAll('.es-breadcrumb-title')].every(title => {
                                if (title.getClientRects().length === 0) return true;
                                const item = title.closest('.breadcrumb-item');
                                if (!item.previousElementSibling) return true;
                                const badge = title.getBoundingClientRect();
                                const itemBounds = item.getBoundingClientRect();
                                return getComputedStyle(item, '::before').content.includes('/')
                                    && badge.x > itemBounds.x
                                    && getComputedStyle(item.previousElementSibling).fontSize === getComputedStyle(title).fontSize
                                    && Math.abs(itemBounds.y + itemBounds.height / 2 - badge.y - badge.height / 2) < 1;
                            })
                            """)).as(path + " breadcrumb at " + width).isTrue();
                }
                page.unroute("http://layout.test/**");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"messages.html", "roles-managers.html", "tags/list.html", "su.html", "workflows/targets.html"})
    void adminHelpOpensFromTheActionBarAndRestoresFocus(String templateName) throws Exception {
        Document source = Jsoup.parse(Files.readString(TEMPLATES.resolve("admin").resolve(templateName)));
        Element actions = source.selectFirst("[layout:fragment=content-actions] > #es-id-sign-buttons-1");
        actions.select("[th:if]").remove();
        Element panelInclude = source.selectFirst("[layout:fragment=page-modals] > [th:replace*=admin-help]");
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        String fixture = ContentLayoutTestSupport.render(
                actions.outerHtml() + panelInclude.outerHtml(), new Context(Locale.FRENCH), Map.of(), messages);
        String html = """
                <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                <link rel="stylesheet" href="/bootstrap.css"><link rel="stylesheet" href="/css/app.css">
                <script src="/bootstrap.js" defer></script></head><body>
                """ + fixture + "</body></html>";
        try (Page page = browser.newPage()) {
            page.route("http://layout.test/**", route -> serveResource(route, html));
            for (int width : List.of(390, 1440)) {
                page.setViewportSize(width, 900);
                page.navigate("http://layout.test/");
                PlaywrightAssertions.assertThat(page.locator("#es-id-sign-buttons-1 .btn-close")).hasCount(0);
                assertThat(page.locator("#es-id-sign-buttons-1").evaluate("el => el.scrollWidth <= el.clientWidth")).isEqualTo(true);
                Locator trigger = page.locator("#es-id-sign-buttons-1 #es-admin-help-button");
                Locator panel = page.locator("#es-admin-help-panel");
                PlaywrightAssertions.assertThat(trigger).hasAttribute("aria-label", "Aide");
                PlaywrightAssertions.assertThat(trigger.locator(".fi-rr-info")).hasCount(1);
                PlaywrightAssertions.assertThat(trigger).isVisible();
                assertThat(trigger.boundingBox().x + trigger.boundingBox().width).isLessThanOrEqualTo(width);
                PlaywrightAssertions.assertThat(panel).isHidden();
                trigger.focus();
                trigger.press("Enter");
                PlaywrightAssertions.assertThat(panel).hasAttribute("aria-modal", "true");
                PlaywrightAssertions.assertThat(panel).isVisible();
                assertThat(panel.locator(".offcanvas-body").innerText()).isNotBlank().doesNotContain("??");
                if (templateName.equals("workflows/targets.html")) {
                    PlaywrightAssertions.assertThat(panel.getByText("Adresse de destination")).isVisible();
                    PlaywrightAssertions.assertThat(panel.getByText("Pièces jointes", new Locator.GetByTextOptions().setExact(true))).isVisible();
                    PlaywrightAssertions.assertThat(panel.locator(".offcanvas-body")).containsText("file:///exports/signatures");
                    PlaywrightAssertions.assertThat(panel.locator("dt")).hasCount(4);
                    PlaywrightAssertions.assertThat(panel.locator("code")).containsText("mailto:");
                }
                PlaywrightAssertions.assertThat(panel).isFocused();
                page.keyboard().press("Escape");
                PlaywrightAssertions.assertThat(panel).isHidden();
                PlaywrightAssertions.assertThat(trigger).isFocused();
            }
        }
    }

    private static void serveResource(Route route, String html) {
        String path = java.net.URI.create(route.request().url()).getPath();
        try {
            if (path.equals("/")) {
                Document document = Jsoup.parse(html);
                document.body().attr("id", "es-id-page").addClass("d-flex flex-column");
                route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(document.outerHtml()));
            } else if (path.equals("/bootstrap.css")) {
                try (InputStream stream = PageLayoutBrowserIT.class.getClassLoader().getResourceAsStream(
                        "static/vendor/bootstrap/dist/css/bootstrap.min.css")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/css")
                            .setBody(new String(stream.readAllBytes(), StandardCharsets.UTF_8)));
                }
            } else if (path.equals("/bootstrap.js")) {
                try (InputStream stream = PageLayoutBrowserIT.class.getClassLoader().getResourceAsStream(
                        "static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBodyBytes(stream.readAllBytes()));
                }
            } else if (path.startsWith("/vendor/overlayscrollbars/")) {
                try (InputStream stream = PageLayoutBrowserIT.class.getClassLoader().getResourceAsStream(
                        PlaywrightTestSupport.vendorResource(path))) {
                    String contentType = "text/javascript";
                    if (path.endsWith(".css")) {
                        contentType = "text/css";
                    }
                    route.fulfill(new Route.FulfillOptions().setContentType(contentType).setBodyBytes(stream.readAllBytes()));
                }
            } else if (path.startsWith("/vendor/") && path.endsWith(".js")) {
                try (InputStream stream = PageLayoutBrowserIT.class.getClassLoader().getResourceAsStream(
                        "static" + path)) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBodyBytes(stream.readAllBytes()));
                }
            } else if (path.equals("/js/modules/bootstrap/AdminCardOrder.js") || path.equals("/js/modules/bootstrap/ScrollbarsBootstrap.js")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/javascript")
                        .setBody(Files.readString(Path.of("src/main/resources/static" + path))));
            } else if (path.startsWith("/icons/")) {
                try (InputStream stream = PageLayoutBrowserIT.class.getClassLoader().getResourceAsStream(
                        "static/vendor/@flaticon/flaticon-uicons" + path.substring(6))) {
                    Route.FulfillOptions options = new Route.FulfillOptions().setBodyBytes(stream.readAllBytes());
                    if (path.endsWith(".css")) {
                        options.setContentType("text/css");
                    }
                    route.fulfill(options);
                }
            } else if (path.startsWith("/css/") && path.endsWith(".css")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/css")
                        .setBody(Files.readString(Path.of("src/main/resources/static" + path))));
            } else {
                route.fulfill(new Route.FulfillOptions().setStatus(404));
            }
        } catch (Exception exception) {
            throw new IllegalStateException(path, exception);
        }
    }
}
