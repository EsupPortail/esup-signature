package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.BoundingBox;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;

class JqueryIntermediateMigrationBrowserIT {

    private Playwright playwright;
    private Browser browser;
    private Page page;
    private final List<String> errors = new ArrayList<>();
    private final List<String> acknowledgements = new ArrayList<>();
    private boolean failAcknowledgement;

    @BeforeEach
    void setup() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
        page = browser.newPage();
        page.onPageError(errors::add);
    }

    @AfterEach
    void cleanup() {
        try {
            assertEquals(List.of(), errors);
            assertEquals("undefined", page.evaluate("typeof window.$"));
            assertEquals("undefined", page.evaluate("typeof window.jQuery"));
        } finally {
            browser.close();
            playwright.close();
        }
    }

    @ParameterizedTest
    @CsvSource({"Home2Help,false,home2Help", "SignRequestHelp,false,signRequestHelp",
            "SignRequestHelp,true,signRequestHelp", "UserParamsHelp,false,userSettingsHelp", "UserParamsHelp,true,userSettingsHelp"})
    void toursStartFromModalKeepTheirControlsAndAcknowledgeOnce(String name, boolean otp, String key) {
        open(helpMarkup());
        createTour(name, true, otp);
        page.evaluate("tour.autoStart()");
        assertThat(page.locator(".driver-popover")).hasCount(0);
        page.evaluate("bootstrap.Modal.getOrCreateInstance(document.getElementById('es-id-help-modal')).show()");
        assertThat(page.locator("#es-id-help-modal")).isVisible();
        page.locator("#es-id-help-start-button").click();
        assertThat(page.locator("#es-id-help-modal")).isHidden();
        assertThat(page.locator(".driver-popover")).isVisible();
        assertThat(page.locator(".driver-popover-next-btn")).hasClass(java.util.regex.Pattern.compile(".*btn-outline-dark.*"));
        assertThat(page.locator(".driver-popover-prev-btn")).isDisabled();
        page.locator(".driver-popover-next-btn").click();
        assertThat(page.locator(".driver-popover-description")).hasText("Step 2");
        page.evaluate("tour.driver.moveTo(tour.driver.getConfig().steps.length - 1)");
        page.locator(".driver-popover-done-btn").click();
        page.waitForCondition(() -> acknowledgements.size() == 1);
        page.evaluate("tour.markAsRead()");
        String prefix = "/user/users/mark-intro-as-read/";
        if (otp) {
            prefix = "/otp/users/mark-intro-as-read/";
        }
        assertEquals(List.of(prefix + key), acknowledgements);
        assertEquals("true", page.evaluate("key => JSON.parse(sessionStorage.getItem('uiMe')).uiParams[key]", key));
        assertEquals(true, page.evaluate("tour.doneTour"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Home2Help", "SignRequestHelp", "UserParamsHelp"})
    void toursKeepHtmlKeyboardStepNavigationAndReplay(String name) {
        open(helpMarkup());
        page.evaluate("""
                () => {
                    for (const template of document.querySelectorAll('template[id^=es-id-help-]')) {
                        template.innerHTML = '<strong>' + template.innerHTML + '</strong>';
                    }
                }
                """);
        createTour(name, false, false);
        page.evaluate("""
                tour.driver.setConfig({...tour.driver.getConfig(),
                    onHighlighted: () => { window.highlightedStep = tour.driver.getActiveIndex(); }
                })
                """);
        page.evaluate("tour.autoStart()");
        page.waitForFunction("() => window.highlightedStep === 0");
        assertThat(page.locator(".driver-popover-description strong")).hasText("Step 1");
        assertThat(page.locator(".driver-popover-close-btn")).hasAttribute("aria-label", "Close");
        page.keyboard().press("ArrowRight");
        assertThat(page.locator(".driver-popover-description strong")).hasText("Step 2");
        page.waitForFunction("() => window.highlightedStep === 1");
        assertThat(page.locator(".driver-popover-prev-btn")).isEnabled();
        page.keyboard().press("ArrowLeft");
        assertThat(page.locator(".driver-popover-description strong")).hasText("Step 1");
        page.waitForFunction("() => window.highlightedStep === 0");
        page.locator("#es-help-tour-steps button").nth(2).click();
        assertThat(page.locator(".driver-popover-description strong")).hasText("Step 3");
        assertThat(page.locator("#es-help-tour-steps [aria-current=step]")).hasAttribute("aria-label", "Step 3");
        page.waitForFunction("() => window.highlightedStep === 2");
        assertEquals(List.of(), acknowledgements);
        page.keyboard().press("Escape");
        assertThat(page.locator(".driver-popover")).hasCount(0);
        assertEquals(List.of(), acknowledgements);
        assertEquals(false, page.evaluate("tour.doneTour"));
        page.evaluate("tour.start()");
        assertThat(page.locator(".driver-popover-description strong")).hasText("Step 1");
        page.waitForFunction("() => window.highlightedStep === 0");
        page.locator(".driver-overlay").click(new Locator.ClickOptions()
                        .setPosition(16, page.viewportSize().height - 16));
        assertThat(page.locator(".driver-popover")).hasCount(0);
        assertEquals(List.of(), acknowledgements);
    }

    @ParameterizedTest
    @CsvSource({"Home2Help,false", "Home2Help,true", "SignRequestHelp,false", "SignRequestHelp,true",
            "UserParamsHelp,false", "UserParamsHelp,true"})
    void closingWithoutCompletingNeverAcknowledgesReading(String name, boolean lastStep) {
        open(helpMarkup());
        createTour(name, false, false);
        page.evaluate("tour.driver.setConfig({...tour.driver.getConfig(), animate: false})");
        for (String action : List.of("escape", "close", "overlay", "api")) {
            page.evaluate("""
                    lastStep => {
                        let index = 0;
                        if (lastStep) index = tour.driver.getConfig().steps.length - 1;
                        tour.driver.drive(index);
                    }
                    """, lastStep);
            assertThat(page.locator(".driver-popover")).isVisible();
            if (action.equals("escape")) {
                page.keyboard().press("Escape");
            } else if (action.equals("close")) {
                page.locator(".driver-popover-close-btn").click();
            } else if (action.equals("overlay")) {
                page.locator(".driver-overlay").click(new Locator.ClickOptions()
                        .setPosition(16, page.viewportSize().height - 16));
            } else {
                page.evaluate("tour.driver.destroy()");
            }
            try {
                assertThat(page.locator(".driver-popover")).hasCount(0);
            } catch (AssertionError error) {
                throw new AssertionError("Tour " + name + ", lastStep=" + lastStep + ", action=" + action, error);
            }
            assertEquals(List.of(), acknowledgements);
            assertEquals(false, page.evaluate("tour.doneTour"));
            assertEquals(false, page.evaluate("tour.introReadMarked"));
            assertEquals("{}", page.evaluate("JSON.stringify(JSON.parse(sessionStorage.getItem('uiMe')).uiParams)"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"Home2Help", "SignRequestHelp", "UserParamsHelp"})
    void unreadToursAutostartAndCompletionAcknowledgesOnlyOnce(String name) {
        open(helpMarkup());
        createTour(name, false, false);
        page.evaluate("tour.autoStart()");
        assertThat(page.locator(".driver-popover")).isVisible();
        page.evaluate("tour.driver.moveTo(tour.driver.getConfig().steps.length - 1)");
        assertThat(page.locator(".driver-popover-done-btn")).isVisible();
        page.locator(".driver-popover-done-btn").click();
        page.waitForCondition(() -> acknowledgements.size() == 1);
        assertThat(page.locator(".driver-popover")).hasCount(0);
        assertEquals(true, page.evaluate("tour.doneTour"));
    }

    @Test
    void localizedTemplatesRenderWithDriverAndKeepTheirHtmlContent() {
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
        Context context = new Context(Locale.FRENCH);
        context.setVariable("userDocumentationUrl", "/documentation");
        String templates = engine.process("fragments/widgets/help", Set.of("templates"), context);
        open(helpMarkup().replaceAll("(?s)<template\\b.*?</template>", "") + templates);
        createTour("Home2Help", false, false);
        page.evaluate("tour.autoStart()");
        assertThat(page.locator(".driver-popover-next-btn")).hasText("Suivant");
        assertThat(page.locator(".driver-popover-prev-btn")).hasText(translatedMessage("client.help.UserSettingsHelp.prev"));
        assertThat(page.locator(".driver-popover-close-btn")).hasAttribute("aria-label", "Fermer");
        assertThat(page.locator("#es-help-tour-steps")).hasAttribute("aria-label", "Étapes du parcours d’aide");
        assertFalse(page.locator(".driver-popover-description").textContent().contains("??"));
        assertThat(page.locator(".driver-popover-description h5")).hasCount(1);
        assertThat(page.locator(".driver-popover-description a")).hasAttribute("href", "/documentation");
        page.evaluate("tour.driver.destroy()");
    }

    @Test
    void settingsTourBlocksInteractionWithHighlightedControls() {
        open(helpMarkup());
        page.evaluate("""
                () => {
                    document.getElementById('es-settings-nav-preferences').innerHTML =
                        '<button id="es-test-help-target">Target</button>';
                    window.targetClicks = 0;
                    document.getElementById('es-test-help-target').addEventListener('click', () => targetClicks++);
                }
                """);
        createTour("UserParamsHelp", false, false);
        page.evaluate("tour.driver.drive(1)");
        assertThat(page.locator(".driver-popover-description")).hasText("Step 2");
        assertThat(page.locator("#es-settings-nav-preferences")).hasClass(java.util.regex.Pattern.compile(".*driver-no-interaction.*"));
        BoundingBox target = page.locator("#es-test-help-target").boundingBox();
        page.mouse().click(target.x + target.width / 2, target.y + target.height / 2);
        assertEquals(0, page.evaluate("targetClicks"));
        page.evaluate("tour.driver.destroy()");
    }

    @ParameterizedTest
    @CsvSource({"Home2Help,390", "Home2Help,1440", "SignRequestHelp,390", "SignRequestHelp,1440",
            "UserParamsHelp,390", "UserParamsHelp,1440"})
    void toursFitTheViewportAndCloseWithoutLeavingAnOverlay(String name, int width) {
        page.setViewportSize(width, 900);
        open(helpMarkup());
        page.evaluate("""
                () => {
                    for (const template of document.querySelectorAll('template[id$="-1-template"]')) {
                        template.innerHTML = 'Help content with a longer explanation. '.repeat(8);
                    }
                }
                """);
        createTour(name, false, false);
        page.evaluate("tour.autoStart()");
        assertThat(page.locator(".driver-popover")).isVisible();
        BoundingBox popover = page.locator(".driver-popover").boundingBox();
        assertTrue(popover.x >= 0);
        assertTrue(popover.x + popover.width <= width);
        assertTrue(popover.y >= 0);
        assertTrue(popover.y + popover.height <= 900);
        page.locator(".driver-popover-close-btn").click();
        assertThat(page.locator(".driver-popover")).hasCount(0);
        assertThat(page.locator(".driver-overlay")).hasCount(0);
        assertThat(page.locator(".driver-active-element")).hasCount(0);
        assertEquals(List.of(), acknowledgements);
        assertEquals(false, page.evaluate("tour.doneTour"));
    }

    @Test
    void settingsTourSkipsUnavailableSectionsAndPresentsHiddenNavigation() {
        open(helpMarkup());
        page.evaluate("""
                () => {
                    document.getElementById('es-settings-nav-delegations').remove();
                    document.getElementById('es-settings-nav-remplacement').remove();
                    document.getElementById('es-settings-nav-appareils').style.display = 'none';
                    sessionStorage.setItem('uiMe', JSON.stringify({uiParams: {userParamsHelp: 'true'}}));
                }
                """);
        createTour("UserParamsHelp", false, false);
        page.evaluate("tour.autoStart()");
        assertEquals(5, page.evaluate("tour.driver.getConfig().steps.length"));
        page.evaluate("tour.driver.moveTo(3)");
        assertThat(page.locator(".driver-popover-description")).hasText("Step 6");
        page.evaluate("tour.driver.moveTo(tour.driver.getConfig().steps.length - 1)");
        page.locator(".driver-popover-done-btn").click();
        page.waitForCondition(() -> acknowledgements.size() == 1);
        assertEquals(List.of("/user/users/mark-intro-as-read/userSettingsHelp"), acknowledgements);
    }

    @Test
    void signHelpSkipsHiddenEmptyAndMissingTargetsAndUsesVisibleFallbacks() {
        open(helpMarkup());
        page.evaluate("""
                () => {
                    document.getElementById('es-id-nav-tools').remove();
                    document.getElementById('es-id-sidebar').classList.add('d-none');
                    document.getElementById('es-id-sign-buttons').innerHTML = '  ';
                }
                """);
        createTour("SignRequestHelp", false, false);
        page.evaluate("tour.autoStart()");
        assertThat(page.locator("#es-help-tour-steps button")).hasCount(3);
        assertEquals(List.of("es-id-cross-tools_1", "es-id-cross_1"), page.evaluate("""
                () => tour.driver.getConfig().steps.slice(1).map(step => step.element.id)
                """));
        page.evaluate("tour.driver.destroy()");
    }

    @Test
    void failedHelpAcknowledgementRestoresCachedStateWithoutUnhandledError() {
        failAcknowledgement = true;
        open(helpMarkup());
        page.evaluate("sessionStorage.setItem('uiMe', JSON.stringify({uiParams: {signRequestHelp: 'false'}}))");
        createTour("SignRequestHelp", false, true);
        page.evaluate("tour.markAsRead()");
        page.waitForFunction("() => JSON.parse(sessionStorage.getItem('uiMe')).uiParams.signRequestHelp === 'false'");
        assertEquals(List.of("/otp/users/mark-intro-as-read/signRequestHelp"), acknowledgements);
    }

    @Test
    void signatureDrawingKeepsDataOnResizeAndStopsAllListenersAfterDestruction() {
        open("""
                <div id="es-id-sign-pad"><canvas id="es-test-canvas" style="width:400px;height:200px"></canvas>
                <span class="es-signature-pad-background">Hint</span></div>
                <span id="es-id-sign-pad-tip">Draw here</span><button id="es-id-erase">Clear</button>
                <input id="es-id-sign-image-base64"><input id="es-test-inline-image">
                """);
        createPad();
        draw();
        page.waitForFunction("() => document.getElementById('es-id-sign-image-base64').value.startsWith('data:image/png')");
        assertThat(page.locator("#es-id-sign-pad-tip")).isHidden();
        String data = (String) page.evaluate("JSON.stringify(pad.signaturePad.toData())");
        page.evaluate("document.getElementById('es-test-canvas').style.width = '500px'; window.dispatchEvent(new Event('resize'))");
        assertEquals(data, page.evaluate("JSON.stringify(pad.signaturePad.toData())"));
        assertFalse((Boolean) page.evaluate("pad.signaturePad.isEmpty()"));
        page.evaluate("pad.signImageBase64 = document.getElementById('es-test-inline-image'); pad.save()");
        assertTrue(((String) page.locator("#es-test-inline-image").inputValue()).startsWith("data:image/png"));
        page.locator("#es-id-erase").click();
        assertThat(page.locator("#es-test-inline-image")).hasValue("");
        assertThat(page.locator("#es-id-sign-pad-tip")).isVisible();
        assertTrue((Boolean) page.evaluate("pad.signaturePad.isEmpty()"));
        page.evaluate("""
                () => {
                    pad.destroy();
                    window.destroyedPadCalls = 0;
                    pad.startSignatureInteraction = () => window.destroyedPadCalls++;
                    pad.endSignatureInteraction = () => window.destroyedPadCalls++;
                    pad.cancelSignatureInteraction = () => window.destroyedPadCalls++;
                    pad.clear = () => window.destroyedPadCalls++;
                    const canvas = document.getElementById('es-test-canvas');
                    canvas.style.width = '600px';
                    window.dispatchEvent(new Event('resize'));
                    for (const name of ['pointerdown', 'pointerup', 'pointerleave', 'pointercancel']) {
                        canvas.dispatchEvent(new PointerEvent(name));
                    }
                }
                """);
        page.locator("#es-id-erase").click();
        assertEquals(0, page.evaluate("window.destroyedPadCalls"));
        assertEquals(500, page.evaluate("document.getElementById('es-test-canvas').width / Math.max(devicePixelRatio, 1)"));
        createPad();
        draw();
        assertFalse((Boolean) page.evaluate("pad.signaturePad.isEmpty()"));
    }

    @Test
    void loadedSignatureLocksDrawingAndClearRestoresTheCanvasAndNotifications() {
        open("""
                <div id="es-id-sign-pad"><canvas id="es-test-canvas" style="width:400px;height:200px"></canvas>
                <span class="es-signature-pad-background">Hint</span></div>
                <span id="es-id-sign-pad-tip">Draw here</span><button id="es-id-erase">Clear</button>
                <input id="es-id-sign-image-base64">
                """);
        createPad();
        page.evaluate("""
                () => {
                    window.padChanges = 0;
                    document.addEventListener('change', event => {
                        if (event.target.id === 'es-id-sign-image-base64') window.padChanges++;
                    });
                    pad.loadImage(document.getElementById('es-test-canvas').toDataURL());
                }
                """);
        assertTrue((Boolean) page.evaluate("pad.drawingLocked"));
        assertThat(page.locator("#es-test-canvas")).hasCSS("pointer-events", "none");
        assertTrue((Boolean) page.evaluate("pad.signaturePad.isEmpty()"));
        page.locator("#es-id-erase").click();
        assertFalse((Boolean) page.evaluate("pad.drawingLocked"));
        assertThat(page.locator("#es-test-canvas")).hasCSS("pointer-events", "auto");
        assertThat(page.locator("#es-id-sign-image-base64")).hasValue("");
        assertEquals(2, page.evaluate("window.padChanges"));
        draw();
        page.waitForFunction("() => document.getElementById('es-id-sign-image-base64').value.startsWith('data:image/png')");
    }

    private void createTour(String name, boolean done, boolean otp) {
        page.evaluate("""
                async options => {
                    const module = await import('/js/modules/help/' + options.name + '.js');
                    window.tour = new module[options.name](options.done, options.otp);
                }
                """, Map.of("name", name, "done", done, "otp", otp));
    }

    private void createPad() {
        page.evaluate("""
                async () => {
                    const {UserSignaturePad} = await import('/js/modules/ui/users/UserSignaturePad.js');
                    window.pad = new UserSignaturePad('es-test-canvas', 0.5, 2.5);
                }
                """);
    }

    private void draw() {
        BoundingBox bounds = page.locator("#es-test-canvas").boundingBox();
        page.mouse().move(bounds.x + 20, bounds.y + 40);
        page.mouse().down();
        page.mouse().move(bounds.x + 150, bounds.y + 80, new com.microsoft.playwright.Mouse.MoveOptions().setSteps(12));
        page.mouse().up();
    }

    private String helpMarkup() {
        StringBuilder html = new StringBuilder("""
                <div class="modal" id="es-id-help-modal" tabindex="-1"><div class="modal-dialog"><div class="modal-content">
                <button id="es-id-help-start-button">Start</button></div></div></div>
                <template id="es-id-icon-cross-template">Close</template>
                <template id="es-help-settings-next-template">Next</template>
                <template id="es-help-settings-prev-template">Previous</template>
                <template id="es-help-settings-done-template">Done</template>
                <template id="es-help-close-template">Close</template>
                <template id="es-help-steps-template">Help tour steps</template>
                <template id="es-help-step-template">Step {0}</template>
                <div id="sign-tools" class="d-none">Hidden</div><div id="cross"></div>
                """);
        for (String group : List.of("home2help", "signrequesthelp", "userparamshelp")) {
            for (int i = 1; i <= 11; i++) {
                html.append("<template id='es-id-help-").append(group).append('-').append(i).append("-template'>Step ")
                        .append(i).append("</template>");
            }
        }
        for (String id : List.of("es-id-header", "es-id-navbar-buttons", "es-id-user-buttons", "es-id-new-self-sign",
                "es-id-new-fast-sign", "es-id-start-wizard-custom-button", "es-id-all-modal-button", "newSignDemand",
                "es-id-shortcuts", "es-id-to-sign-list", "es-id-my-favorites", "es-id-nav-tools", "es-id-cross-tools_1",
                "es-id-sidebar", "es-id-cross_1", "es-id-sign-buttons", "es-id-my-signs", "es-id-vanilla-upload",
                "es-id-canvas", "es-id-key-form", "es-id-email-alert-frequency", "es-settings-nav-preferences", "es-settings-nav-delegations",
                "es-settings-nav-remplacement", "es-settings-nav-saisies", "es-settings-nav-appareils")) {
            html.append("<div id='").append(id).append("'>Target</div>");
        }
        return html.toString();
    }

    private void open(String content) {
        page.route("http://migration.test/**", route -> {
            String path = URI.create(route.request().url()).getPath();
            if (path.contains("/mark-intro-as-read/")) {
                assertEquals("POST", route.request().method());
                assertEquals("token", route.request().headers().get("x-csrf-token"));
                assertEquals("XMLHttpRequest", route.request().headers().get("x-requested-with"));
                acknowledgements.add(path);
                int status = 204;
                if (failAcknowledgement) {
                    status = 500;
                }
                route.fulfill(new Route.FulfillOptions().setStatus(status));
                return;
            }
            if (path.equals("/")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("""
                        <html><head><meta charset="utf-8"><meta name="_csrf" content="token"><meta name="_csrf_header" content="X-CSRF-TOKEN">
                        <link rel="stylesheet" href="/bootstrap.css"><link rel="stylesheet" href="/driver.css"><link rel="stylesheet" href="/css/overrides.css">
                        <script src="/bootstrap.js"></script><script src="/signature.js"></script>
                        <script>sessionStorage.setItem('uiMe', JSON.stringify({uiParams:{}}));</script>
                        </head><body>
                        """ + content + "</body></html>"));
                return;
            }
            String resource = "static" + path;
            switch (path) {
                case "/bootstrap.js" -> resource = "static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js";
                case "/bootstrap.css" -> resource = "static/vendor/bootstrap/dist/css/bootstrap.min.css";
                case "/driver.css" -> resource = "static/vendor/driver.js/dist/driver.css";
                case "/signature.js" -> resource = "static/vendor/signature_pad/dist/signature_pad.umd.js";
                default -> {
                }
            }
            String type = "text/javascript";
            if (path.endsWith(".css")) {
                type = "text/css";
            }
            route.fulfill(new Route.FulfillOptions().setContentType(type).setBody(resource(resource)));
        });
        page.navigate("http://migration.test/");
    }

    private String resource(String path) {
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalArgumentException(path);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
