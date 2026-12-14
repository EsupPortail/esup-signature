package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.options.ColorScheme;
import com.microsoft.playwright.options.ScreenshotAnimations;
import org.assertj.core.api.SoftAssertions;
import org.esupportail.esupsignature.EsupSignatureApplication;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfSystemProperty(named = "browser.comparison.url", matches = ".+")
class CrossBrowserComparisonIT {
    private static final String TEST_APP_URL = "http://localhost:7070";
    private static final List<Integer> WIDTHS = List.of(1440, 390);
    private static final String SEARCH = "#es-id-mega-search";
    private static final String PDF_PAGE = "#es-id-page_1";
    private static final String SIGN_BUTTON = "#es-id-add-sign-button";
    private static final String SIGN_BOOK_TABLE = "#es-id-list-sign-request-table";
    private static final String SIGN_MARKERS = "#es-id-workspace-pdf [id^=es-id-cross_]";
    private static final Map<String, List<String>> SELECTORS = Map.of(
            "accueil", List.of("#es-id-breadcrumb", SEARCH, "#es-id-new-self-sign"),
            "dossiers", List.of(SIGN_BOOK_TABLE, "#es-column-header-title", "#es-column-header-actions"),
            "signature", List.of("#es-id-workspace", "#es-id-workspace-pdf", PDF_PAGE, SIGN_BUTTON, "#es-id-tools"),
            "placement", List.of("#es-id-workspace-pdf", PDF_PAGE, SIGN_MARKERS)
    );

    @Test
    void compareWithChromeDebian() throws Exception {
        // Both application suites use the same test database and must run sequentially.
        assertThat(System.getProperty("playwright.forkCount", "1")).isEqualTo("1");
        String referenceFile = System.getProperty("browser.comparison.reference");
        boolean referenceOnly = Boolean.getBoolean("browser.comparison.referenceOnly");
        if (referenceFile != null && referenceOnly) {
            throw new IllegalArgumentException("Utiliser une référence existante ou générer la référence Chrome Debian.");
        }
        boolean headless = Boolean.getBoolean("browser.comparison.headless");
        Path artifacts = Path.of(System.getProperty("playwright.artifacts.dir", "target/playwright-artifacts"),
                "browser-comparison", "authenticated");
        Files.createDirectories(artifacts);
        SoftAssertions checks = new SoftAssertions();
        Properties reference = new Properties();
        try (ConfigurableApplicationContext application = startTestApplication();
             Playwright playwright = Playwright.create()) {
            if (referenceFile == null) {
                assertThat(Files.readString(Path.of("/etc/os-release")))
                        .as("Système de la référence Chrome").containsPattern("(?m)^ID=debian$");
                try (Browser chrome = playwright.chromium().launch(
                        new BrowserType.LaunchOptions().setChannel("chrome").setHeadless(headless))) {
                    reference = capture(chrome, "chrome-debian", headless, artifacts, checks);
                }
            } else {
                try (Reader reader = Files.newBufferedReader(Path.of(referenceFile))) {
                    reference.load(reader);
                }
                assertThat(reference.getProperty("browser"))
                        .isEqualTo("chrome-debian");
                assertThat(reference.getProperty("headless"))
                        .isEqualTo(Boolean.toString(headless));
            }
            if (!referenceOnly) {
                try (Browser firefox = playwright.firefox().launch(new BrowserType.LaunchOptions().setHeadless(headless))) {
                    Properties candidate = capture(firefox, "firefox", headless, artifacts, checks);
                    compare(reference, candidate, artifacts, checks);
                }
            }
        }
        checks.assertAll();
    }

    private Properties capture(Browser browser, String name, boolean headless, Path artifacts,
                               SoftAssertions checks) throws Exception {
        Properties result = new Properties();
        result.setProperty("browser", name);
        result.setProperty("version", browser.version());
        result.setProperty("system", System.getProperty("os.name") + " " + System.getProperty("os.version"));
        result.setProperty("headless", Boolean.toString(headless));
        captureAuthenticated(browser, name, artifacts, result, checks);
        try (Writer writer = Files.newBufferedWriter(artifacts.resolve(name + ".properties"))) {
            result.store(writer, "Mesures Playwright");
        }
        return result;
    }

    private ConfigurableApplicationContext startTestApplication() throws IOException {
        assertThat(System.getProperty("browser.comparison.url")).isEqualTo(TEST_APP_URL);
        return SpringApplication.run(EsupSignatureApplication.class,
                "--server.port=7070",
                "--spring.flyway.enabled=true",
                "--spring.config.location=" + new ClassPathResource("application-test.yml").getURI());
    }

    private BrowserContext newContext(Browser browser, int width) {
        BrowserContext context = browser.newContext(new Browser.NewContextOptions()
                .setViewportSize(width, 900).setDeviceScaleFactor(1).setLocale("fr-FR").setColorScheme(ColorScheme.LIGHT));
        context.setDefaultTimeout(15000);
        return context;
    }

    private void captureAuthenticated(Browser browser, String name, Path artifacts, Properties result,
                                      SoftAssertions checks) throws Exception {
        try (BrowserContext context = newContext(browser, WIDTHS.getFirst())) {
            Page page = context.newPage();
            page.navigate(TEST_APP_URL + "/login/casentry");
            assertThat(page.locator("#fm1")).isVisible();
            page.locator("#username").fill("0");
            page.locator("#password").fill("password");
            page.locator("#submitBtn").click();
            assertThat(page.locator("#es-id-new-self-sign")).isVisible();

            for (int width : WIDTHS) {
                page.setViewportSize(width, 900);
                capturePage(page, TEST_APP_URL + "/user/?lang=fr", "accueil", width, name, artifacts, result, checks);
            }
            captureSignBookAndSignature(page, name, artifacts, result, checks);
        }
    }

    private void captureSignBookAndSignature(Page page, String name, Path artifacts, Properties result,
                                  SoftAssertions checks) throws IOException {
        page.setViewportSize(WIDTHS.getFirst(), 900);
        page.navigate(TEST_APP_URL + "/user/");
        page.locator("#es-id-new-self-sign").click();
        page.locator("#es-id-multipart-files input[type=file][name=multipartFiles]")
                .setInputFiles(new ClassPathResource("dummy.pdf").getFile().toPath());
        assertThat(page.locator("#es-id-multipart-files [part~=file-item]")).hasCount(1);
        Locator content = page.locator("#es-id-content");
        String signBookId = null;
        try {
            page.locator("#es-id-fast-sign-button").click();
            page.waitForURL(TEST_APP_URL + "/user/signrequests/*");
            assertThat(content).hasAttribute("data-es-signbook-id", Pattern.compile("[0-9]+"));
            signBookId = content.getAttribute("data-es-signbook-id");
            String signatureUrl = page.url();
            page.evaluate("() => localStorage.setItem('esup-user-signbooks-display-mode', 'pagination')");
            for (int width : WIDTHS) {
                page.setViewportSize(width, 900);
                String listUrl = TEST_APP_URL + "/user/signbooks?lang=fr&infiniteScrolling=false";
                if (width < 576) {
                    page.waitForURL(Pattern.compile(".*mobileInfiniteScrolling=true.*"));
                    listUrl += "&mobileInfiniteScrolling=true";
                }
                capturePage(page, listUrl, "dossiers", width, name, artifacts, result, checks);
                assertThat(page.locator("#signbook-" + signBookId)).isVisible();
            }
            page.setViewportSize(576, 900);
            page.waitForURL(Pattern.compile("^(?!.*mobileInfiniteScrolling).*infiniteScrolling=false.*$"));
            assertThat(page.locator("#es-id-signbooks-pagination")).isVisible();
            assertThat(page.locator("#es-id-signbooks-display-mode")).isVisible();
            assertThat(page.evaluate("() => localStorage.getItem('esup-user-signbooks-display-mode')")).isEqualTo("pagination");
            for (int width : WIDTHS) {
                page.setViewportSize(width, 900);
                capturePage(page, signatureUrl, "signature", width, name, artifacts, result, checks);
            }
        } finally {
            if (signBookId != null) {
                page.setViewportSize(WIDTHS.getFirst(), 900);
                deleteFixture(page, "/user/signbooks?infiniteScrolling=false", signBookId);
                deleteFixture(page, "/user/signbooks?statusFilter=deleted&infiniteScrolling=false", signBookId);
            }
        }
    }

    private void deleteFixture(Page page, String path, String signBookId) {
        page.navigate(TEST_APP_URL + path);
        Locator row = page.locator("#signbook-" + signBookId);
        row.locator("input[id^=checkbox-signrequest-]").check();
        page.locator("#es-id-delete-multiple-button").click();
        page.locator(".bootbox-accept").click();
        assertThat(row).hasCount(0);
    }

    private void capturePage(Page page, String url, String scenario, int width, String name, Path artifacts,
                             Properties result, SoftAssertions checks) {
        List<String> errors = new ArrayList<>();
        Consumer<String> onPageError = errors::add;
        page.onPageError(onPageError);
        try {
            capturePageWithErrors(page, url, scenario, width, name, artifacts, result, checks);
        } finally {
            page.offPageError(onPageError);
            checks.assertThat(errors).as("%s %s-%s erreurs JavaScript", name, scenario, width).isEmpty();
        }
    }

    private void capturePageWithErrors(Page page, String url, String scenario, int width, String name, Path artifacts,
                                       Properties result, SoftAssertions checks) {
        String key = scenario + "-" + width;
        Response response = page.navigate(url);
        checks.assertThat(response != null && response.ok()).as("%s %s HTTP", name, key).isTrue();
        if (scenario.equals("dossiers")) {
            if (width < 576) {
                assertThat(page.locator("body")).hasAttribute("data-infinite-scrolling", "true");
            }
            assertThat(page.locator("#es-column-header-title")).isVisible();
        }
        if (scenario.equals("signature")) {
            assertThat(page.locator(PDF_PAGE + " canvas")).isVisible();
            assertThat(page.locator(PDF_PAGE + " .textLayer")).hasText("Dummy PDF file");
            assertThat(page.locator("#es-id-workspace[inert]")).hasCount(0);
        }
        measurePage(page, scenario, width, name, artifacts, result, checks);
        checks.assertThatCode(() -> {
            verifyInteractions(page, scenario, width);
            if (scenario.equals("signature") && width == WIDTHS.getLast()) {
                measurePage(page, "placement", width, name, artifacts, result, checks);
            }
        }).as("%s %s interactions", name, key).doesNotThrowAnyException();
    }

    private void measurePage(Page page, String scenario, int width, String name, Path artifacts,
                             Properties result, SoftAssertions checks) {
        String key = scenario + "-" + width;
        List<String> selectors = SELECTORS.get(scenario);
        Locator elements = page.locator("#es-id-header, #es-id-content, " + String.join(", ", selectors));
        assertThat(elements).hasCount(2 + selectors.size());
        Map<?, ?> metrics = (Map<?, ?>) elements.evaluateAll("""
                async elements => {
                    await document.fonts.ready;
                    const sample = 'AV Éléments — 0123';
                    const faces = await document.fonts.load('16px Lexend', sample);
                    const textProbe = document.createElement('span');
                    textProbe.style.cssText = 'position:fixed;visibility:hidden;font:16px Lexend;white-space:nowrap';
                    textProbe.textContent = sample;
                    document.body.append(textProbe);
                    const sampleDomWidth = textProbe.getBoundingClientRect().width;
                    textProbe.remove();
                    const canvas = document.createElement('canvas');
                    const context = canvas.getContext('2d');
                    context.font = '16px Lexend';
                    context.fillText(sample, 2, 20);
                    const pixels = context.getImageData(0, 0, canvas.width, 24).data;
                    let ink = 0;
                    for (let index = 3; index < pixels.length; index += 4) {
                        ink += pixels[index];
                    }
                    const appStyles = [...document.styleSheets].find(sheet => sheet.href?.includes('/css/app'));
                    const fontImport = [...appStyles.cssRules].find(rule => rule.styleSheet?.href?.includes('/css/fonts'));
                    const lexend = [...fontImport.styleSheet.cssRules].find(rule => rule instanceof CSSFontFaceRule
                        && rule.style.getPropertyValue('font-family').includes('Lexend')
                        && rule.style.getPropertyValue('font-weight') === '400');
                    const root = document.documentElement;
                    const scrolling = document.scrollingElement;
                    const nativeScrollbarColors = getComputedStyle(root).scrollbarColor
                        .match(/rgba?[(][^)]*[)]/g);
                    const thumbColor = nativeScrollbarColors?.[0]
                        ?? getComputedStyle(root, '::-webkit-scrollbar-thumb').backgroundColor;
                    const trackColor = nativeScrollbarColors?.[1]
                        ?? getComputedStyle(root, '::-webkit-scrollbar').backgroundColor;
                    const metrics = {
                        'viewport.horizontalOverflow': Math.max(0, root.scrollWidth - innerWidth),
                        'viewport.verticalScrollRange': Math.max(0, scrolling.scrollHeight - scrolling.clientHeight),
                        'scrollbar.rootReservedWidth': innerWidth - root.clientWidth,
                        'scrollbar.gutter': getComputedStyle(root).scrollbarGutter,
                        'scrollbar.width': getComputedStyle(root).scrollbarWidth,
                        'scrollbar.color': getComputedStyle(root).scrollbarColor,
                        'scrollbar.thumbColor': thumbColor,
                        'scrollbar.trackColor': trackColor,
                        'scrollbar.webkitWidth': getComputedStyle(root, '::-webkit-scrollbar').width,
                        'scrollbar.overlayCompensation': getComputedStyle(root)
                            .getPropertyValue('--es-overlay-scrollbar-gutter').trim(),
                        'font.sampleWidth': context.measureText(sample).width,
                        'font.sampleDomWidth': sampleDomWidth,
                        'font.sampleInk': ink,
                        'font.sampleFaces': faces.map(face => face.family + ' ' + face.weight).join(', '),
                        'font.sampleSource': lexend.style.getPropertyValue('src'),
                        'font.LexendLoaded': [...document.fonts].some(face =>
                            face.family === 'Lexend' && face.status === 'loaded')
                    };
                    for (const element of elements) {
                        const style = getComputedStyle(element);
                        const rect = element.getBoundingClientRect();
                        const range = document.createRange();
                        range.selectNodeContents(element);
                        for (const property of ['x', 'y', 'width', 'height']) {
                            metrics['geometry.' + element.id + '.' + property] = rect[property];
                        }
                        for (const property of ['fontFamily', 'fontSize', 'fontWeight', 'lineHeight']) {
                            metrics['font.' + element.id + '.' + property] = style[property];
                        }
                        metrics['text.' + element.id + '.height'] = range.getBoundingClientRect().height;
                        if (element.id === 'es-id-page_1') {
                            const canvas = element.querySelector('canvas');
                            const canvasRect = canvas.getBoundingClientRect();
                            metrics['geometry.' + element.id + '.canvasWidth'] = canvasRect.width;
                            metrics['geometry.' + element.id + '.canvasHeight'] = canvasRect.height;
                            const marker = elements.find(item => item.id.startsWith('es-id-cross_'));
                            if (marker) {
                                metrics['geometry.' + marker.id + '.gapFromPdfBottom'] =
                                    marker.getBoundingClientRect().top - canvasRect.bottom;
                            }
                        }
                        if (element.id === 'es-id-workspace-pdf') {
                            metrics['geometry.' + element.id + '.clientWidth'] = element.clientWidth;
                        }
                        if (['auto', 'scroll'].includes(style.overflowY) || ['auto', 'scroll'].includes(style.overflowX)) {
                            metrics['scroll.' + element.id + '.verticalRange'] =
                                Math.max(0, element.scrollHeight - element.clientHeight);
                            metrics['scroll.' + element.id + '.horizontalRange'] =
                                Math.max(0, element.scrollWidth - element.clientWidth);
                            metrics['scroll.' + element.id + '.reservedWidth'] =
                                Math.max(0, element.offsetWidth - element.clientWidth
                                    - parseFloat(style.borderLeftWidth) - parseFloat(style.borderRightWidth));
                        }
                        if (element.id === 'es-id-tools') {
                            const rotation = document.getElementById('es-id-auto-rotate').getBoundingClientRect();
                            const left = rect.left + element.clientLeft;
                            const right = left + element.clientWidth;
                            const visibleWidth = Math.max(0, Math.min(rotation.right, right) - Math.max(rotation.left, left));
                            metrics['scroll.' + element.id + '.rotationClippedWidth'] = Math.max(0, rotation.width - visibleWidth);
                        }
                    }
                    return metrics;
                }
                """);
        metrics.forEach((metric, value) -> result.setProperty(key + "." + metric, String.valueOf(value)));
        page.screenshot(new Page.ScreenshotOptions().setFullPage(true)
                .setAnimations(ScreenshotAnimations.DISABLED)
                .setPath(artifacts.resolve(name + "-" + key + ".png")));
        checks.assertThat(((Number) metrics.get("viewport.horizontalOverflow")).intValue())
                .as("%s %s débordement horizontal", name, key).isZero();
        checks.assertThat(metrics.get("font.LexendLoaded")).as("%s %s Lexend", name, key).isEqualTo(true);
    }

    private void verifyInteractions(Page page, String scenario, int width) {
        if (scenario.equals("accueil")) {
            Locator search = page.locator(SEARCH);
            search.focus();
            Locator panel = page.locator("#es-id-mega-search-container");
            assertThat(panel).isVisible();
            search.press("Escape");
            assertThat(panel).isHidden();
            if (width < 992) {
                assertThat(page.locator("#es-id-home-column-controls")).isHidden();
            }
            if (width < 768) {
                assertThat(page.locator("#es-id-home-document-filters [data-document-filter='to-sign']")).hasCSS("font-size", "13px");
            }
            verifyUserMenu(page);
            return;
        }
        if (scenario.equals("dossiers")) {
            if (width < 576) {
                assertThat(page.locator("body")).hasAttribute("data-infinite-scrolling", "true");
                assertThat(page.locator("#es-id-signbooks-pagination")).hasCount(0);
                assertThat(page.locator("#es-id-signbooks-display-mode")).isHidden();
            }
            Locator table = page.locator(SIGN_BOOK_TABLE);
            table.focus();
            assertThat(table).isFocused();
        }
        if (scenario.equals("signature")) {
            Locator workspace = page.locator("#es-id-workspace-pdf");
            assertThat((Boolean) workspace.evaluate("""
                    element => {
                        const initial = element.scrollTop;
                        const max = element.scrollHeight - element.clientHeight;
                        element.scrollTo({top: max, behavior: 'instant'});
                        const reachedEnd = Math.abs(element.scrollTop - max) <= 1;
                        element.scrollTo({top: initial, behavior: 'instant'});
                        return reachedEnd;
                    }
                    """)).as("Le bas du PDF est accessible").isTrue();
            if (width >= 1400) {
                assertThat(page.locator("#es-id-signature-panel-submit-bottom")).isVisible();
                assertThat(page.locator("#es-id-sign-action-buttons")).isHidden();
            }
            if (width == WIDTHS.getLast()) {
                assertThat((Boolean) workspace.evaluate("""
                        element => {
                            const tools = document.getElementById('es-id-tools');
                            const toolbar = tools.getBoundingClientRect();
                            const rotate = document.getElementById('es-id-auto-rotate').getBoundingClientRect();
                            const pdf = element.querySelector('.es-pdf-page').getBoundingClientRect();
                            return rotate.left >= toolbar.left && rotate.right <= toolbar.right
                                && toolbar.bottom <= pdf.top && element.scrollWidth === element.clientWidth;
                        }
                        """)).as("La rotation est visible et le PDF tient sous la barre").isTrue();
                page.locator("#es-id-zoomin").focus();
                page.keyboard().press("Tab");
                assertThat(page.locator("#es-id-auto-rotate")).isFocused();
                Locator pdf = page.locator(PDF_PAGE);
                double initialWidth = pdf.boundingBox().width;
                page.locator("#es-id-zoomin").press("Enter");
                page.waitForFunction("width => document.getElementById('es-id-page_1').offsetWidth > width", initialWidth);
                page.locator("#es-id-zoomout").press("Enter");
                page.waitForFunction("width => document.getElementById('es-id-page_1').offsetWidth <= width", initialWidth);

                Locator button = page.locator(SIGN_BUTTON);
                button.focus();
                button.press("Enter");
                Locator markers = page.locator(SIGN_MARKERS);
                assertThat(markers).hasCount(1);
                assertThat(markers).isVisible();
                assertThat((Boolean) markers.evaluate("""
                        marker => {
                            const visual = marker.getBoundingClientRect();
                            const pdf = document.getElementById('es-id-page_1').getBoundingClientRect();
                            const workspace = document.getElementById('es-id-workspace-pdf');
                            return visual.left >= pdf.left && visual.right <= pdf.right
                                && visual.top >= pdf.top && visual.bottom <= pdf.bottom
                                && workspace.scrollWidth === workspace.clientWidth;
                        }
                        """)).as("Le visuel est dans la page sans défilement horizontal").isTrue();
                assertThat(page.locator(PDF_PAGE + " canvas")).isVisible();
            }
        }
    }

    private void verifyUserMenu(Page page) {
        Locator toggle = page.locator("#es-id-user-toggle");
        if (!toggle.isVisible()) {
            page.locator("[aria-controls='es-id-navbar-toggle']").click();
        }
        Locator navbar = page.locator("#es-id-navbar");
        assertThat(navbar.locator(":is(#es-id-link-home, #es-id-link-home-mobile):visible")).hasCount(1);
        assertThat(page.locator("#es-id-display-controls")).hasCount(1);
        Locator controls = navbar.locator("#es-id-display-controls");
        assertThat(controls).isVisible();
        Locator logout = navbar.locator("#link-disconnect2");
        if (page.viewportSize().width < 1200) {
            assertThat(logout).isVisible();
            assertThat((Boolean) page.evaluate("""
                    () => {
                        let reference = document.getElementById('es-id-user-toggle');
                        if (window.innerWidth < 992) {
                            reference = document.getElementById('es-id-display-controls');
                        }
                        const bounds = reference.getBoundingClientRect();
                        const logoutButton = document.getElementById('link-disconnect2').getBoundingClientRect();
                        return bounds.right <= logoutButton.left;
                    }
                    """)).as("La déconnexion est à droite du groupe de commandes").isTrue();
        } else {
            assertThat(logout).isHidden();
        }

        Locator language = navbar.locator("#es-id-language-selector-button");
        language.click();
        Locator english = navbar.locator("[data-language='en']");
        assertThat(english).isVisible();
        english.click(new Locator.ClickOptions().setTrial(true));
        language.click();

        toggle.click();
        Locator menu = page.locator("#es-id-user-infos");
        assertThat(menu).hasClass(Pattern.compile(".*\\bshow\\b.*"));
        assertThat(menu.locator("ul.list-unstyled")).hasCount(1);
        assertThat(menu.locator("ul.list-unstyled"))
                .hasClass(Pattern.compile(".*\\bbg-transparent\\b.*"));
        assertThat(menu.locator("#es-id-navbar-dss-client-status").locator(".."))
                .hasClass(Pattern.compile(".*\\bpx-2\\b.*\\bpy-2\\b.*"));
        assertThat(menu.locator("#es-id-link-disconnect")).isVisible();
        assertThat(menu.locator("#es-id-link-delegate")).isVisible();
        assertThat(menu.locator("#es-id-link-replace")).isVisible();
        assertThat(menu.locator("#es-id-link-delegate").getAttribute("class"))
                .isEqualTo(menu.locator("#es-id-link-user-params").getAttribute("class"));
        assertThat(menu.locator("#es-id-link-replace").getAttribute("class"))
                .isEqualTo(menu.locator("#es-id-link-user-params").getAttribute("class"));
        assertThat(menu.locator("#es-id-link-user-params"))
                .hasClass(Pattern.compile(".*\\bjustify-content-start\\b.*"));
        assertThat(menu.locator("#es-id-link-user-params"))
                .hasClass(Pattern.compile(".*\\btext-body\\b.*\\btext-start\\b.*\\brounded-3\\b.*"));
        assertThat(menu.locator("#es-id-link-user-params > span:first-child"))
                .hasClass(Pattern.compile(".*\\bbg-primary-subtle\\b.*\\btext-primary-emphasis\\b.*"));
        assertThat(menu.locator("#es-id-link-delegate > span:first-child"))
                .hasClass(Pattern.compile(".*\\bbg-info-subtle\\b.*\\btext-info-emphasis\\b.*"));
        assertThat(menu.locator("#es-id-link-replace > span:first-child"))
                .hasClass(Pattern.compile(".*\\bbg-warning-subtle\\b.*\\btext-warning-emphasis\\b.*"));
        Locator rights = page.locator("#es-id-link-rigths");
        Locator delegatedAccounts = page.locator("#es-id-navbar-su-users-list form");
        if (delegatedAccounts.count() > 0) {
            assertThat(rights).isVisible();
            rights.click();
            assertThat(rights.locator("..").locator(".dropdown-menu")).isVisible();
            assertThat(rights.locator("..").locator("#es-id-navbar-su-users-list")).hasCount(1);
        } else {
            assertThat(rights).hasCount(0);
        }
        assertThat((Boolean) menu.evaluate("""
                menu => {
                    const bounds = menu.getBoundingClientRect();
                    return bounds.left >= -1 && bounds.right <= document.documentElement.clientWidth + 1
                        && menu.scrollWidth <= menu.clientWidth + 1;
                }
                """)).as("Le panneau utilisateur tient dans la fenêtre").isTrue();
    }

    private void compare(Properties reference, Properties candidate, Path artifacts, SoftAssertions checks) throws Exception {
        double tolerance = Double.parseDouble(System.getProperty("browser.comparison.tolerance", "16"));
        if (!Double.isFinite(tolerance) || tolerance < 0) {
            throw new IllegalArgumentException("La tolérance doit être un nombre positif ou nul.");
        }
        StringBuilder report = new StringBuilder("Mesure\tChrome Debian\tFirefox\tÉcart Firefox - Chrome (px)\n");
        TreeSet<String> keys = new TreeSet<>(candidate.stringPropertyNames());
        keys.addAll(reference.stringPropertyNames());
        for (String key : keys) {
            String expected = reference.getProperty(key, "");
            String actual = candidate.getProperty(key, "");
            report.append(key).append('\t').append(expected).append('\t').append(actual).append('\t');
            boolean geometry = key.contains(".geometry.");
            if (key.endsWith(".scrollbar.thumbColor") || key.endsWith(".scrollbar.trackColor")) {
                checks.assertThat(actual).as("%s", key).isNotEmpty().isEqualTo(expected);
            }
            if (geometry) {
                checks.assertThat(expected).as("%s, référence Chrome", key).isNotEmpty();
                checks.assertThat(actual).as("%s, mesure Firefox", key).isNotEmpty();
            }
            if ((geometry || key.contains(".text.") || key.contains(".viewport.") || key.contains(".scroll.")
                    || key.endsWith(".rootReservedWidth") || key.endsWith(".font.sampleDomWidth")
                    || key.endsWith(".font.sampleWidth")) && !expected.isEmpty() && !actual.isEmpty()) {
                double delta = Double.parseDouble(actual) - Double.parseDouble(expected);
                report.append(delta);
                if (geometry) {
                    double geometryTolerance = tolerance;
                    if (key.matches(".*\\.geometry\\.es-id-(header|content|workspace-pdf|list-sign-request-table)\\.(width|clientWidth)")) {
                        geometryTolerance = Math.min(tolerance, 1);
                    }
                    checks.assertThat(Math.abs(delta)).as("%s, écart de placement en px", key)
                            .isLessThanOrEqualTo(geometryTolerance);
                }
            }
            report.append('\n');
        }
        Files.writeString(artifacts.resolve("comparison.tsv"), report);
    }
}
