package org.esupportail.esupsignature.web.template;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.esupportail.esupsignature.entity.enums.SignLevel;
import org.esupportail.esupsignature.entity.enums.SignWith;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.esupportail.esupsignature.web.template.NativeKeyboard.pressNativeKey;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

class SignKeyboardNavigationBrowserIT {
    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        BrowserType.LaunchOptions launchOptions = new BrowserType.LaunchOptions().setHeadless(true);
        if ("true".equals(System.getenv("ES_ORCA_TEST"))) {
            launchOptions.setHeadless(false).setChannel("chrome")
                    .setArgs(List.of("--force-renderer-accessibility"));
        }
        browser = playwright.chromium().launch(launchOptions);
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
    void setup() throws Exception {
        page = browser.newPage(new Browser.NewPageOptions().setHasTouch(true));
        page.onPageError(errors::add);
        page.onConsoleMessage(message -> {
            if (message.type().equals("error")) errors.add(message.text());
        });
        String controller = Files.readString(Path.of("src/main/resources/static/js/modules/ui/signrequests/SignKeyboardNavigation.js"));
        String toolbar = Files.readString(Path.of("src/main/resources/static/js/modules/ui/signrequests/SignToolbar.js"));
        String source = Files.readString(Path.of("src/main/resources/static/js/prototypes/SignRequestParams.js"));
        int start = source.indexOf("    #handleKeydown(e) {");
        int end = source.indexOf("\n    handleClipboardKeydown(e)", start);
        String handler = source.substring(start, end).replace("this.#", "this.").replace("#handleKeydown", "handleKeydown");
        int deactivateStart = source.indexOf("    #deactivateKeyboardPlacement() {");
        int deactivateEnd = source.indexOf("\n    #isKeyboardPlacementActive()", deactivateStart);
        String deactivate = source.substring(deactivateStart, deactivateEnd).replace("#deactivateKeyboardPlacement", "deactivateKeyboardPlacement");
        byte[] pdf = pdfFixture();

        page.route("http://keyboard.test/**", route -> {
            String path = java.net.URI.create(route.request().url()).getPath();
            try {
                if (path.equals("/navigation.js")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody(controller));
                } else if (path.equals("/toolbar.js")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody(toolbar));
                } else if (path.equals("/document.pdf")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("application/pdf").setBodyBytes(pdf));
                } else if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(fixture(handler + ",\n" + deactivate)));
                } else {
                    String resource = "static" + path;
                    try (InputStream stream = getClass().getClassLoader().getResourceAsStream(resource)) {
                        if (stream == null) throw new IllegalStateException(resource);
                        String type = "text/javascript";
                        if (path.endsWith(".css")) type = "text/css";
                        route.fulfill(new Route.FulfillOptions().setContentType(type).setBodyBytes(stream.readAllBytes()));
                    }
                }
            } catch (Exception e) { throw new IllegalStateException(e); }
        });
        page.navigate("http://keyboard.test/");
        page.waitForFunction("() => window.keyboardReady === true || window.keyboardFailure != null");
        assertEquals(null, page.evaluate("window.keyboardFailure ?? null"));
        if (!"true".equals(System.getenv("ES_ORCA_TEST"))) {
            page.locator("#es-id-add-sign-button").focus();
        }
    }

    @AfterEach
    void cleanup() {
        try {
            assertEquals(List.of(), errors);
            assertEquals("undefined", page.evaluate("typeof window.jQuery"));
            assertEquals("undefined", page.evaluate("typeof window.$"));
        }
        finally {
            if (page != null) page.context().close();
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "ES_ORCA_TEST", matches = "true")
    void chromeWithOrcaReadsPagesAfterFirstNativeTab() throws Exception {
        Path orcaLog = Path.of(System.getenv("ES_ORCA_LOG"));
        assertTrue(Files.exists(orcaLog), "Orca must be running with its speech debug log enabled");
        for (int attempt = 0; attempt < 3; attempt++) {
            if (attempt > 0) {
                String fragment = "#es-id-page-text_1";
                if (attempt == 2) fragment = "#es-id-add-sign-button";
                page.navigate("http://keyboard.test/?attempt=" + attempt + fragment);
                page.waitForFunction("() => window.keyboardReady === true");
            }
            assertEquals("", page.evaluate("window.location.hash"));
            focusReadyWorkspace();
            page.bringToFront();
            waitForOrcaEvents(orcaLog);
            int start = readOrcaLog(orcaLog).length();
            pressNativeKey(0xff09, 0xffe1);
            assertThat(page.locator("#es-id-document-navigation-link")).isFocused();
            page.waitForCondition(() -> readOrcaLog(orcaLog).substring(start).lines()
                    .anyMatch(line -> line.contains("SPEECH OUTPUT:") && line.contains("Read the document")));
            pressNativeKey(0xff0d);
            assertThat(page.locator("#es-id-page-text_1")).isFocused();
            page.waitForCondition(() -> readOrcaLog(orcaLog).substring(start).lines()
                    .anyMatch(line -> line.contains("SPEECH OUTPUT:") && line.contains("Keyboard page 1")));
            waitForOrcaEvents(orcaLog);
            int link = readOrcaLog(orcaLog).length();
            pressNativeTab();
            assertThat(page.locator("#es-id-page-link")).isFocused();
            page.waitForCondition(() -> readOrcaLog(orcaLog).substring(link).lines()
                    .anyMatch(line -> line.contains("SPEECH OUTPUT:") && line.contains("Link")));
            waitForOrcaEvents(orcaLog);
            int secondPage = readOrcaLog(orcaLog).length();
            pressNativeTab();
            assertThat(page.locator("#es-id-page-text_2")).isFocused();
            page.waitForCondition(() -> readOrcaLog(orcaLog).substring(secondPage).lines()
                    .anyMatch(line -> line.contains("SPEECH OUTPUT:") && line.contains("Keyboard page 2")));
            waitForOrcaEvents(orcaLog);
            pressNativeTab();
            assertThat(page.locator("#es-id-document-signature-link")).isFocused();
            waitForOrcaEvents(orcaLog);
            pressNativeKey(0xff0d);
            assertThat(page.locator("#es-id-add-sign-button")).isFocused();
            waitForOrcaEvents(orcaLog);
            if (attempt == 2) {
                int modes = readOrcaLog(orcaLog).length();
                pressNativeKey(0xff0d);
                assertEquals(2, ((Number) page.evaluate("window.bottomRightPage")).intValue());
                assertThat(page.locator("#certType-imageStamp")).isFocused();
                page.waitForCondition(() -> readOrcaLog(orcaLog).substring(modes).lines()
                        .anyMatch(line -> line.contains("SPEECH OUTPUT:") && line.contains("Signature image")));
                selectNextModeWithOrca(orcaLog);
                assertThat(page.locator("#certType-openPkiCert")).isChecked();
                pressNativeTab();
                assertThat(page.locator("#es-id-signature-panel-submit-bottom")).isFocused();
            }
        }
    }

    private void focusReadyWorkspace() throws Exception {
        String source = Files.readString(Path.of("src/main/resources/static/js/modules/ui/signrequests/SignWorkspaceController.js"));
        int start = source.indexOf("    releaseToolsLoadingState() {");
        int end = source.indexOf("\n    refreshToolbarAccessibility()", start);
        page.evaluate("""
                method => {
                    const controller = new Function('return ({' + method + '})')();
                    controller.releaseToolsLoadingState.call({
                        isPdf: true, pdfViewer: viewer, draftRestorationComplete: true,
                        setToolsBarDisabled() {}, updateAnnotationActionButtonsAvailability() {},
                        refreshToolbarAccessibility() {}, setPdfRenderMode() {}
                    });
                }
                """, source.substring(start, end));
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
    }

    private void waitForOrcaEvents(Path log) {
        long[] activity = {readOrcaLog(log).length(), System.nanoTime()};
        page.waitForCondition(() -> {
            long length = readOrcaLog(log).length();
            if (length != activity[0]) {
                activity[0] = length;
                activity[1] = System.nanoTime();
            }
            return System.nanoTime() - activity[1] >= 200_000_000;
        });
    }

    private String readOrcaLog(Path log) {
        try {
            return Files.readString(log);
        } catch (java.io.IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "ES_ORCA_TEST", matches = "true")
    void chromeWithOrcaReadsFirstPageFromDocumentLink() throws Exception {
        Path orcaLog = Path.of(System.getenv("ES_ORCA_LOG"));
        int start = readOrcaLog(orcaLog).length();
        page.bringToFront();
        waitForOrcaEvents(orcaLog);
        pressNativeTab();
        assertThat(page.locator("#es-id-document-navigation-link")).isFocused();
        page.waitForCondition(() -> readOrcaLog(orcaLog).substring(start).lines()
                .anyMatch(line -> line.contains("SPEECH OUTPUT:") && line.contains("Read the document")));
        int activation = readOrcaLog(orcaLog).length();
        pressNativeKey(0xff0d);
        assertThat(page.locator("#es-id-page-text_1")).isFocused();
        page.waitForCondition(() -> readOrcaLog(orcaLog).substring(activation).lines()
                .anyMatch(line -> line.contains("SPEECH OUTPUT:") && line.contains("Keyboard page 1")));
        assertEquals(0, ((Number) page.evaluate("window.scrollY")).intValue());
        waitForOrcaEvents(orcaLog);
        pressNativeKey(0xff1b);
        assertThat(page.locator("#es-id-document-signature-link")).isFocused();
        waitForOrcaEvents(orcaLog);
        pressNativeKey(0xff0d);
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
        waitForOrcaEvents(orcaLog);
        pressNativeKey(0xff09, 0xffe1);
        assertThat(page.locator("#es-id-document-navigation-link")).isFocused();
        waitForOrcaEvents(orcaLog);
        int returnToReading = readOrcaLog(orcaLog).length();
        pressNativeKey(0xff0d);
        assertThat(page.locator("#es-id-page-text_1")).isFocused();
        page.waitForCondition(() -> readOrcaLog(orcaLog).substring(returnToReading).lines()
                .anyMatch(line -> line.contains("SPEECH OUTPUT:") && line.contains("Keyboard page 1")));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "ES_ORCA_TEST", matches = "true")
    void chromeWithOrcaMovesSignatureAndReturnsToReading() throws Exception {
        Path orcaLog = Path.of(System.getenv("ES_ORCA_LOG"));
        page.bringToFront();
        waitForOrcaEvents(orcaLog);
        page.locator("#es-id-add-sign-button").focus();
        waitForOrcaEvents(orcaLog);
        int start = readOrcaLog(orcaLog).length();
        pressNativeKey(0xff0d);
        assertThat(page.locator("#es-id-cross_0")).isFocused();
        assertThat(page.locator("#es-id-cross_0")).hasAttribute("role", "application");
        page.waitForCondition(() -> readOrcaLog(orcaLog).substring(start).lines()
                .anyMatch(line -> line.contains("SPEECH OUTPUT:") && line.contains("Position signature")));
        page.waitForCondition(() -> {
            String events = readOrcaLog(orcaLog);
            return events.lastIndexOf("SPEECH OUTPUT: 'Focus mode'") > events.lastIndexOf("SPEECH OUTPUT: 'Browse mode'");
        });
        page.evaluate("window.initialSignatureTop = signature.cross.offsetTop");
        pressNativeKey(0xff54);
        page.waitForFunction("() => signature.cross.offsetTop > initialSignatureTop");
        pressNativeKey(0xff1b);
        assertThat(page.locator("#es-id-signature-panel-submit-bottom")).isFocused();
        assertEquals(null, page.locator("#es-id-cross_0").getAttribute("role"));
        int modes = readOrcaLog(orcaLog).length();
        pressNativeKey(0xff09, 0xffe1);
        assertThat(page.locator("#certType-imageStamp")).isFocused();
        page.waitForCondition(() -> readOrcaLog(orcaLog).substring(modes).lines()
                .anyMatch(line -> line.contains("SPEECH OUTPUT:") && line.contains("Signature image")));
        selectNextModeWithOrca(orcaLog);
        assertThat(page.locator("#certType-openPkiCert")).isFocused();
        assertThat(page.locator("#certType-openPkiCert")).isChecked();
        pressNativeTab();
        assertThat(page.locator("#es-id-signature-panel-submit-bottom")).isFocused();
        int reading = readOrcaLog(orcaLog).length();
        page.locator("#es-id-document-navigation-link").focus();
        page.waitForCondition(() -> readOrcaLog(orcaLog).substring(reading).lines()
                .anyMatch(line -> line.contains("SPEECH OUTPUT:") && line.contains("Read the document")));
        waitForOrcaEvents(orcaLog);
        pressNativeKey(0xff0d);
        assertThat(page.locator("#es-id-page-text_1")).isFocused();
        page.waitForCondition(() -> readOrcaLog(orcaLog).substring(reading).lines()
                .anyMatch(line -> line.contains("SPEECH OUTPUT:") && line.contains("Keyboard page 1")));
        assertEquals(0, page.locator("#es-id-pdf[role='application']").count());
    }

    private void pressNativeTab() throws Exception {
        pressNativeKey(0xff09);
    }

    private void selectNextModeWithOrca(Path orcaLog) throws Exception {
        waitForOrcaEvents(orcaLog);
        String events = readOrcaLog(orcaLog);
        if (events.lastIndexOf("SPEECH OUTPUT: 'Focus mode'") < events.lastIndexOf("SPEECH OUTPUT: 'Browse mode'")) {
            pressNativeKey(0x61, 0xff63);
            waitForOrcaEvents(orcaLog);
        }
        assertThat(page.locator("#certType-imageStamp")).isFocused();
        Object windowScroll = page.evaluate("window.scrollY");
        Object documentScroll = page.locator("#es-id-workspace-pdf").evaluate("element => element.scrollTop");
        pressNativeKey(0xff54);
        assertThat(page.locator("#certType-openPkiCert")).isFocused();
        assertThat(page.locator("#certType-openPkiCert")).isChecked();
        waitForOrcaEvents(orcaLog);
        assertEquals(windowScroll, page.evaluate("window.scrollY"));
        assertEquals(documentScroll, page.locator("#es-id-workspace-pdf").evaluate("element => element.scrollTop"));
        pressNativeKey(0xff52);
        assertThat(page.locator("#certType-imageStamp")).isChecked();
        waitForOrcaEvents(orcaLog);
        pressNativeKey(0xff54);
        assertThat(page.locator("#certType-openPkiCert")).isChecked();
        waitForOrcaEvents(orcaLog);
    }

    @Test
    void skipLinkBecomesVisibleWhenFocusedAndStillStartsReading() throws Exception {
        Element link = Jsoup.parse(Files.readString(Path.of("src/main/resources/templates/fragments/layout/page.html")))
                .getElementById("es-skip-link").clone().removeAttr("th:href").removeAttr("th:text")
                .attr("href", "/#es-skip-target").text("Skip to main content");
        page.evaluate("html => { keyboardNavigation.destroy(); document.body.insertAdjacentHTML('afterbegin', html); window.keyboardNavigation = new keyboardNavigation.constructor(keyboardNavigation.workspace); }", link.outerHtml());
        assertThat(page.locator("#es-skip-link")).hasCSS("clip", "rect(0px, 0px, 0px, 0px)");
        String source = Files.readString(Path.of("src/main/resources/static/js/modules/ui/signrequests/SignWorkspaceController.js"));
        int start = source.indexOf("    releaseToolsLoadingState() {");
        int end = source.indexOf("\n    refreshToolbarAccessibility()", start);
        page.evaluate("""
                method => {
                    document.activeElement.blur();
                    const controller = new Function('return ({' + method + '})')();
                    controller.releaseToolsLoadingState.call({isPdf: false, draftRestorationComplete: true,
                        keyboardNavigation, setToolsBarDisabled() {}, updateAnnotationActionButtonsAvailability() {},
                        refreshToolbarAccessibility() {}, setPdfRenderMode() {}});
                }
                """, source.substring(start, end));
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
        if ("true".equals(System.getenv("ES_ORCA_TEST"))) {
            Path orcaLog = Path.of(System.getenv("ES_ORCA_LOG"));
            page.bringToFront();
            waitForOrcaEvents(orcaLog);
            int startOfSpeech = readOrcaLog(orcaLog).length();
            pressNativeTab();
            page.waitForCondition(() -> readOrcaLog(orcaLog).substring(startOfSpeech).lines()
                    .anyMatch(line -> line.contains("SPEECH OUTPUT:") && line.contains("Skip to main content")));
        } else {
            page.keyboard().down("Tab");
            assertThat(page.locator("#es-id-add-sign-button")).isFocused();
            page.keyboard().up("Tab");
        }
        assertThat(page.locator("#es-skip-link")).isFocused();
        assertThat(page.locator("#es-skip-link")).isVisible();
        assertThat(page.locator("#es-skip-link")).hasCSS("clip", "auto");
        assertThat(page.locator("#es-skip-link")).hasAccessibleName("Skip to main content");
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-page-text_1")).isFocused();
        assertEquals("", page.evaluate("location.hash"));
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-page-link")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-page-text_2")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-document-signature-link")).isFocused();
        page.locator("#es-skip-link").focus();
        page.keyboard().press("Tab");
        assertThat(page.locator("#certType-imageStamp")).isFocused();
    }

    @Test
    void eachSignatureModeIsExposedAsOneNamedRadio() {
        assertThat(page.locator("#certType-imageStamp")).hasAccessibleName("Signature image");
        assertThat(page.locator("#certType-imageStamp")).hasAccessibleDescription("Simple");
        String choices = page.locator("#es-id-signature-mode-choices").ariaSnapshot();
        assertFalse(choices.contains("Add a scanned handwritten signature"));
        assertFalse(choices.contains("text: Simple"));
        assertFalse(choices.contains("text: Signature image"));
        assertFalse(choices.contains("paragraph:"));
        assertThat(page.getByRole(com.microsoft.playwright.options.AriaRole.RADIO)).hasCount(3);
        page.locator("#es-id-signature-mode-choice-openPkiCert").click();
        assertThat(page.locator("#certType-openPkiCert")).isChecked();
        page.locator("#certType-openPkiCert").focus();
        page.keyboard().press("ArrowDown");
        assertThat(page.locator("#certType-imageStamp")).isFocused();
        assertThat(page.locator("#certType-imageStamp")).isChecked();
        page.keyboard().press("ArrowUp");
        assertThat(page.locator("#certType-openPkiCert")).isFocused();
        assertThat(page.locator("#certType-openPkiCert")).isChecked();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-signature-panel-submit-bottom")).isFocused();
    }

    @Test
    void signatureReturnLinkStaysVisuallyHiddenIncludingWhenFocused() {
        for (boolean focused : List.of(false, true)) {
            if (focused) page.locator("#es-id-document-signature-link").focus();
            assertThat(page.locator("#es-id-document-signature-link")).hasCSS("width", "1px");
            assertThat(page.locator("#es-id-document-signature-link")).hasCSS("height", "1px");
            assertThat(page.locator("#es-id-document-signature-link")).hasCSS("clip", "rect(0px, 0px, 0px, 0px)");
        }
        assertThat(page.locator("#es-id-document-signature-link")).isFocused();
        assertTrue(page.locator("#es-id-document-signature-link").ariaSnapshot().contains("Continue to signature"));
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
    }

    @Test
    void escapeLeavesDocumentWithoutTraversingRemainingPages() {
        page.locator("#es-id-page-text_1").focus();
        page.keyboard().press("Escape");
        assertThat(page.locator("#es-id-document-signature-link")).isFocused();
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
        assertEquals(0, page.evaluate("window.scrollY"));
    }

    @Test
    void initialFocusReturnsToInsertionWithoutStealingExistingFocus() throws Exception {
        page.reload();
        page.waitForFunction("() => window.keyboardReady === true");
        String source = Files.readString(Path.of("src/main/resources/static/js/modules/ui/signrequests/SignWorkspaceController.js"));
        int start = source.indexOf("    releaseToolsLoadingState() {");
        int end = source.indexOf("\n    refreshToolbarAccessibility()", start);
        String method = source.substring(start, end);
        page.evaluate("method => { window.release = new Function('return ({' + method + '})')().releaseToolsLoadingState; }", method);
        page.evaluate("""
                () => {
                    window.loadingWorkspace = {isPdf: false, draftRestorationComplete: true,
                        setToolsBarDisabled() {}, updateAnnotationActionButtonsAvailability() {},
                        refreshToolbarAccessibility() {}, setPdfRenderMode() {}};
                    document.activeElement.blur();
                    release.call(loadingWorkspace);
                }
                """);
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
        page.evaluate("""
                () => {
                    history.replaceState(null, '', '#es-id-add-sign-button');
                    document.activeElement.blur();
                    loadingWorkspace.toolsLoadingStateReleased = false;
                    release.call(loadingWorkspace);
                }
                """);
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
        page.locator("#es-id-document-navigation-link").focus();
        page.evaluate("() => { loadingWorkspace.toolsLoadingStateReleased = false; release.call(loadingWorkspace); }");
        page.evaluate("() => new Promise(resolve => requestAnimationFrame(resolve))");
        assertThat(page.locator("#es-id-document-navigation-link")).isFocused();
        page.evaluate("""
                () => {
                    document.activeElement.blur();
                    loadingWorkspace.toolsLoadingStateReleased = false;
                    release.call(loadingWorkspace);
                    document.getElementById('es-id-page-text_1').focus({preventScroll: true});
                }
                """);
        page.evaluate("() => new Promise(resolve => requestAnimationFrame(resolve))");
        assertThat(page.locator("#es-id-page-text_1")).isFocused();
    }

    @Test
    void hiddenDocumentNavigationLinkReturnsToFirstPage() {
        assertThat(page.locator("#es-id-document-navigation-link")).hasCSS("clip", "rect(0px, 0px, 0px, 0px)");
        page.locator("#es-id-page-text_2").focus();
        page.locator("#es-id-add-sign-button").focus();
        page.keyboard().press("Shift+Tab");
        assertThat(page.locator("#es-id-document-navigation-link")).isFocused();
        assertThat(page.locator("#es-id-document-navigation-link")).hasCSS("clip", "rect(0px, 0px, 0px, 0px)");
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-page-text_1")).isFocused();
        assertThat(page.locator("#es-id-page-text_1")).containsText("Keyboard page 1");
        assertEquals(0, page.evaluate("window.scrollY"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "#es-id-page-text_1", "#es-id-add-sign-button"})
    void previousFragmentDoesNotChangeTheKeyboardRoute(String fragment) throws Exception {
        page.navigate("http://keyboard.test/?keyboard=1" + fragment);
        page.waitForFunction("() => window.keyboardReady === true");
        assertEquals("", page.evaluate("window.location.hash"));
        assertEquals("?keyboard=1", page.evaluate("window.location.search"));
        focusReadyWorkspace();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-signature-panel-submit")).isFocused();
        page.keyboard().press("Shift+Tab");
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
        page.keyboard().press("Shift+Tab");
        assertThat(page.locator("#es-id-document-navigation-link")).isFocused();
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-page-text_1")).isFocused();
        assertEquals("", page.evaluate("window.location.hash"));
        page.keyboard().press("Escape");
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
        page.keyboard().press("Shift+Tab");
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-page-text_1")).isFocused();
        assertEquals("", page.evaluate("window.location.hash"));
        page.reload();
        page.waitForFunction("() => window.keyboardReady === true");
        focusReadyWorkspace();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-signature-panel-submit")).isFocused();
        page.keyboard().press("Shift+Tab");
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
        page.keyboard().press("Shift+Tab");
        assertThat(page.locator("#es-id-document-navigation-link")).isFocused();
    }

    @Test
    void unavailableInsertionButtonDoesNotLeaveAFragmentInTheUrl() {
        page.locator("#es-id-add-sign-button").evaluate("element => element.disabled = true");
        page.locator("#es-id-document-signature-link").focus();
        page.keyboard().press("Enter");
        assertEquals("", page.evaluate("window.location.hash"));
        assertThat(page.locator("#es-id-document-signature-link")).isFocused();
    }

    @Test
    void initialTabUsesTheDocumentLinkWithoutAutofocusOrPositiveTabIndexes() {
        page.reload();
        page.waitForFunction("() => window.keyboardReady === true");
        assertEquals("BODY", page.evaluate("document.activeElement.tagName"));
        assertEquals(0, page.locator("[autofocus]").count());
        assertEquals(true, page.evaluate("Array.from(document.querySelectorAll('[tabindex]')).every(element => element.tabIndex <= 0)"));
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-document-navigation-link")).isFocused();
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-page-text_1")).isFocused();
    }

    @Test
    void toolbarKeepsTheSameNativeTabOrderInBothAccessibilityModes() {
        for (boolean accessible : List.of(false, true)) {
            page.evaluate("""
                    accessible => {
                        document.documentElement.toggleAttribute('data-es-high-contrast', accessible);
                        document.getElementById('es-id-add-sign-button').setAttribute('tabindex', '3');
                        document.getElementById('es-id-signature-panel-submit').setAttribute('tabindex', '1');
                        toolbar.refreshAccessibility();
                    }
                    """, accessible);
            assertThat(page.locator("#es-id-add-sign-button")).hasAttribute("tabindex", "0");
            assertThat(page.locator("#es-id-signature-panel-submit")).hasAttribute("tabindex", "0");
            assertEquals(true, page.evaluate("Array.from(document.querySelectorAll('[tabindex]')).every(element => element.tabIndex <= 0)"));
        }
    }

    @Test
    void documentLinkStartsReadingAndRetainsTheSignatureTraversal() {
        assertThat(page.locator("#es-id-document-navigation-link")).hasAttribute("href", "/#es-id-page-text_1");
        page.locator("#es-id-document-navigation-link").focus();
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-page-text_1")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-page-link")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-page-text_2")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-document-signature-link")).isFocused();
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
        page.keyboard().press("Enter");
        assertEquals(2, ((Number) page.evaluate("window.bottomRightPage")).intValue());
    }

    @Test
    void documentTraversalThenEnterUsesLastPageAndFocusesSignatureMode() {
        startReading();
        assertThat(page.locator("#es-id-page-text_1")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-page-link")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-page-text_2")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-document-signature-link")).isFocused();
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
        page.keyboard().press("Enter");
        assertEquals(2, ((Number) page.evaluate("window.bottomRightPage")).intValue());
        assertThat(page.locator("#certType-imageStamp")).isFocused();
        page.keyboard().press("ArrowRight");
        assertThat(page.locator("#certType-openPkiCert")).isFocused();
        assertThat(page.locator("#certType-openPkiCert")).isChecked();
        assertThat(page.locator("#certType-nexuCert")).isDisabled();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-signature-panel-submit-bottom")).isFocused();
        page.keyboard().press("Shift+Tab");
        assertThat(page.locator("#certType-openPkiCert")).isFocused();
        page.keyboard().press("Shift+Tab");
        assertThat(page.locator("#es-id-document-signature-link")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#certType-openPkiCert")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-signature-panel-submit-bottom")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-after-submit")).isFocused();
    }

    @Test
    void directKeyboardInsertionKeepsNormalPositionAndShiftTabReturnsToAdd() {
        page.keyboard().press("Enter");
        assertEquals(0, ((Number) page.evaluate("window.bottomRightPage")).intValue());
        assertThat(page.locator("#es-id-cross_0")).isFocused();
        page.keyboard().press("Shift+Tab");
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-signature-panel-submit")).isFocused();
    }

    @Test
    void slotInsertionFocusesAvailableSubmitAndDoesNotMoveTheSignature() {
        page.evaluate("window.useSlot = true; document.getElementById('es-id-signature-panel-submit-bottom').hidden = true");
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-signature-panel-submit")).isFocused();
        assertEquals(0, ((Number) page.evaluate("window.bottomRightPage")).intValue());
    }

    @Test
    void pointerInsertionAfterReadingDoesNotUseAutomaticPositionOrStealFocus() {
        readDocument();
        page.locator("#es-id-add-sign-button").click();
        assertEquals(0, ((Number) page.evaluate("window.bottomRightPage")).intValue());
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
    }

    @Test
    void backwardsTraversalCancelsAutomaticPositionAndDocumentRemainsReachable() {
        startReading();
        page.keyboard().press("Shift+Tab");
        assertThat(page.locator("#es-id-signature-panel-submit")).isFocused();
        page.keyboard().press("Shift+Tab");
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
        page.keyboard().press("Enter");
        assertEquals(0, ((Number) page.evaluate("window.bottomRightPage")).intValue());
    }

    @Test
    void touchInsertionKeepsTheNormalPosition() {
        page.setViewportSize(390, 844);
        page.locator("#es-id-add-sign-button").tap();
        assertEquals(0, ((Number) page.evaluate("window.bottomRightPage")).intValue());
        assertThat(page.locator("#es-id-cross_0")).not().isFocused();
    }

    @Test
    void unavailableInsertionStaysFocusableAndDoesNotInsertAgain() {
        page.keyboard().press("Enter");
        page.evaluate("document.getElementById('es-id-add-sign-button').setAttribute('aria-disabled', 'true')");
        page.keyboard().press("Shift+Tab");
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
        page.keyboard().press("Enter");
        assertEquals(1, ((Number) page.evaluate("window.placed")).intValue());
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-signature-panel-submit")).isFocused();
    }

    @Test
    void plainPdfPagesNeedOnlyOneTabAndKeepTheirReadableText() {
        page.locator("#es-id-page-link").evaluate("element => element.remove()");
        startReading();
        assertThat(page.locator("#es-id-page-text_1")).isFocused();
        assertEquals(null, page.locator("#es-id-page-text_1").getAttribute("role"));
        assertThat(page.locator("#es-id-page-text_1")).hasAttribute("aria-describedby", "es-id-document-keyboard-help");
        assertEquals(null, page.locator("#es-id-page-text_2").getAttribute("aria-describedby"));
        String accessiblePage = page.locator("#es-id-page-text_1").ariaSnapshot();
        assertTrue(accessiblePage.contains("Keyboard page 1"));
        assertFalse(accessiblePage.contains("document-keyboard-help"));
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-page-text_2")).isFocused();
        assertThat(page.locator("#es-id-page_2 .textLayer")).containsText("Keyboard page 2");
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-document-signature-link")).isFocused();
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
        page.keyboard().press("Enter");
        assertThat(page.locator("#certType-imageStamp")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-signature-panel-submit-bottom")).isFocused();
    }

    @Test
    void pdfProgressDoesNotQueueEveryPageForTheScreenReader() {
        assertThat(page.locator("#es-id-pdf-progress-bar")).hasAttribute("aria-hidden", "true");
        assertThat(page.locator("#es-id-pdf-loading-status")).hasText("ready");
        assertThat(page.locator("#es-id-pdf")).hasAttribute("aria-busy", "false");
        page.evaluate("""
            async () => {
                const status = document.getElementById('es-id-pdf-loading-status');
                window.loadingAnnouncements = [];
                const observer = new MutationObserver(() => loadingAnnouncements.push(status.textContent));
                observer.observe(status, {childList: true});
                viewer.progressController.startProgress();
                await new Promise(requestAnimationFrame);
                viewer.progressController.startProgress();
                for (let number = 1; number <= viewer.numPages; number++) {
                    viewer.renderedPages = number;
                    viewer.progressController.updateRenderProgress();
                    await new Promise(requestAnimationFrame);
                }
                viewer.progressController.stopProgress();
                await new Promise(requestAnimationFrame);
                observer.disconnect();
            }
            """);
        assertEquals(List.of("loading", "ready"), page.evaluate("loadingAnnouncements"));
        assertEquals(false, page.evaluate("document.getElementById('es-id-pdf-progress-bar').classList.contains('es-progress-visible')"));
        assertThat(page.locator("#es-id-pdf")).hasAttribute("aria-busy", "false");
    }

    @Test
    void manualPlacementKeepsToolsAndEscapeReturnsToValidationThenModes() {
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-cross_0")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-sign-drop_0")).isFocused();
        page.keyboard().press("Escape");
        assertThat(page.locator("#es-id-signature-panel-submit-bottom")).isFocused();
        page.keyboard().press("Shift+Tab");
        assertThat(page.locator("#certType-imageStamp")).isFocused();
        page.keyboard().press("ArrowRight");
        assertThat(page.locator("#certType-openPkiCert")).isFocused();
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-signature-panel-submit-bottom")).isFocused();
    }

    @ParameterizedTest
    @ValueSource(strings = {"#es-id-document-navigation-link"})
    void delayedTextLayerIsRenderedOnceAndReceivesFocusWhenReady(String linkSelector) {
        page.evaluate("""
            () => {
                document.getElementById('es-id-page-text_1').remove();
                viewer.textLayerPageNums.delete(1);
                const Builder = pdfjsViewer.TextLayerBuilder;
                window.textLayerBuilds = 0;
                globalThis.pdfjsViewer = {...pdfjsViewer, TextLayerBuilder: class extends Builder {
                    async render(options) {
                        window.textLayerBuilds++;
                        await new Promise(resolve => window.releaseTextLayer = resolve);
                        return super.render(options);
                    }
                }};
                viewer.rendererController.ensureTextLayer(1);
            }
            """);
        page.locator(linkSelector).focus();
        page.keyboard().press("Enter");
        page.evaluate("releaseTextLayer()");
        assertThat(page.locator("#es-id-page-text_1")).isFocused();
        assertEquals(1, ((Number) page.evaluate("textLayerBuilds")).intValue());
    }

    @Test
    void readingPagesDoesNotScrollTheWorkspaceOrItsAncestors() {
        page.evaluate("""
            () => {
                document.getElementById('es-id-page-link').remove();
                document.body.style.margin = '0';
                document.body.style.overflow = 'hidden';
                const header = document.createElement('div');
                header.id = 'es-id-keyboard-test-header';
                header.style.height = '80px';
                document.body.prepend(header);
                const workspace = document.getElementById('es-id-workspace');
                workspace.style.height = 'calc(100vh - 80px)';
                const toolbar = document.getElementById('es-id-nav-tools');
                window.scrollTo(0, 0);
                window.workspaceTop = workspace.getBoundingClientRect().top;
                window.toolbarTop = toolbar.getBoundingClientRect().top;
            }
            """);
        startReading();
        assertThat(page.locator("#es-id-page-text_1")).isFocused();
        assertEquals(true, page.evaluate("document.getElementById('es-id-workspace').getBoundingClientRect().top === workspaceTop"));
        assertEquals(0, ((Number) page.evaluate("document.getElementById('es-id-workspace').scrollTop")).intValue());
        assertEquals(0, ((Number) page.evaluate("window.scrollY")).intValue());
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-page-text_2")).isFocused();
        page.waitForFunction("() => document.getElementById('es-id-workspace-pdf').scrollTop > 0");
        assertEquals(true, page.evaluate("document.getElementById('es-id-nav-tools').getBoundingClientRect().top === toolbarTop"));
        assertEquals(0, ((Number) page.evaluate("document.getElementById('es-id-workspace').scrollTop")).intValue());
        assertEquals(0, ((Number) page.evaluate("window.scrollY")).intValue());
        page.keyboard().press("Shift+Tab");
        assertThat(page.locator("#es-id-page-text_1")).isFocused();
        page.waitForFunction("() => document.getElementById('es-id-workspace-pdf').scrollTop < document.getElementById('es-id-page_2').offsetTop");
        assertEquals(true, page.evaluate("document.getElementById('es-id-nav-tools').getBoundingClientRect().top === toolbarTop"));
    }

    private byte[] pdfFixture() throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (int number = 1; number <= 2; number++) {
                PDPage pdfPage = new PDPage();
                document.addPage(pdfPage);
                try (PDPageContentStream content = new PDPageContentStream(document, pdfPage)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 14);
                    content.newLineAtOffset(40, 700);
                    content.showText("Keyboard page " + number);
                    content.endText();
                }
            }
            document.save(output);
            return output.toByteArray();
        }
    }

    @Test
    void nativeScrollReplacesPendingAnimationAndKeepsWindowStill() {
        page.evaluate("""
                () => {
                    viewer.animateScrollToPosition(viewer.navigationController.getPageRelativeTop(2));
                    viewer.animateScrollToPosition(120);
                }
                """);
        page.waitForFunction("() => viewer.navigationController.scrollFrame == null");
        assertEquals(120, ((Number) page.evaluate("document.getElementById('es-id-workspace-pdf').scrollTop")).intValue());
        assertEquals(0, ((Number) page.evaluate("window.scrollY")).intValue());
        page.evaluate("() => { viewer.animateScrollToPosition(500); viewer.navigationController.scrollToPosition(40); }");
        page.waitForCondition(() -> ((Number) page.evaluate("document.getElementById('es-id-workspace-pdf').scrollTop")).intValue() == 40);
        assertEquals(null, page.evaluate("viewer.navigationController.scrollFrame"));
        assertEquals(true, page.evaluate("viewer.pdfDiv instanceof HTMLElement"));
    }

    private void startReading() {
        page.locator("#es-id-document-navigation-link").focus();
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-page-text_1")).isFocused();
        page.waitForFunction("() => viewer.navigationController.scrollFrame == null");
    }

    private void readDocument() {
        startReading();
        page.keyboard().press("Tab");
        page.keyboard().press("Tab");
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-document-signature-link")).isFocused();
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-add-sign-button")).isFocused();
    }

    private String signatureModeChoices() {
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
        Context context = new Context(Locale.ENGLISH);
        context.setVariable("signWiths", List.of(SignWith.imageStamp, SignWith.nexuCert, SignWith.openPkiCert));
        context.setVariable("signWithLevels", Map.of(SignWith.imageStamp, List.of(SignLevel.simple),
                SignWith.nexuCert, List.of(SignLevel.advanced), SignWith.openPkiCert, List.of(SignLevel.advanced)));
        context.setVariable("sealCertOK", false);
        context.setVariable("expiredSignWiths", Set.of());
        String html = engine.process("fragments/signatures/sign-validation-modal", Set.of("#es-id-signature-mode-choices"), context);
        org.jsoup.nodes.Document document = Jsoup.parse(html);
        document.getElementById("certType-imageStamp").attr("checked", "checked");
        return document.getElementById("es-id-signature-mode-choices").outerHtml();
    }

    private String fixture(String handler) throws Exception {
        String template = Files.readString(Path.of("src/main/resources/templates/user/signrequests/includes/workspace.html"));
        String progress = template.substring(template.indexOf("    <div id=\"es-id-pdf-progress-bar\""), template.indexOf("    <form id=\"es-id-sign-form\""));
        org.jsoup.nodes.Document tools = Jsoup.parse(Files.readString(
                Path.of("src/main/resources/templates/user/signrequests/includes/tools.html")));
        Element addButton = tools.getElementById("es-id-add-sign-button").clone().empty().text("Add");
        Element toolbar = tools.getElementById("es-id-nav-tools").clone().empty().appendChild(addButton);
        toolbar.prependChild(tools.getElementById("es-id-document-navigation-link").clone()
                .attr("href", "/#es-id-page-text_1").text("Read the document"));
        toolbar.appendChild(tools.getElementById("es-id-signature-panel-submit").clone().empty().text("Submit"));
        Element signatureLink = Jsoup.parse(template).getElementById("es-id-document-signature-link").clone()
                .removeAttr("th:href").removeAttr("th:if").removeAttr("th:text")
                .attr("href", "/#es-id-add-sign-button").text("Continue to signature");
        for (Element element : toolbar.getAllElements()) {
            element.attributes().asList().stream().filter(attribute -> attribute.getKey().startsWith("th:"))
                    .forEach(attribute -> element.removeAttr(attribute.getKey()));
        }
        String html = """
            <!DOCTYPE html><html lang="fr"><head><title>Signature keyboard navigation</title></head><body>
            <link rel="stylesheet" href="/vendor/bootstrap/dist/css/bootstrap.min.css">
            <link rel="stylesheet" href="/css/layout.css">
            <link rel="stylesheet" href="/vendor/pdfjs-dist/legacy/web/pdf_viewer.css">
            <script src="/vendor/konva/konva.min.js"></script><script src="/vendor/@tarekraafat/autocomplete.js/dist/autoComplete.min.js"></script><script src="/js/modules/utils/PlacementInteractions.js"></script><script src="/js/modules/utils/Autocomplete.js"></script>

            <span id="es-skip-target" class="visually-hidden" tabindex="-1"></span>
            <main id="es-id-workspace" class="es-main-content es-signrequest-main-content es-layout-viewport d-flex flex-column" style="height: calc(100vh - 52px); padding-top: 0">
            <!--sign-toolbar-->
            <span id="es-id-add-sign-keyboard-help" hidden></span>
            <span id="es-id-document-keyboard-help" class="visually-hidden">Escape to leave the pages and continue to signature.</span>
            <span id="es-id-placement-keyboard-label" hidden>Position signature</span>
            <span id="es-id-placement-keyboard-help" hidden>Use arrows to move the signature. Escape finishes placement.</span>
            <span id="es-id-sign-keyboard-status" hidden data-slot="slot" data-last-page="last"></span>
            <span id="es-id-page-count" hidden></span><span id="es-id-zoom" hidden></span><input id="es-id-page-num" type="hidden">
            <div id="es-id-workspace-pdf" style="min-height: 0; flex: 1 1 0; overflow: auto">
            <!--pdf-progress-->
            <div id="es-id-pdf">
                <div id="es-id-cross_0" class="es-cross" tabindex="-1"><div id="es-id-default-tools_0"><button id="es-id-sign-drop_0">Tool</button></div></div>
            </div>
            <!--signature-link-->
            </div>
            <!--signature-mode-choices-->
            <button id="es-id-signature-panel-submit-bottom">Submit</button>
            <button id="es-id-after-submit">Next</button>
            </main>
            <script src="/js/customs/pdf-compatibility.js"></script>
            <script type="module">
            import {layoutSize, layoutPosition, setStyles} from '/js/modules/utils/DomGeometry.js';
            import {SignKeyboardNavigation, focusSignatureSubmit} from '/navigation.js';
            import {SignToolbar} from '/toolbar.js';
            import {PdfViewer} from '/js/modules/utils/PdfViewer.js';
            try {
            await import('/js/modules/bootstrap/PdfJsBootstrap.js');
            await window.esupPdfCompatibility.ready;
            const loadingStatus = document.getElementById('es-id-pdf-loading-status');
            loadingStatus.dataset.loading = 'loading';
            loadingStatus.dataset.complete = 'ready';
            loadingStatus.dataset.page = 'page {0}/{1}';
            const viewer = window.viewer = new PdfViewer('/document.pdf', true, false, 1, null, [], true, {autoStart: false});
            const workspace = {
                pdfViewer: viewer,
                signPlacementController: {
                    getPlacedSignatureCount: () => window.placed,
                    lockSigns: () => signature.lock()
                }
            };
            window.keyboardNavigation = new SignKeyboardNavigation(workspace);
            const rendered = new Promise((resolve, reject) => {
                viewer.addEventListener('renderComplete', resolve);
                viewer.addEventListener('renderFailed', reject);
            });
            await viewer.loadDocumentWhenReady();
            await rendered;
            await viewer.textLayerRenderPromise;
            const link = document.createElement('a');
            link.id = 'es-id-page-link';
            link.href = '#';
            link.textContent = 'Link';
            document.getElementById('es-id-page_1').append(link);
            window.bottomRightPage = 0;
            window.placed = 0;
            const cross = document.getElementById('es-id-cross_0');
            const tools = document.getElementById('es-id-default-tools_0');
            let activeKeyboardPlacementId = null;
            let activeKeyboardPlacementController = null;
            const keyboardActions = ({
            """ + handler + """
            });
            const signature = window.signature = {
                cross,
                tools,
                lock() {
                    this.locked = true;
                    tools.hidden = true;
                    keyboardActions.deactivateKeyboardPlacement.call(this);
                },
                handleClipboardKeydown: () => false,
                isKeyboardPlacementActive() { return !this.locked; },
                positionBottomRight: number => window.bottomRightPage = number,
                getScrollContainer: () => document.getElementById('es-id-workspace-pdf'),
                scrollBy: amount => document.getElementById('es-id-workspace-pdf').scrollBy({top: amount}),
                dragStop: () => {}
            };
            document.addEventListener('keydown', event => keyboardActions.handleKeydown.call(signature, event));
            const add = document.getElementById('es-id-add-sign-button');
            const toolbar = window.toolbar = new SignToolbar({onAddSign: event => {
                const context = window.keyboardNavigation.insertionContext(event);
                window.placed++;
                signature.locked = false;
                tools.hidden = false;
                Object.assign(signature.cross.style, {position: 'absolute', left: '100px', top: '100px', width: '100px', height: '50px'});
                signature.signSpace = null;
                if (window.useSlot) signature.signSpace = {};
                window.keyboardNavigation.completeInsertion(signature, context);
            }});
            add.addEventListener('click', toolbar.bindings.find(binding => binding.selector === '#es-id-add-sign-button').handler);
            signature.locked = true;
            tools.hidden = true;
            document.body.classList.add('es-signrequest-page');
            toolbar.refreshAccessibility();
            document.dispatchEvent(new CustomEvent('es-signrequest-workspace-ready'));
            window.keyboardReady = true;
            } catch (error) {
                window.keyboardFailure = String(error);
                throw error;
            }
            </script>
            """;
        return html.replace("<!--pdf-progress-->", progress).replace("<!--sign-toolbar-->", toolbar.outerHtml())
                .replace("<!--signature-link-->", signatureLink.outerHtml())
                .replace("<!--signature-mode-choices-->", signatureModeChoices());
    }
}
