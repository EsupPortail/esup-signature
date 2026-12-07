package org.esupportail.esupsignature.playwright;

import com.google.gson.Gson;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.CDPSession;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

class MobileNavigationIT {
    private static Playwright playwright;
    private static Browser browser;

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void closeBrowser() {
        if (playwright != null) {
            playwright.close();
        }
    }

    @ParameterizedTest
    @CsvSource({"390, false", "390, true", "576, true", "768, true", "991, true"})
    void userInformationScrollsWithTheMobileMenu(int width, boolean scrollbars) throws IOException {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = openProfilePage(browserContext, width, scrollbars);
            page.locator("#es-test-menu-toggle").click();
            page.locator("#es-id-user-toggle").click();
            page.waitForFunction("document.getElementById('es-id-user-infos').classList.contains('show')");
            assertThat(page.locator("#es-id-user-infos")).hasCSS("position", "static");
            assertThat(page.locator("#es-id-user-infos")).hasCSS("max-height", "none");
            page.waitForFunction("document.getElementById('es-id-navbar-offcanvas-body').scrollHeight > document.getElementById('es-id-navbar-offcanvas-body').clientHeight");
            page.locator("#es-id-navbar-offcanvas-body").evaluate("element => element.scrollTop = 0");
            swipe(browserContext, page, 195, 300, 195, 160);
            page.waitForFunction("document.getElementById('es-id-navbar-offcanvas-body').scrollTop > 0");
            assertThat(page.locator("#es-id-navbar-toggle.show")).hasCount(1);
            page.locator("#es-id-navbar-offcanvas-body").evaluate("element => element.scrollTop = element.scrollHeight");
            assertThat((Boolean) page.locator("#es-test-profile-action").evaluate("""
                    element => {
                        const action = element.getBoundingClientRect();
                        const body = document.getElementById('es-id-navbar-offcanvas-body').getBoundingClientRect();
                        return action.top >= body.top && action.bottom <= body.bottom + 1
                            && element.contains(document.elementFromPoint(action.x + action.width / 2, action.y + action.height / 2));
                    }
                    """)).isTrue();
            page.locator("#es-id-user-toggle").click();
            assertThat(page.locator("#es-id-user-infos")).isHidden();
            assertThat(page.locator("#es-id-navbar-toggle.show")).hasCount(1);
        }
    }

    @ParameterizedTest
    @CsvSource({"992, false", "992, true", "1200, true"})
    void userInformationRemainsAnAbsolutePanelBelowTheDesktopNavbar(int width, boolean scrollbars) throws IOException {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = openProfilePage(browserContext, width, scrollbars);
            double menuHeight = page.locator("#es-id-navbar-offcanvas-body").boundingBox().height;
            page.locator("#es-id-user-toggle").click();
            page.waitForFunction("document.getElementById('es-id-user-infos').classList.contains('show')");
            assertThat(page.locator("#es-id-user-infos")).hasCSS("position", "absolute");
            assertThat(page.locator("#es-id-user-infos").boundingBox().y)
                    .isGreaterThanOrEqualTo(page.locator("#es-id-navbar").boundingBox().height);
            assertThat(page.locator("#es-id-navbar-offcanvas-body").boundingBox().height).isEqualTo(menuHeight);
            page.locator("#es-id-user-toggle").click();
            assertThat(page.locator("#es-id-user-infos")).isHidden();
        }
    }

    @Test
    void menuClosesWithNativeBackdropEscapeAndSwipeOnlyOnMobile() {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = openPage(browserContext);
            assertThat(page.locator("#es-id-navbar [data-bs-toggle='offcanvas'][data-bs-target='#es-id-navbar-toggle']")).hasCount(1);
            page.locator("#es-test-menu-toggle").click();
            assertThat(page.locator("#es-id-navbar-toggle")).isFocused();
            page.locator(".offcanvas-backdrop").click(new Locator.ClickOptions().setPosition(200, 400));
            assertClosed(page);
            assertThat(page.locator("#es-test-menu-toggle")).isFocused();
            page.locator("#es-test-menu-toggle").click();
            assertThat(page.locator("#es-id-navbar-toggle")).isFocused();
            swipe(browserContext, page, 220, 600, 220, 460);
            assertClosed(page);
            assertThat(page.locator("#es-test-menu-toggle")).not().isFocused();
            page.locator("#es-test-menu-toggle").click();
            assertThat(page.locator("#es-id-navbar-toggle")).isFocused();
            page.keyboard().press("Escape");
            assertClosed(page);
            assertThat(page.locator("#es-test-menu-toggle")).isFocused();
            page.setViewportSize(891, 844);
            page.locator("#es-test-menu-toggle").click();
            assertThat(page.locator("#es-id-navbar-toggle")).isFocused();
            page.keyboard().press("Escape");
            assertClosed(page);
            page.setViewportSize(992, 844);
            assertThat(page.locator("#es-test-menu-toggle")).isHidden();
            assertThat(page.locator("#es-id-navbar-toggle")).isVisible();
            assertThat(page.locator(".offcanvas-backdrop")).hasCount(0);
        }
    }

    @Test
    void menuFollowsTheFingerAndReturnsBelowThresholdOrOnCancellation() {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = openPage(browserContext);
            page.locator("#es-test-menu-toggle").click();
            assertThat(page.locator("#es-id-navbar-toggle")).isFocused();
            CDPSession session = browserContext.newCDPSession(page);
            try {
                touch(session, "touchStart", 220, 600);
                touch(session, "touchMove", 220, 580);
                assertThat(page.locator("#es-id-navbar-toggle").boundingBox().y).isCloseTo(-20, org.assertj.core.data.Offset.offset(1.0));
                touch(session, "touchEnd", 0, 0);
                page.waitForFunction("!document.querySelector('.es-mobile-panel-settling')");
                assertThat(page.locator("#es-id-navbar-toggle").boundingBox().y).isCloseTo(0, org.assertj.core.data.Offset.offset(1.0));
                assertThat(page.locator("#es-id-navbar-toggle")).hasCSS("translate", "none");
                touch(session, "touchStart", 220, 600);
                touch(session, "touchMove", 220, 550);
                touch(session, "touchCancel", 0, 0);
                page.waitForFunction("!document.querySelector('.es-mobile-panel-settling')");
                assertThat(page.locator("#es-id-navbar-toggle").boundingBox().y).isCloseTo(0, org.assertj.core.data.Offset.offset(1.0));
            } finally {
                session.detach();
            }
            page.keyboard().press("Escape");
            assertClosed(page);
        }
    }

    @Test
    void innerBandDragsFollowTheFingerWithoutHandlingKonvaOrDuplicatingListeners() {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = openPage(browserContext);
            swipe(browserContext, page, 20, 600, 40, 600);
            page.waitForFunction("!document.querySelector('.offcanvas-backdrop')");
            assertThat(page.locator("#es-id-sidebar.show")).hasCount(0);
            swipe(browserContext, page, 20, 600, 20, 450);
            assertThat(page.locator("#es-id-sidebar.show")).hasCount(0);
            CDPSession session = browserContext.newCDPSession(page);
            try {
                touch(session, "touchStart", 20, 600);
                touch(session, "touchMove", 120, 600);
                assertThat(page.locator("#es-id-sidebar").boundingBox().x).isCloseTo(-290, org.assertj.core.data.Offset.offset(1.0));
                touch(session, "touchMove", 230, 600);
                touch(session, "touchEnd", 0, 0);
            } finally {
                session.detach();
            }
            page.waitForFunction("!document.querySelector('.es-mobile-panel-settling')");
            assertThat(page.locator("#es-id-sidebar").boundingBox().x).isCloseTo(0, org.assertj.core.data.Offset.offset(1.0));
            swipe(browserContext, page, 250, 600, 40, 600);
            page.waitForFunction("!document.querySelector('.offcanvas-backdrop')");
            assertThat(page.locator("#es-id-navbar-circuit-toggle")).not().isFocused();
            swipe(browserContext, page, 354, 600, 160, 600);
            page.waitForFunction("!document.querySelector('.es-mobile-panel-settling')");
            assertThat(page.locator("#es-id-sign-buttons")).hasClass(Pattern.compile(".*\\bshow\\b.*"));
            swipe(browserContext, page, 160, 600, 370, 600);
            page.waitForFunction("!document.querySelector('.offcanvas-backdrop')");
            assertThat(page.locator("#es-id-sign-buttons-mobile-toggle")).not().isFocused();
            swipe(browserContext, page, 120, 600, 200, 600);
            swipe(browserContext, page, 10, 180, 110, 180);
            swipe(browserContext, page, 20, 180, 160, 180);
            assertThat(page.locator("#es-id-sidebar.show, #es-id-sign-buttons.show")).hasCount(0);
            assertThat(((Number) page.evaluate("window.esTestKonvaTouches")).intValue()).isGreaterThan(0);
            assertThat(((Number) page.evaluate("window.esTestRect.x()")).doubleValue()).isGreaterThan(20);
            page.setViewportSize(576, 844);
            swipe(browserContext, page, 20, 600, 230, 600);
            assertThat(page.locator("#es-id-sidebar.show")).hasCount(0);
            page.setViewportSize(390, 844);
            page.evaluate("document.dispatchEvent(new Event('htmx:afterSwap')); document.dispatchEvent(new Event('htmx:afterSwap'))");
            swipe(browserContext, page, 20, 600, 230, 600);
            page.waitForFunction("!document.querySelector('.es-mobile-panel-settling')");
            assertThat(page.locator("#es-id-sidebar")).hasClass(Pattern.compile(".*\\bshow\\b.*"));
            assertThat(page.locator(".offcanvas-backdrop")).hasCount(1);
        }
    }

    @Test
    void circuitOpensFromPdfWhenOnlyTheDocumentTriggerIsAvailable() {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = openPage(browserContext);
            page.evaluate("document.getElementById('es-id-navbar-circuit-toggle').remove()");
            swipe(browserContext, page, 20, 450, 230, 450);
            page.waitForFunction("!document.querySelector('.es-mobile-panel-settling')");
            assertThat(page.locator("#es-id-sidebar")).hasClass(Pattern.compile(".*\\bshow\\b.*"));
            page.keyboard().press("Escape");
            page.waitForFunction("!document.querySelector('.offcanvas-backdrop')");
            swipe(browserContext, page, 195, 450, 300, 450);
            assertThat(page.locator("#es-id-sidebar.show")).hasCount(0);
        }
    }

    @Test
    void systemMarginsAndPageCentreDoNotOpenPanels() {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = openPage(browserContext);
            for (int startX : List.of(0, 7, 33, 195, 341, 367, 389)) {
                int endX = 160;
                if (startX < 195) {
                    endX = 230;
                }
                swipe(browserContext, page, startX, 600, endX, 600);
                assertThat(page.locator("#es-id-sidebar.show, #es-id-sign-buttons.show")).hasCount(0);
                assertThat(page.locator(".offcanvas-backdrop")).hasCount(0);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 32, 342, 366})
    void innerBandBoundariesOpenPanelsAndSystemMarginsDoNotCloseThem(int startX) {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = openPage(browserContext);
            int endX = 160;
            String panelId = "es-id-sign-buttons";
            if (startX < 195) {
                endX = 230;
                panelId = "es-id-sidebar";
            }
            swipe(browserContext, page, startX, 600, endX, 600);
            page.waitForFunction("!document.querySelector('.es-mobile-panel-settling')");
            assertThat(page.locator("#" + panelId)).hasClass(Pattern.compile(".*\\bshow\\b.*"));
            if (startX < 195) {
                swipe(browserContext, page, 380, 600, 160, 600);
            } else {
                swipe(browserContext, page, 4, 600, 230, 600);
            }
            assertThat(page.locator("#" + panelId)).hasClass(Pattern.compile(".*\\bshow\\b.*"));
            page.keyboard().press("Escape");
            page.waitForFunction("!document.querySelector('.offcanvas-backdrop')");
        }
    }

    @Test
    void settingsPanelsOpenAndCloseWithSwipesWithoutInterceptingDrawing() {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = openPage(browserContext);
            page.evaluate("""
                    () => {
                        document.getElementById('es-id-navbar-circuit-toggle').id = 'es-settings-menu-toggle';
                        const actionsToggle = document.getElementById('es-id-sign-buttons-mobile-toggle');
                        actionsToggle.id = 'es-settings-actions-toggle';
                        actionsToggle.dataset.bsTarget = '#es-id-float-buttons';
                        document.getElementById('es-id-sign-buttons').id = 'es-id-float-buttons';
                        const canvas = document.createElement('canvas');
                        canvas.id = 'es-test-signature-canvas';
                        canvas.style.cssText = 'position:absolute;left:0;top:500px;width:390px;height:200px;touch-action:none';
                        document.body.append(canvas);
                    }
                    """);
            swipe(browserContext, page, 20, 600, 230, 600);
            assertThat(page.locator(".offcanvas-backdrop")).hasCount(0);
            page.locator("#es-test-signature-canvas").evaluate("element => element.remove()");
            for (String id : List.of("es-id-sidebar", "es-id-float-buttons")) {
                int startX = 20;
                int endX = 230;
                if (id.equals("es-id-float-buttons")) {
                    startX = 350;
                    endX = 160;
                }
                swipe(browserContext, page, startX, 600, endX, 600);
                page.waitForFunction("!document.querySelector('.es-mobile-panel-settling')");
                assertThat(page.locator("#" + id)).hasClass(Pattern.compile(".*\\bshow\\b.*"));
                swipe(browserContext, page, endX, 600, startX, 600);
                page.waitForFunction("!document.querySelector('.offcanvas-backdrop')");
                assertThat(page.locator("#" + id)).isHidden();
            }
        }
    }

    private static void assertClosed(Page page) {
        page.waitForFunction("!document.querySelector('#es-id-navbar-toggle.show, #es-id-navbar-toggle.hiding')");
        assertThat(page.locator(".offcanvas-backdrop")).hasCount(0);
    }

    private static Page openProfilePage(BrowserContext browserContext, int width, boolean scrollbars) throws IOException {
        Document template = Jsoup.parse(new ClassPathResource("templates/fragments/layout/nav.html")
                .getContentAsString(StandardCharsets.UTF_8));
        String scrollbarResources = "";
        if (scrollbars) {
            scrollbarResources = """
                    <link rel="stylesheet" href="/vendor/overlayscrollbars/styles/overlayscrollbars.min.css">
                    <script src="/vendor/overlayscrollbars/browser/overlayscrollbars.browser.es6.min.js"></script>
                    <script type="module" src="/js/modules/bootstrap/ScrollbarsBootstrap.js"></script>
                    """;
        }
        String html = """
                <!doctype html><html lang="fr"><head><meta name="viewport" content="width=device-width, initial-scale=1">
                <link rel="stylesheet" href="/vendor/bootstrap/dist/css/bootstrap.min.css">
                <link rel="stylesheet" href="/css/app.css">
                %s</head><body>
                <header id="es-id-header" class="fixed-top"><nav id="es-id-navbar" class="%s">
                    <button id="es-test-menu-toggle" class="navbar-toggler" data-bs-toggle="offcanvas" data-bs-target="#es-id-navbar-toggle">A</button>
                    <div id="es-id-navbar-toggle" class="%s" tabindex="-1">
                        <div class="offcanvas-header"><button class="btn-close" data-bs-dismiss="offcanvas"></button></div>
                        <div id="es-id-navbar-offcanvas-body" class="%s">
                            <ul id="es-id-navbar-buttons" class="%s">%s</ul>
                            <ul id="es-id-user-buttons" class="navbar-nav"><li class="nav-item d-flex align-items-center">
                                <a id="es-id-user-toggle" class="btn" href="#es-id-user-infos" data-bs-toggle="collapse">B</a>
                            </li></ul>
                            <div id="es-id-user-infos" class="%s">
                                <div style="height:260px"></div><button id="es-test-profile-action" class="btn">C</button>
                            </div>
                        </div>
                    </div>
                </nav></header>
                <script src="/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"></script>
                <script type="module">
                    import {initMobileNavigation} from '/js/modules/ui/MobileNavigation.js';
                    initMobileNavigation(); window.esTestReady = true;
                </script></body></html>
                """.formatted(scrollbarResources, template.getElementById("es-id-navbar").className(),
                template.getElementById("es-id-navbar-toggle").className(),
                template.getElementById("es-id-navbar-offcanvas-body").className(),
                template.getElementById("es-id-navbar-buttons").className(),
                "<li class=nav-item><a class=btn>A</a></li>".repeat(7),
                template.getElementById("es-id-user-infos").className());
        Page page = browserContext.newPage();
        page.setViewportSize(width, 440);
        page.route("http://profile-navigation.test/**", route -> {
            if (URI.create(route.request().url()).getPath().equals("/")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(html));
            } else {
                serve(route);
            }
        });
        page.navigate("http://profile-navigation.test/");
        page.waitForFunction("window.esTestReady === true");
        return page;
    }

    private static Page openPage(BrowserContext browserContext) {
        Page page = browserContext.newPage();
        page.setViewportSize(390, 844);
        page.route("http://navigation.test/**", MobileNavigationIT::serve);
        page.navigate("http://navigation.test/");
        page.waitForFunction("window.esTestReady === true");
        return page;
    }

    private static void swipe(BrowserContext browserContext, Page page, int startX, int startY, int endX, int endY) {
        CDPSession session = browserContext.newCDPSession(page);
        try {
            touch(session, "touchStart", startX, startY);
            for (int step = 1; step <= 6; step++) {
                touch(session, "touchMove", startX + (endX - startX) * step / 6, startY + (endY - startY) * step / 6);
            }
            touch(session, "touchEnd", 0, 0);
        } finally {
            session.detach();
        }
    }

    private static void touch(CDPSession session, String type, int x, int y) {
        List<Map<String, Integer>> points = List.of();
        if (type.equals("touchStart") || type.equals("touchMove")) {
            points = List.of(Map.of("x", x, "y", y));
        }
        session.send("Input.dispatchTouchEvent", new Gson().toJsonTree(Map.of("type", type, "touchPoints", points)).getAsJsonObject());
    }

    private static void serve(Route route) {
        String path = URI.create(route.request().url()).getPath();
        if (path.equals("/")) {
            route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("""
                    <!doctype html><html lang="fr"><head><meta name="viewport" content="width=device-width, initial-scale=1">
                    <link rel="stylesheet" href="/vendor/bootstrap/dist/css/bootstrap.min.css">
                    <link rel="stylesheet" href="/css/style.css"></head><body>
                    <header id="es-id-header" class="fixed-top"><nav id="es-id-navbar" class="navbar navbar-expand-lg bg-light">
                    <button id="es-id-navbar-circuit-toggle" class="d-sm-none" style="width:140px;height:50px"
                        data-bs-target="#es-id-sidebar" data-bs-toggle="offcanvas">Circuit</button>
                    <button id="es-test-menu-toggle" class="navbar-toggler" data-bs-toggle="offcanvas" data-bs-target="#es-id-navbar-toggle">Menu</button>
                    <div id="es-id-navbar-toggle" class="offcanvas offcanvas-top" tabindex="-1" aria-label="Menu">
                        <div class="offcanvas-header"><button id="es-test-menu-close" data-bs-dismiss="offcanvas" data-bs-target="#es-id-navbar-toggle">Fermer</button></div>
                        <div id="es-id-navbar-offcanvas-body" class="offcanvas-body"><a href="#">Accueil</a></div>
                    </div>
                    <button id="es-id-sign-buttons-mobile-toggle" class="d-sm-none" style="width:140px;height:50px"
                        data-bs-target="#es-id-sign-buttons" data-bs-toggle="offcanvas">Actions</button></nav></header>
                    <div id="es-id-sidebar" class="offcanvas offcanvas-start" tabindex="-1" aria-label="Circuit"></div>
                    <div id="es-id-sign-buttons" class="offcanvas-sm offcanvas-end" tabindex="-1" aria-label="Actions"></div>
                    <button id="es-id-document-circuit-toggle-ws-tabs-mobile" class="d-none" data-bs-target="#es-id-sidebar"></button>
                    <div id="es-id-pdf" style="position:absolute;top:420px;left:0;width:300px;height:80px"></div>
                    <div id="es-test-konva" style="margin-top:150px;touch-action:none"></div>
                    <script src="/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"></script>
                    <script src="/vendor/konva/konva.min.js"></script>
                    <script type="module">
                    import {initMobileNavigation} from '/js/modules/ui/MobileNavigation.js';
                    const stage = new Konva.Stage({container:'es-test-konva', width:300, height:240});
                    const layer = new Konva.Layer(); stage.add(layer);
                    window.esTestRect = new Konva.Rect({x:20, y:10, width:200, height:120, fill:'blue', draggable:true});
                    layer.add(window.esTestRect); layer.draw();
                    window.esTestKonvaTouches = 0;
                    stage.on('touchstart touchmove', () => window.esTestKonvaTouches++);
                    initMobileNavigation(); initMobileNavigation(); window.esTestReady = true;
                    </script></body></html>
                    """));
            return;
        }
        String contentType = "text/javascript";
        if (path.endsWith(".css")) {
            contentType = "text/css";
        }
        try {
            route.fulfill(new Route.FulfillOptions().setContentType(contentType)
                    .setBodyBytes(new ClassPathResource("static" + path).getContentAsByteArray()));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
