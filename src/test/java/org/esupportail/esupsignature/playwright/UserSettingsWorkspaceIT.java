package org.esupportail.esupsignature.playwright;

import org.springframework.web.context.support.StaticWebApplicationContext;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.support.RequestContext;
import org.thymeleaf.spring6.context.webmvc.SpringWebMvcThymeleafRequestContext;
import org.esupportail.esupsignature.dto.page.user.share.UserShareViewDto;
import org.esupportail.esupsignature.entity.DssClientDevice;
import org.esupportail.esupsignature.dssclient.dto.DssClientDeviceDto;
import org.esupportail.esupsignature.entity.enums.DssClientDeviceStatus;
import org.esupportail.esupsignature.entity.enums.ShareType;
import org.thymeleaf.dialect.AbstractDialect;
import org.thymeleaf.dialect.IExpressionObjectDialect;
import org.thymeleaf.expression.IExpressionObjectFactory;
import org.thymeleaf.context.IExpressionContext;
import io.github.wimdeblauwe.htmx.spring.boot.thymeleaf.HtmxDialect;
import tools.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.WaitForSelectorState;
import nz.net.ultraq.thymeleaf.layoutdialect.LayoutDialect;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.UserType;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import org.thymeleaf.context.Context;
import org.esupportail.esupsignature.dto.ui.global.UiMessageDto;
import org.esupportail.esupsignature.dto.ui.global.CertificateDetailsDto;
import eu.europa.esig.dss.model.x509.CertificateToken;
import static org.mockito.Mockito.*;
import com.microsoft.playwright.options.BoundingBox;
import java.net.URI;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserSettingsWorkspaceIT {
    private ResourceBundleMessageSource messages;
    private static Playwright playwright;
    private static Browser browser;
    private Page page;
    private SpringTemplateEngine engine;
    private final List<String> errors = new ArrayList<>();
    private final Map<String, String> pages = new LinkedHashMap<>();
    private final List<String> operations = new ArrayList<>();
    private final List<String> operationContentTypes = new ArrayList<>();
    private final Map<String, Integer> reads = new HashMap<>();
    private boolean failOperation;
    private String signImagesJson = "[]";

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void stopBrowser() {
        browser.close();
        playwright.close();
    }

    @BeforeEach
    void setup() throws Exception {
        ClassLoaderTemplateResolver fixture = new ClassLoaderTemplateResolver();
        fixture.setPrefix("templates/fixtures/settings/");
        fixture.setSuffix(".html");
        fixture.setOrder(0);
        fixture.setCheckExistence(true);
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        resolver.setOrder(1);
        messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine = new SpringTemplateEngine();
        engine.setTemplateResolvers(Set.of(fixture, resolver));
        engine.setTemplateEngineMessageSource(messages);
        engine.addDialect(new LayoutDialect());
        engine.addDialect(new HtmxDialect(new ObjectMapper()));
        engine.addDialect(new HelpAuthorizationDialect());
        pages.put("/user/users", render("user/users/update", "settings"));
        pages.put("/user/users/sections/delegations", render("user/users/shares/list", "shares"));
        pages.put("/user/users/sections/remplacement", render("user/users/replace", "replace"));
        pages.put("/user/users/sections/saisies", render("user/users/properties", "properties"));
        pages.put("/user/users/sections/appareils", render("user/dss-client/index", "dss-client"));
        pages.put("/user/users/sections/appareils/list", pages.get("/user/users/sections/appareils"));
        page = browser.newPage();
        page.setDefaultNavigationTimeout(60_000);
        page.onPageError(errors::add);
        page.route("http://settings.test/**", route -> {
            String path = URI.create(route.request().url()).getPath();
            if (!route.request().method().equals("GET")) {
                operations.add(path + " " + route.request().postData());
                operationContentTypes.add(route.request().headerValue("Content-Type"));
                if (failOperation) {
                    route.fulfill(new Route.FulfillOptions().setStatus(500).setContentType("text/html").setBody(""));
                    return;
                }
                if (path.endsWith("/personal-properties")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(
                            "<div id='es-personal-properties-section'>Informations enregistrées</div>"));
                    return;
                }
                if (!"true".equals(route.request().headerValue("X-ES-Settings"))) {
                    route.fulfill(new Route.FulfillOptions().setStatus(400));
                    return;
                }
                if (path.endsWith("/view-cert")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(
                            certificateResult()));
                    return;
                }
                route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(
                        "<div id='es-settings-operation-result' class='text-body-secondary small' data-settings-result data-settings-success='true' data-settings-access-token='renewed-token'>Enregistré</div>"));
                return;
            }
            reads.merge(path, 1, Integer::sum);
            if (path.equals("/user/users/personal-properties/row")) {
                Context context = new Context(Locale.FRENCH);
                context.setVariable("rowId", "new-" + reads.get(path));
                route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(
                        engine.process("user/users/includes/personal-properties", Set.of("new-row"), context)));
                return;
            }
            if (pages.containsKey(path)) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(pages.get(path)));
                return;
            }
            try {
                String resource = "static" + path;
                if (path.startsWith("/vendor/")) resource = PlaywrightTestSupport.vendorResource(path);
                ClassPathResource file = new ClassPathResource(resource);
                if (!file.exists()) { route.fulfill(new Route.FulfillOptions().setStatus(404)); return; }
                if (path.endsWith(".woff2")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("font/woff2").setBodyBytes(file.getContentAsByteArray()));
                    return;
                }
                String type = "text/javascript";
                if (path.endsWith(".css")) type = "text/css";
                String body = file.getContentAsString(java.nio.charset.StandardCharsets.UTF_8)
                        .replace("@resource.version@", PlaywrightTestSupport.resourceVersion()).replace("__resource.version__", PlaywrightTestSupport.resourceVersion());
                route.fulfill(new Route.FulfillOptions().setContentType(type).setBody(body));
            } catch (Exception exception) {
                route.fulfill(new Route.FulfillOptions().setStatus(404));
            }
        });
    }

    @AfterEach
    void closePage() {
        if (page != null) {
            try {
                assertEquals("undefined", page.evaluate("typeof window.jQuery"));
                assertEquals("undefined", page.evaluate("typeof window.$"));
                assertTrue(errors.isEmpty(), errors.toString());
            } finally {
                page.context().close();
            }
        }
    }

    @Test
    void directDevicesLinkNeverDisplaysPreferences() {
        page.addInitScript("""
                window.preferencesWasVisible = false;
                window.settingsHashes = [];
                new MutationObserver(() => {
                    const panel = document.getElementById('es-settings-panel-preferences');
                    if (panel && !panel.hidden && panel.getBoundingClientRect().height > 0) {
                        window.preferencesWasVisible = true;
                    }
                    if (location.hash) window.settingsHashes.push(location.hash);
                }).observe(document, {subtree: true, childList: true, attributes: true});
                """);
        page.navigate("http://settings.test/user/users#appareils");
        assertThat(page.locator("#es-settings-panel-appareils")).isVisible();
        assertThat(page.locator("#es-settings-panel-preferences")).isHidden();
        assertThat(page.locator("#es-id-user-settings-breadcrumb-title")).hasText(
                messages.getMessage("settings.workspace.devices", null, Locale.FRENCH));
        assertEquals("20px", page.locator("#es-id-breadcrumb .fi-rr-user")
                .evaluate("element => getComputedStyle(element, '::before').fontSize"));
        assertEquals("flex", page.locator("#es-id-breadcrumb .breadcrumb-item").first()
                .evaluate("element => getComputedStyle(element).display"));
        assertEquals("10px", page.locator("#es-id-breadcrumb a[href='/user/users#preferences']")
                .evaluate("element => getComputedStyle(element).paddingLeft"));
        assertEquals("32px", page.locator("#es-id-breadcrumb .es-breadcrumb-title")
                .evaluate("element => getComputedStyle(element).height"));
        assertEquals(false, page.evaluate("window.preferencesWasVisible"));
        assertEquals(false, page.evaluate("window.settingsHashes.includes('#preferences')"));
        assertEquals(0, reads.getOrDefault("/user/users/sections/preferences", 0));
        select("preferences");
        assertThat(page.locator("#es-settings-panel-preferences")).isVisible();
        assertEquals(0, reads.getOrDefault("/user/users/sections/preferences", 0));
    }

    private void open() {
        page.setViewportSize(1440, 900);
        page.navigate("http://settings.test/user/users");
        page.waitForFunction("() => window.userUi?.dirtyIndicator != null");
        page.evaluate("() => {window.originalSidebar = document.getElementById('es-id-sidebar'); window.originalPreferences = document.getElementById('es-settings-panel-preferences');}");
    }

    private void waitForModalShown(String id) {
        page.waitForFunction("""
                id => {
                    const modal = bootstrap.Modal.getInstance(document.getElementById(id));
                    return modal != null && modal._isShown && !modal._isTransitioning;
                }
                """, id);
    }

    private void select(String section) {
        page.locator("#es-settings-nav-" + section).click();
        assertThat(page.locator("#es-settings-panel-" + section)).isVisible();
        assertThat(page).hasURL("http://settings.test/user/users#" + section);
    }

    @Test
    void emptySettingsPanelsDoNotInventScrollableRegionFailures() throws Exception {
        open();
        page.addStyleTag(new Page.AddStyleTagOptions().setUrl("http://settings.test/css/accessibility.css"));
        page.evaluate("() => document.documentElement.setAttribute('data-es-high-contrast', '')");
        String[] sections = new String[]{"delegations", "delegations", "appareils"};
        String[] targets = new String[]{"es-settings-delegations-list", "es-settings-delegations-list", "es-settings-dss-client-index-container-2"};
        int[] widths = new int[]{390, 320, 320};
        for (int index = 0; index < sections.length; index++) {
            page.setViewportSize(1440, 900);
            select(sections[index]);
            page.setViewportSize(widths[index], 844);
            page.evaluate("() => document.fonts.ready.then(() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve))))");
            String axeDirectory = "static/vendor/axe-core/";
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(new ClassPathResource(axeDirectory + "axe.min.js")
                    .getContentAsString(java.nio.charset.StandardCharsets.UTF_8)));
            com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
            JsonNode raw = objectMapper.valueToTree(page.evaluate("""
                    async () => await axe.run(document, {runOnly: {type: 'rule', values: ['scrollable-region-focusable']}})
                    """));
            JsonNode resolved = AccessibilityAuditProbes.resolveScrollableRegions(page, raw);
            if ("delegations".equals(sections[index])) {
                assertThat(page.locator("#es-id-no-user-shares")).isVisible();
                assertThat(page.locator("#" + targets[index] + " table")).hasCount(0);
                assertEquals(true, page.locator("#" + targets[index]).evaluate(
                        "e => e.scrollWidth <= e.clientWidth && e.scrollHeight <= e.clientHeight"));
            }
            assertTrue(raw.path("violations").isEmpty(), raw.toString());
            assertTrue(raw.path("incomplete").isEmpty(), raw.toString());
            assertTrue(raw.path("inapplicable").toString().contains("scrollable-region-focusable"), raw.toString());
            assertEquals(raw, resolved);

        }
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void skipLinkReachesMainBeforeAndAfterSectionNavigation() {
        for (int width : List.of(320, 390, 1440)) {
            page.setViewportSize(width, 900);
            page.navigate("http://settings.test/user/users");
            page.waitForFunction("() => window.userUi?.dirtyIndicator != null");
            page.keyboard().press("Tab");
            assertThat(page.locator("#es-skip-link")).isFocused();
            assertThat(page.locator("#es-skip-link")).hasCSS("clip", "auto");
            page.keyboard().press("Enter");
            assertThat(page.locator("#es-skip-target")).isFocused();
            page.keyboard().press("Tab");
            assertTrue((Boolean) page.evaluate("() => document.activeElement.closest('main') != null"));
            if (width < 1200) {
                page.locator("#es-settings-menu-toggle").click();
            }
            select("saisies");
            if (width < 1200) {
                assertThat(page.locator("#es-settings-menu-toggle")).isFocused();
            } else {
                assertThat(page.locator("#es-settings-heading-saisies")).isFocused();
            }
            page.locator("#es-skip-link").focus();
            page.keyboard().press("Enter");
            assertThat(page.locator("#es-skip-target")).isFocused();
            assertThat(page.locator("#es-settings-panel-saisies")).isVisible();
            assertThat(page).hasURL("http://settings.test/user/users#saisies");
            assertThat(page.locator("#es-settings-panel-preferences")).isHidden();
        }
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void signatureCanvasKeepsItsNormalSizeAndItsPlaceholderIsPaintedAboveTheCanvas() throws Exception {
        open();
        for (int width : List.of(2048, 1600, 1440)) {
            page.setViewportSize(width, 1100);
            assertThat(page.locator("#es-id-sign-pad-tip")).isVisible();
        }
        java.awt.image.BufferedImage screenshot = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(
                page.locator("#es-id-sign-pad").screenshot()));
        int textPixels = 0;
        for (int y = 10; y < screenshot.getHeight() - 10; y++) {
            for (int x = 10; x < screenshot.getWidth() - 10; x++) {
                java.awt.Color pixel = new java.awt.Color(screenshot.getRGB(x, y));
                if (pixel.getRed() < 245 && pixel.getGreen() < 245 && pixel.getBlue() < 245) textPixels++;
            }
        }
        assertTrue(textPixels > 100, "The signature hint must be painted above the white canvas");
        BoundingBox canvas = page.locator("#es-id-canvas").boundingBox();
        page.mouse().move(canvas.x + 20, canvas.y + 20);
        page.mouse().down();
        page.mouse().move(canvas.x + 100, canvas.y + 50, new com.microsoft.playwright.Mouse.MoveOptions().setSteps(8));
        page.mouse().up();
        assertThat(page.locator("#es-id-sign-pad-tip")).isHidden();
        page.locator("#es-id-erase").click();
        assertThat(page.locator("#es-id-sign-pad-tip")).isVisible();
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void signatureEditorIsOpenAndKeepsDrawingAndUploadDraftsAcrossSections() {
        open();
        assertThat(page.locator("#es-settings-signature-tools-toggle")).hasCount(0);
        assertThat(page.locator("#es-id-draw-pane")).isVisible();
        assertThat(page.locator("#es-id-preview-tab, #es-id-preview-pane")).hasCount(0);
        assertThat(page.locator("#es-id-sign-tabs button")).hasCount(2);
        assertThat(page.locator("#es-id-existing-tab, #es-id-existing-pane")).hasCount(0);
        page.setViewportSize(2048, 1100);
        assertEquals(true, page.evaluate("""
                () => {
                    const gallery = document.getElementById('es-id-signature-gallery').getBoundingClientRect();
                    const editor = document.getElementById('es-id-signature-tools').getBoundingClientRect();
                    return gallery.top >= editor.bottom && Math.abs(gallery.width - editor.width) <= 1;
                }
                """));
        BoundingBox canvas = page.locator("#es-id-canvas").boundingBox();
        page.mouse().move(canvas.x + 30, canvas.y + 35);
        page.mouse().down();
        page.mouse().move(canvas.x + 140, canvas.y + 70, new com.microsoft.playwright.Mouse.MoveOptions().setSteps(10));
        page.mouse().up();
        page.waitForFunction("() => !window.userUi.userSignaturePad.signaturePad.isEmpty()");
        String drawing = (String) page.evaluate("() => JSON.stringify(window.userUi.userSignaturePad.signaturePad.toData())");
        String image = (String) page.evaluate("() => document.getElementById('es-id-canvas').toDataURL().split(',')[1]");
        assertThat(page.locator("#es-id-signature-gallery #es-id-my-signs")).isVisible();
        assertThat(page.locator("#es-id-signature-gallery .es-signature-default-choice")).hasCount(2);
        assertThat(page.locator("#es-id-signature-gallery table")).hasCount(0);
        assertThat(page.locator("#es-settings-signature-carousel .carousel-item.active")).hasCount(1);
        assertThat(page.locator("#es-id-existing-signatures-label, #es-id-existing-signatures-preference-help")).hasCount(0);
        assertThat(page.locator("#es-settings-signature-carousel .carousel-item")).hasCount(1);
        assertThat(page.locator("#es-settings-signature-carousel .carousel-control-next")).isHidden();
        assertEquals(List.of("/user/users/set-default-sign-image/999998", "/user/users/set-default-sign-image/999997"),
                page.locator("#es-settings-signature-carousel .es-signature-default-choice").evaluateAll("buttons => buttons.map(button => button.getAttribute('formaction'))"));
        select("delegations");
        select("preferences");
        assertThat(page.locator("#es-id-signature-gallery")).isVisible();
        page.locator("#es-id-upload-tab").click();
        select("delegations");
        select("preferences");
        assertThat(page.locator("#es-id-upload-pane")).isVisible();
        page.locator("#es-id-draw-tab").click();
        assertEquals(drawing, page.evaluate("() => JSON.stringify(window.userUi.userSignaturePad.signaturePad.toData())"));
        page.locator("#es-id-upload-tab").click();
        page.locator("#es-id-vanilla-upload").setInputFiles(new com.microsoft.playwright.options.FilePayload(
                "signature.png", "image/png", java.util.Base64.getDecoder().decode(image)));
        page.waitForFunction("() => Boolean(window.userUi.userSignatureCrop.signImageBase64)");
        select("saisies");
        select("preferences");
        assertThat(page.locator("#es-id-upload-pane")).isVisible();
        assertThat(page.locator("#es-id-vanilla-upload")).hasValue("C:\\fakepath\\signature.png");
        assertEquals(true, page.evaluate("() => Boolean(window.userUi.userSignatureCrop.signImageBase64)"));
        page.locator("#es-id-draw-tab").click();
        assertThat(page.locator("#es-id-sign-pad")).isVisible();
        assertThat(page.locator("#es-id-sign-pad")).hasClass(java.util.regex.Pattern.compile(".*opacity-50.*"));
        page.locator("#es-id-upload-tab").click();
        page.locator("#es-id-reset-upload").click();
        assertThat(page.locator("#es-id-vanilla-upload")).hasValue("");
        page.locator("#es-id-draw-tab").click();
        page.setViewportSize(390, 844);
        assertThat(page.locator("#es-id-canvas")).isVisible();
        assertThat(page.locator("#es-id-signature-gallery")).isVisible();
        assertEquals(true, page.evaluate("() => document.getElementById('es-id-signature-tools').getBoundingClientRect().bottom <= document.getElementById('es-id-signature-gallery').getBoundingClientRect().top"));
        assertEquals(true, page.locator("#es-id-sign-tabs-content").evaluate("editor => editor.scrollWidth <= editor.clientWidth"));
        assertEquals(1, reads.get("/user/users"));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void settingsCarouselKeepsAStableHeightAndRefreshesPreferenceAndDeleteActionsWithoutReload() {
        pages.put("/user/users", render("user/users/update", "settings", true));
        open();
        page.locator("#es-id-return-to-home-after-sign").uncheck();
        assertThat(page.locator("#es-settings-signature-carousel .carousel-item")).hasCount(2);
        assertThat(page.locator("#es-settings-signature-carousel .carousel-item.active .es-signature-default-choice")).hasCount(4);
        assertEquals(List.of("/user/users/set-default-sign-image/999998", "/user/users/set-default-sign-image/999997", "/user/users/set-default-sign-image/0", "/user/users/set-default-sign-image/1"),
                page.locator("#es-settings-signature-carousel .carousel-item.active .es-signature-default-choice").evaluateAll("buttons => buttons.map(button => button.getAttribute('formaction'))"));
        page.locator("#es-settings-signature-carousel .carousel-control-next").click();
        assertThat(page.locator("#es-settings-signature-slide-1")).hasClass(java.util.regex.Pattern.compile(".*active.*"));
        assertThat(page.locator("#es-settings-signature-slide-1 .es-signature-default-choice")).hasCount(4);
        page.locator("#es-settings-signature-carousel .carousel-control-prev").click();
        assertThat(page.locator("#es-settings-signature-slide-0")).hasClass(java.util.regex.Pattern.compile(".*active.*"));
        page.locator("#es-settings-signature-card-0 .es-signature-default-choice").click();
        assertThat(page.locator("#es-settings-feedback")).hasText("Enregistré");
        assertTrue(operations.stream().anyMatch(value -> value.startsWith("/user/users/set-default-sign-image/0")));
        page.locator("#deleteSign_101").click();
        page.locator(".bootbox-accept").click();
        page.waitForCondition(() -> operations.stream().anyMatch(value -> value.startsWith("/user/users/delete-sign/101")));
        Context context = new Context(Locale.FRENCH);
        context.setVariable("ids", List.of(102L));
        context.setVariable("userType", "user");
        context.setVariable("defaultImage", 999997);
        String gallery = engine.process("user/users/includes/signature-settings", Set.of("carousel"), context);
        page.evaluate("() => window.previousCarousel = document.getElementById('es-settings-signature-carousel')");
        page.evaluate("""
                gallery => document.dispatchEvent(new CustomEvent('uiMeLoaded', {detail: {
                    user: {userType: 'ldap', defaultSignImageNumber: 999997},
                    fragments: {'es-id-user-settings-signatures-body': gallery}
                }}))
                """, gallery);
        assertThat(page.locator("#deleteSign_101")).hasCount(0);
        assertThat(page.locator("#es-settings-signature-carousel .carousel-item")).hasCount(1);
        assertEquals(true, page.evaluate("() => bootstrap.Carousel.getInstance(window.previousCarousel) == null"));
        assertThat(page.locator("#es-id-return-to-home-after-sign")).not().isChecked();
        assertThat(page.locator("#es-settings-dirty-status")).isVisible();
        assertEquals(1, reads.get("/user/users"));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void settingsCarouselFitsSmallScreensAndUsesFilledStarsAndBorderlessDeleteButtons() {
        page.route("**/ws-secure/ui/signatures/**", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("image/svg+xml")
                .setBody("<svg xmlns='http://www.w3.org/2000/svg' width='150' height='75'></svg>")));
        pages.put("/user/users", render("user/users/update", "settings", true));
        open();
        for (int width : List.of(320, 390, 768)) {
            page.setViewportSize(width, 844);
            assertEquals(true, page.locator("#es-settings-signature-carousel").evaluate("""
                    carousel => {
                        const bounds = carousel.getBoundingClientRect();
                        return [...carousel.querySelectorAll('.carousel-item.active img, .carousel-item.active button')]
                            .every(element => {
                                const box = element.getBoundingClientRect();
                                return box.width > 0 && box.left >= bounds.left && box.right <= bounds.right;
                            });
                    }
                    """));
        }
        page.setViewportSize(390, 844);
        assertThat(page.locator("#es-settings-signature-carousel [aria-current='true']")).hasCount(1);
        assertThat(page.locator("#es-settings-signature-carousel [aria-current='false']")).hasCount(7);
        for (Locator button : page.locator("#es-settings-signature-carousel .carousel-item.active .delete-sign-btn").all()) {
            button.click(new Locator.ClickOptions().setTrial(true));
        }
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void settingsMobileSignatureUsesTheInlineEditorAndSurvivesNavigation() {
        open();
        page.route("**/user/users/mobile-sign/generate-token", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("application/json").setBody("{\"token\":\"mobile-test\",\"qrcodeUrl\":\"/qr-test.png\"}")));
        String image = (String) page.evaluate("() => document.getElementById('es-id-canvas').toDataURL()");
        page.route("**/public/mobile-sign/mobile-test/status", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("application/json").setBody("{\"valid\":true,\"previewAvailable\":true,\"previewTimestamp\":1}")));
        page.route("**/public/mobile-sign/mobile-test/preview", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("application/json").setBody("{\"success\":true,\"signatureSource\":\"draw\",\"signImageBase64\":\"" + image + "\"}")));
        page.evaluate("() => document.fonts.ready");
        page.locator("#es-id-generate-signature-qrcode-btn").scrollIntoViewIfNeeded();
        BoundingBox drawingMethods = page.locator("#es-id-sign-drawing-methods").boundingBox();
        BoundingBox canvasBeforeQr = page.locator("#es-id-canvas").boundingBox();
        assertThat(page.locator("#es-id-draw-on-mobile-btn")).isHidden();
        page.locator("#es-id-generate-signature-qrcode-btn").click();
        assertThat(page.locator("#es-id-generate-signature-qrcode-btn")).isHidden();
        assertThat(page.locator("#es-id-draw-on-mobile-btn")).isVisible();
        assertThat(page.locator("#es-id-draw-on-mobile-btn")).hasText(messages.getMessage("userSettings.regenerateSignatureQrcode", null, Locale.FRENCH));
        page.locator("#es-id-draw-on-mobile-btn").click();
        assertThat(page.locator("#es-id-sign-request-qrcode-image")).hasAttribute("src", "/qr-test.png");
        assertThat(page.locator("#es-id-mobile-sign-modal")).hasCount(0);
        BoundingBox afterQr = page.locator("#es-id-sign-drawing-methods").boundingBox();
        BoundingBox canvasAfterQr = page.locator("#es-id-canvas").boundingBox();
        assertEquals(drawingMethods.x, afterQr.x, 1);
        assertEquals(drawingMethods.y, afterQr.y, 1);
        assertEquals(drawingMethods.width, afterQr.width, 1);
        assertEquals(drawingMethods.height, afterQr.height, 1);
        assertEquals(canvasBeforeQr.x, canvasAfterQr.x, 1);
        assertEquals(canvasBeforeQr.y, canvasAfterQr.y, 1);
        assertEquals(canvasBeforeQr.width, canvasAfterQr.width, 1);
        assertEquals(canvasBeforeQr.height, canvasAfterQr.height, 1);
        assertThat(page.locator("#es-id-mobile-sign-token")).hasValue("mobile-test");
        assertThat(page.locator("#es-id-sign-image-base64")).hasValue(image);
        assertEquals(true, page.evaluate("() => window.userUi.userSignaturePad.drawingLocked"));
        select("delegations");
        select("preferences");
        assertThat(page.locator("#es-id-sign-request-qrcode-image")).hasAttribute("src", "/qr-test.png");
        assertThat(page.locator("#es-id-sign-image-base64")).hasValue(image);
        assertThat(page.locator("#es-settings-save-icon")).hasClass(java.util.regex.Pattern.compile(".*es-form-dirty-indicator.*"));
        assertThat(page.locator("#es-settings-save")).not().hasClass(java.util.regex.Pattern.compile(".*es-form-dirty-indicator.*"));
        assertThat(page.locator("#es-id-alert-user-signature-images-settings #es-settings-signature-save")).isVisible();
        failOperation = true;
        page.locator("#es-settings-signature-save").click();
        assertThat(page.locator("#es-settings-feedback")).hasText(messages.getMessage("settings.workspace.error", null, Locale.FRENCH));
        assertThat(page.locator("#es-id-sign-image-base64")).hasValue(image);
        assertThat(page.locator("#es-id-mobile-sign-token")).hasValue("mobile-test");
        assertThat(page.locator("#es-settings-signature-save")).isVisible();
        failOperation = false;
        page.locator("#es-settings-signature-save").click();
        assertThat(page.locator("#es-settings-feedback")).hasText("Enregistré");
        assertThat(page.locator("#es-settings-signature-save")).isHidden();
        assertThat(page.locator("#es-id-sign-request-qrcode-image")).isHidden();
        assertEquals(1, reads.get("/user/users"));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void signatureDialogUsesTheSharedEditorAndSelectsPredefinedImagesWithoutReload() {
        pages.put("/signature-editor", render("signature-editor", "settings"));
        page.route("**/ws-secure/ui/signatures/default-paraphe", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("image/png").setBodyBytes(java.util.Base64.getDecoder().decode(
                        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a9uoAAAAASUVORK5CYII="))));
        page.route("**/user/users/mobile-sign/generate-token", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("application/json").setBody("{\"token\":\"mobile-test\",\"qrcodeUrl\":\"/qr-test.png\"}")));
        page.route("**/public/mobile-sign/mobile-test/status", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("application/json").setBody("{\"valid\":true}")));
        page.route("**/ws-secure/ui/profile", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("application/json").setBody("{\"id\":1,\"firstname\":\"Camille\",\"name\":\"Martin\",\"signImageIds\":[],\"signImages\":[]}")));
        page.navigate("http://settings.test/signature-editor");
        assertThat(page.locator("#es-id-draw-pane")).isVisible();
        assertThat(page.locator("#es-id-preview-tab, #es-id-preview-pane")).hasCount(0);
        assertThat(page.locator("#es-id-sign-tabs button")).hasCount(2);
        assertThat(page.locator("#es-id-modal-signatures-container input[name='signatureChoice']")).hasCount(2);
        assertEquals(true, page.evaluate("""
                () => {
                    const gallery = document.getElementById('es-id-signature-gallery').getBoundingClientRect();
                    const editor = document.getElementById('es-id-signature-tools').getBoundingClientRect();
                    return gallery.top >= editor.bottom && Math.abs(gallery.width - editor.width) <= 1;
                }
                """));
        assertThat(page.locator("#es-id-modal-signatures-container .delete-sign-btn")).hasCount(0);
        assertThat(page.locator("#es-id-signature-gallery")).isVisible();
        assertThat(page.locator("#es-id-draw-pane")).isVisible();
        page.locator("#es-id-modal-signatures-container input[value='999997']").check();
        page.locator("#saveButton").click();
        page.waitForFunction("() => window.selectedSignature === 999997");
        assertThat(page.locator("#es-id-add-sign-image")).isHidden();
        assertEquals(1, reads.get("/signature-editor"));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void panelsAndDraftsSurviveNavigationAndHistory() {
        open();
        page.locator("#es-id-return-to-home-after-sign").uncheck();
        for (String section : List.of("delegations", "remplacement", "saisies", "appareils", "preferences")) {
            select(section);
            assertThat(page.locator("#es-id-float-buttons [data-settings-action]:visible")).hasCount(5);
            assertEquals(true, page.evaluate("() => window.originalSidebar === document.getElementById('es-id-sidebar')"));
            assertEquals(true, page.evaluate("() => {const ids=[...document.querySelectorAll('[id]')].map(e=>e.id);return ids.length===new Set(ids).size;}"));
        }
        assertEquals(true, page.evaluate("() => window.originalPreferences === document.getElementById('es-settings-panel-preferences')"));
        assertThat(page.locator("#es-id-return-to-home-after-sign")).not().isChecked();
        assertThat(page.locator("#es-settings-dirty-status")).isVisible();
        page.goBack();
        assertThat(page.locator("#es-settings-panel-appareils")).isVisible();
        page.goForward();
        assertThat(page.locator("#es-settings-panel-preferences")).isVisible();
        assertThat(page.locator("#es-id-return-to-home-after-sign")).not().isChecked();
        assertEquals(1, reads.get("/user/users/sections/delegations"));
        assertEquals(1, reads.get("/user/users"));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void sectionLoadErrorsAreReportedInsideTheActionsContainer() {
        pages.remove("/user/users/sections/delegations");
        open();
        page.locator("#es-settings-nav-delegations").click();
        assertThat(page.locator("#es-settings-feedback")).hasText(messages.getMessage("settings.workspace.error", null, Locale.FRENCH));
        assertThat(page.locator("#es-settings-actions-container > #es-settings-feedback")).hasCount(1);
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void sectionHeadingsExposeActionsToAddEachItem() {
        open();

        select("delegations");
        assertThat(page.locator("#es-settings-add-delegation")).hasText(messages.getMessage("signButtons.addDelegation", null, Locale.FRENCH));
        page.locator("#es-settings-add-delegation").click();
        assertThat(page.locator("#es-id-new-share-modal")).isVisible();
        page.locator("#es-id-new-share-modal .btn-close").click();

        select("remplacement");
        assertThat(page.locator("#es-settings-add-replacement")).hasText(messages.getMessage("settings.workspace.configureReplacement", null, Locale.FRENCH));
        page.locator("#es-settings-add-replacement").click();
        assertThat(page.locator("#es-id-new-replace-modal")).isVisible();
        page.locator("#es-id-new-replace-modal .btn-close").click();

        select("appareils");
        assertThat(page.locator("#es-settings-add-device")).hasText(messages.getMessage("dssClientSettings.pairClient", null, Locale.FRENCH));
        page.locator("#es-settings-add-device").click();
        assertThat(page.locator("#es-id-dss-client-pairing-modal")).isVisible();
        page.locator("#es-id-dss-client-pairing-modal .btn-close").click();
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void saveFeedbackIsVisibleAndAccessibleInTheActionDrawer() {
        for (int width : List.of(1920, 390, 320)) {
            open();
            page.setViewportSize(width, 900);
            assertThat(page.locator("#es-settings-actions-container > #es-settings-feedback")).hasCount(1);
            page.locator("#es-id-return-to-home-after-sign").uncheck();
            for (boolean failure : List.of(true, false)) {
                failOperation = failure;
                if (width < 1200) {
                    page.locator("#es-settings-actions-toggle").click();
                    assertThat(page.locator("#es-id-float-buttons")).hasClass(java.util.regex.Pattern.compile(".*\\bshow\\b.*"));
                }
                page.locator("#es-settings-save").click();
                String expected = "Enregistré";
                if (failure) {
                    expected = "Le chargement de la rubrique a échoué. Veuillez réessayer.";
                }
                assertThat(page.locator("#es-settings-feedback")).hasText(expected);
                if (width < 1200) {
                    assertThat(page.locator("#es-id-float-buttons")).hasClass(java.util.regex.Pattern.compile(".*\\bshow\\b.*"));
                }
                assertThat(page.locator("#es-settings-feedback")).isVisible();
                assertThat(page.locator("#es-settings-feedback")).hasAttribute("role", "status");
                assertThat(page.locator("#es-settings-feedback")).hasAttribute("aria-live", "polite");
                String accessible = page.locator("#es-settings-feedback").ariaSnapshot();
                assertTrue(accessible.contains(expected));
                assertEquals(true, page.locator("#es-settings-feedback").evaluate("""
                        element => {
                            const bounds = element.getBoundingClientRect();
                            return bounds.top >= 0 && bounds.bottom <= innerHeight
                                && bounds.left >= 0 && bounds.right <= innerWidth;
                        }
                        """));
                if (width < 1200) {
                    page.locator("#es-settings-actions-header .btn-close").click();
                }
            }
        }
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void operationResultMatchesDirtyStatusAndFadesWhenSettingsChange() {
        open();
        page.locator("#es-settings-save").click();
        Locator result = page.locator("#es-settings-operation-result");
        assertThat(result).isVisible();
        assertThat(result).hasClass(java.util.regex.Pattern.compile(".*\\btext-body-secondary\\b.*"));
        assertThat(result).hasClass(java.util.regex.Pattern.compile(".*\\bsmall\\b.*"));
        assertThat(result).hasClass(java.util.regex.Pattern.compile(".*\\bfade\\b.*"));
        assertThat(result).hasClass(java.util.regex.Pattern.compile(".*\\bshow\\b.*"));

        Locator preference = page.locator("#es-id-return-to-home-after-sign");
        if (preference.isChecked()) {
            preference.uncheck();
        } else {
            preference.check();
        }
        result.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.DETACHED));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void operationResultAutomaticallyDisappearsAfterFiveSeconds() {
        open();
        page.locator("#es-settings-save").click();
        page.locator("#es-settings-operation-result").waitFor(
                new Locator.WaitForOptions().setState(WaitForSelectorState.DETACHED).setTimeout(7000));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void settingsNavigationExposesItsFiveLinksAsAListOnDesktopAndMobile() {
        open();
        for (int width : List.of(1920, 390, 320)) {
            page.setViewportSize(width, 900);
            if (width < 1200) {
                page.locator("#es-settings-menu-toggle").click();
                assertThat(page.locator("#es-id-sidebar")).hasClass(java.util.regex.Pattern.compile(".*\\bshow\\b.*"));
            }
            assertThat(page.locator("#es-settings-navigation-list")).isVisible();
            assertThat(page.locator("#es-settings-navigation-list > li > a[data-settings-section]")).hasCount(5);
            assertEquals("UL", page.locator("#es-settings-navigation-list").evaluate("element => element.tagName"));
            String accessible = page.locator("#es-settings-navigation-list").ariaSnapshot();
            assertTrue(accessible.contains("list:"));
            assertEquals(5L, accessible.lines().filter(line -> line.contains("listitem:")).count());
            page.locator("#es-settings-nav-delegations").focus();
            page.keyboard().press("Enter");
            assertThat(page.locator("#es-settings-heading-delegations h1")).hasText(messages.getMessage("sidebar.user.delegations", null, Locale.FRENCH));
            assertThat(page.locator("#es-settings-nav-delegations")).hasAttribute("aria-current", "page");
            if (width < 1200) {
                assertThat(page.locator("#es-id-sidebar")).isHidden();
            }
        }
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void savesPreferencesWithoutReloadAndKeepsThemDirtyOnFailure() {
        open();
        assertThat(page.locator("#es-settings-signature-save")).isHidden();
        assertThat(page.locator("[data-settings-preferences-save]:visible")).hasCount(0);
        BoundingBox signatureBefore = page.locator("#es-id-sign-image-form").boundingBox();
        page.locator("#es-id-return-to-home-after-sign").uncheck();
        assertThat(page.locator("#es-settings-signature-save")).isHidden();
        assertThat(page.locator("#es-settings-signature-save")).hasClass(java.util.regex.Pattern.compile(".*btn-success.*"));
        BoundingBox signatureAfter = page.locator("#es-id-sign-image-form").boundingBox();
        assertEquals(signatureBefore.y, signatureAfter.y, 1);
        assertEquals(signatureBefore.height, signatureAfter.height, 1);
        for (String id : List.of("es-settings-general-save", "es-settings-signature-save", "es-settings-signature-parameters-save", "es-settings-electronic-signature-save")) {
            if (page.locator("#" + id).count() > 0) {
                if (id.equals("es-settings-general-save")) {
                    assertThat(page.locator("#" + id)).isVisible();
                } else {
                    assertThat(page.locator("#" + id)).isHidden();
                }
                assertThat(page.locator("#" + id)).hasClass(java.util.regex.Pattern.compile(".*btn-success.*"));
            }
        }
        page.locator("#es-id-return-to-home-after-sign").check();
        assertThat(page.locator("[data-settings-preferences-save]:visible")).hasCount(0);
        page.locator("#es-id-return-to-home-after-sign").uncheck();
        page.locator("#es-id-sign-request-params").evaluate("element => { element.value = JSON.stringify({addExtra: false}); element.dispatchEvent(new Event('input', {bubbles: true})); }");
        assertThat(page.locator("#es-settings-signature-parameters-save")).isVisible();
        assertThat(page.locator("#es-settings-signature-save")).isHidden();
        failOperation = true;
        page.locator("#es-settings-general-save").click();
        assertThat(page.locator("#es-settings-feedback")).hasText(messages.getMessage("settings.workspace.error", null, Locale.FRENCH));
        assertThat(page.locator("#es-settings-dirty-status")).isVisible();
        assertThat(page.locator("#es-id-return-to-home-after-sign")).not().isChecked();
        failOperation = false;
        page.locator("#es-settings-general-save").click();
        assertThat(page.locator("#es-settings-feedback")).hasText("Enregistré");
        assertThat(page.locator("#es-settings-dirty-status")).isHidden();
        assertThat(page.locator("[data-settings-preferences-save]:visible")).hasCount(0);
        assertEquals(1, reads.get("/user/users"));
        assertEquals(2, operations.size());
        assertTrue(operations.getLast().contains("saveSignRequestParams"));
        assertEquals(true, page.evaluate("() => window.originalPreferences === document.getElementById('es-settings-panel-preferences')"));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void favoritePreviewUsesNativeElementsDisposesOldListenersAndKeepsTheSaveContract() {
        String previewImage = page.evaluate("""
                () => {
                    const canvas = document.createElement('canvas');
                    canvas.width = 200;
                    canvas.height = 100;
                    return canvas.toDataURL('image/png').split(',')[1];
                }
                """).toString();
        signImagesJson = "[\"" + previewImage + "\"]";
        pages.put("/user/users", render("user/users/update", "settings"));
        open();
        for (int attempt = 0; attempt < 3; attempt++) {
            page.locator("#es-id-save-sign-request-params-no").check();
            assertThat(page.locator("#es-id-cross_user-preview")).hasCount(1);
            assertEquals(true, page.evaluate("() => userUi.signRequestParams.cross instanceof HTMLElement && userUi.signRequestParams.canvas instanceof HTMLElement"));
            page.evaluate("() => window.retiredPreview = userUi.signRequestParams");
            page.locator("#es-id-save-sign-request-params-yes").check();
            assertThat(page.locator("#es-id-cross_user-preview")).hasCount(0);
            assertThat(page.locator("#es-id-pdf .es-placement-transformer")).hasCount(0);
            assertEquals(true, page.evaluate("() => retiredPreview.abortController.signal.aborted"));
        }
        page.locator("#es-id-save-sign-request-params-no").check();
        page.evaluate("() => window.retiredWidth = retiredPreview.lastWidth");
        page.setViewportSize(1180, 900);
        page.waitForFunction("() => userUi.signRequestParams.lastWidth === 1180");
        assertEquals(true, page.evaluate("() => retiredPreview.lastWidth === retiredWidth"));
        assertThat(page.locator("#es-id-cross_user-preview")).hasCount(1);
        if (!Boolean.TRUE.equals(page.evaluate("() => userUi.signRequestParams.isExtraText"))) {
            page.locator("#es-id-extra-text_user-preview").click();
        }
        page.locator("#es-id-text-extra_user-preview").fill("Une fonction & une signature");
        assertEquals("Une fonction & une signature", page.evaluate("() => userUi.signRequestParams.extraText"));
        page.locator("#es-settings-mobile-save").click();
        page.waitForCondition(() -> !operations.isEmpty());
        String operation = operations.getLast();
        assertTrue(operation.startsWith("/user/users "), operation);
        assertTrue(operationContentTypes.getLast().startsWith("multipart/form-data;"));
        assertEquals(true, page.evaluate("""
                async request => {
                    const form = await new Response(request.body, {headers: {'Content-Type': request.contentType}}).formData();
                    const params = JSON.parse(form.get('signRequestParamsJsonString'));
                    return form.get('saveSignRequestParams') === 'false'
                        && params.extraText === 'Une fonction & une signature'
                        && params.xPos === 0 && params.yPos === 0 && params.signPageNumber === 1
                        && params.addImage === true && params.isExtraText === true
                        && !('cross' in params) && !('abortController' in params);
                }
                """, Map.of("body", operation.substring(operation.indexOf(' ') + 1), "contentType", operationContentTypes.getLast())));
    }

    @Test
    void nativeAlertFrequencyChangesPreserveTheWeeklyAndDailyControls() {
        open();
        page.locator("#es-id-email-alert-frequency-id").selectOption("weekly");
        assertThat(page.locator("#es-id-email-alert-day-div")).isVisible();
        assertThat(page.locator("#es-id-email-alert-hour-div")).isHidden();
        page.locator("#es-id-email-alert-frequency-id").selectOption("daily");
        assertThat(page.locator("#es-id-email-alert-day-div")).isHidden();
        assertThat(page.locator("#es-id-email-alert-hour-div")).isVisible();
        page.locator("#es-id-email-alert-frequency-id").selectOption("");
        assertThat(page.locator("#es-id-email-alert-day-div")).isHidden();
        assertThat(page.locator("#es-id-email-alert-hour-div")).isHidden();
    }

    @Test
    void otherOperationsPreservePreferencesAndModalDrafts() throws Exception {
        pages.put("/user/users/sections/appareils", render("user/dss-client/index", "dss-client", true));
        pages.put("/user/users/sections/appareils/list", pages.get("/user/users/sections/appareils"));
        open();
        page.locator("#es-id-return-to-home-after-sign").uncheck();
        select("delegations");
        page.locator("#es-settings-primary-delegations").click();
        page.locator("#es-id-begin-date").fill("2027-01-20T09:30");
        page.locator("#es-id-new-share-modal .btn-close").click();
        select("remplacement");
        page.locator("#es-settings-primary-remplacement").click();
        page.locator("#es-replacement-select-users").evaluate("e => {e.add(new Option('Alex', 'alex@example.org', true, true));}");
        page.locator("#es-replacement-begin-date").fill("2027-02-01T08:00");
        failOperation = true;
        page.locator("#es-id-replace-modal-form [type=submit]").click();
        assertThat(page.locator("#es-id-new-replace-modal-error")).isVisible();
        assertThat(page.locator("#es-replacement-begin-date")).hasValue("2027-02-01T08:00");
        failOperation = false;
        page.locator("#es-id-replace-modal-form [type=submit]").click();
        assertThat(page.locator("#es-settings-feedback")).hasText("Enregistré");
        assertThat(page.locator("#es-id-new-replace-modal")).isHidden();
        select("appareils");
        page.locator(".js-dss-client-revoke").click();
        assertThat(page.locator("#es-settings-feedback")).hasText("Enregistré");
        select("delegations");
        page.locator("#es-settings-primary-delegations").click();
        assertThat(page.locator("#es-id-begin-date")).hasValue("2027-01-20T09:30");
        page.locator("#es-id-new-share-modal .btn-close").click();
        select("preferences");
        assertThat(page.locator("#es-id-return-to-home-after-sign")).not().isChecked();
        assertThat(page.locator("#es-settings-dirty-status")).isVisible();
        assertEquals(1, reads.get("/user/users"));
        assertTrue(operations.stream().anyMatch(value -> value.startsWith("/user/users/replace/update")));
        assertTrue(operations.stream().anyMatch(value -> value.startsWith("/user/users/devices/12345678-test/revoke")));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void mobilePreferencesUseTheFullWidthAndKeepSavingAccessible() {
        open();
        for (int width : List.of(320, 390, 576, 767)) {
            page.setViewportSize(width, 900);
            assertThat(page.locator("#es-settings-mobile-save-bar")).isHidden();
            assertEquals(true, page.evaluate("""
                    () => {
                        const panel = document.getElementById('es-settings-panel-preferences');
                        return true
                            && panel.scrollWidth <= panel.clientWidth
                            && document.documentElement.scrollWidth <= innerWidth;
                    }
                    """));
            page.locator("#es-id-return-to-home-after-sign").uncheck();
            assertThat(page.locator("#es-settings-mobile-save-bar")).isVisible();
            assertThat(page.locator("#es-settings-general-save")).isHidden();
            page.locator("#es-settings-panel-preferences").evaluate("element => element.scrollTop = element.scrollHeight");
            assertThat(page.locator("#es-settings-mobile-save")).isInViewport();
            page.locator("#es-settings-mobile-save").click();
            assertThat(page.locator("#es-settings-mobile-save-bar")).isHidden();
            page.locator("#es-settings-actions-header .btn-close").click();
            page.locator("#es-settings-panel-preferences").evaluate("element => element.scrollTop = 0");
            page.locator("#es-id-return-to-home-after-sign").check();
            page.locator("#es-settings-mobile-save").click();
            assertThat(page.locator("#es-settings-mobile-save-bar")).isHidden();
            page.locator("#es-settings-actions-header .btn-close").click();
        }
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void actionsStayOnRightAndMobileUsesAnActionDrawer() {
        open();
        page.locator("#es-settings-save").click(new Locator.ClickOptions().setTrial(true));
        for (int width : List.of(320, 390)) {
            page.setViewportSize(width, 900);
            page.locator("#es-settings-actions-toggle").click();
            assertThat(page.locator("#es-settings-save")).isVisible();
            page.locator("#es-settings-actions-header .btn-close").click();
            assertThat(page.locator("#es-id-float-buttons")).isHidden();
            assertEquals(true, page.evaluate("() => document.documentElement.scrollWidth <= innerWidth"));
        }
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void directSectionLinksLoadInsideTheSamePage() {
        page.navigate("http://settings.test/user/users#appareils");
        assertThat(page.locator("#es-settings-panel-appareils")).isVisible();
        assertEquals(1, reads.get("/user/users"));
        assertEquals(1, reads.get("/user/users/sections/appareils"));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void emptyDelegationsAndDevicesUseTheReplacementEmptyStateLayout() {
        open();
        select("delegations");
        assertThat(page.locator("#es-id-no-user-shares")).hasAttribute("class", "es-section p-4 text-center");
        assertThat(page.locator("#es-id-no-user-shares i")).isVisible();
        assertThat(page.locator("#es-id-no-user-shares h2")).hasText(messages.getMessage("settings.workspace.shares.none", null, Locale.FRENCH));
        assertThat(page.locator("#es-id-no-user-shares p")).hasText(messages.getMessage("settings.workspace.shares.empty", null, Locale.FRENCH));
        assertThat(page.locator("#es-settings-delegations-list table")).hasCount(0);

        select("appareils");
        assertThat(page.locator("#es-id-no-dss-client-devices")).hasAttribute("class", "es-section p-4 text-center");
        assertThat(page.locator("#es-id-no-dss-client-devices i")).isVisible();
        assertThat(page.locator("#es-id-no-dss-client-devices h2")).hasText(messages.getMessage("dssClientSettings.noClient", null, Locale.FRENCH));
        assertThat(page.locator("#es-settings-device-list table")).hasCount(0);
    }

    @Test
    void savedDelegationDoesNotBlockLeavingThePage() {
        open();
        select("delegations");
        page.locator("#es-settings-primary-delegations").click();
        page.locator("#es-id-select-target").selectOption("all");
        page.locator("#check-sign").check();
        page.locator("#es-id-select-users").evaluate("e => e.add(new Option('Alex', 'alex@example.org', true, true))");
        assertEquals(true, page.evaluate("() => !window.dispatchEvent(new Event('beforeunload', {cancelable: true}))"));
        page.locator("#es-id-submit-share").click();
        assertThat(page.locator("#es-id-new-share-modal")).isHidden();
        assertThat(page.locator("#es-settings-panel-delegations .es-form-dirty-indicator")).hasCount(0);
        assertEquals(true, page.evaluate("() => window.dispatchEvent(new Event('beforeunload', {cancelable: true}))"));
        page.locator("#es-settings-primary-delegations").click();
        page.locator("#es-id-force-transmit-emails").check();
        assertEquals(true, page.evaluate("() => !window.dispatchEvent(new Event('beforeunload', {cancelable: true}))"));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void delegationAndMemorizedEntryOperationsRefreshOnlyTheirLists() throws Exception {
        pages.put("/user/users/sections/delegations", render("user/users/shares/list", "shares", true));
        pages.put("/user/users/sections/saisies", render("user/users/properties", "properties", true));
        open();
        page.locator("#es-id-return-to-home-after-sign").uncheck();
        select("delegations");
        page.locator("[data-bs-target='#modal-warning11']").click();
        waitForModalShown("modal-warning11");
        page.locator("#es-share-delete-form-11 [type=submit]").click();
        assertThat(page.locator("#modal-warning11")).isHidden();
        page.locator("#es-settings-primary-delegations").click();
        waitForModalShown("es-id-new-share-modal");
        page.locator("#es-id-select-target").selectOption("all");
        page.locator("#check-sign").check();
        page.locator("#es-id-select-users").evaluate("e => e.add(new Option('Alex', 'alex@example.org', true, true))");
        page.evaluate("""
                () => {
                    window.resetTargetChanges = [];
                    document.addEventListener('change', event => {
                        if (event.target.id === 'es-id-select-target') window.resetTargetChanges.push(event.target.value);
                    });
                }
                """);
        page.locator("#es-id-submit-share").click();
        assertThat(page.locator("#es-id-new-share-modal")).isHidden();
        assertEquals(List.of(""), page.evaluate("window.resetTargetChanges"));
        select("saisies");
        page.locator("#es-settings-memorized-sections form button").first().click();
        page.waitForFunction("() => document.getElementById('es-settings-feedback').textContent.includes('Enregistré')");
        select("preferences");
        assertThat(page.locator("#es-id-return-to-home-after-sign")).not().isChecked();
        assertEquals(1, reads.get("/user/users"));
        assertTrue(operations.stream().anyMatch(value -> value.startsWith("/user/users/shares/del/11")));
        assertTrue(operations.stream().anyMatch(value -> value.startsWith("/user/users/shares/add")));
        assertTrue(operations.stream().anyMatch(value -> value.startsWith("/user/users/delete-user-propertie/22")));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void signatureAndTokenOperationsDoNotSubmitThePreferencesDraft() {
        open();
        page.locator("#es-id-return-to-home-after-sign").uncheck();
        assertThat(page.locator("#es-id-draw-pane #es-id-my-signs")).hasCount(0);
        page.locator(".es-signature-default-choice[formaction='/user/users/set-default-sign-image/999997']").click();
        assertThat(page.locator("#es-settings-feedback")).hasText("Enregistré");
        page.locator("#es-id-refresh-token").click();
        page.locator("#es-id-access-token-modal [type=submit]").click();
        assertThat(page.locator("#es-id-access-token-modal")).isHidden();
        assertThat(page.locator("#es-id-csv-token")).hasValue("renewed-token");
        assertThat(page.locator("#es-id-return-to-home-after-sign")).not().isChecked();
        assertThat(page.locator("#es-settings-dirty-status")).isVisible();
        assertEquals(1, reads.get("/user/users"));
        assertTrue(operations.stream().anyMatch(value -> value.startsWith("/user/users/set-default-sign-image/999997")));
        assertTrue(operations.stream().anyMatch(value -> value.startsWith("/user/users/renew-token")));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    private String certificateResult() {
        CertificateToken certificateToken = mock(CertificateToken.class, RETURNS_DEEP_STUBS);
        when(certificateToken.getSubject().getPrettyPrintRFC2253()).thenReturn("CN=Camille,O=Université,C=FR");
        when(certificateToken.getIssuer().getPrettyPrintRFC2253()).thenReturn("CN=Autorité,O=Prestataire,C=FR");
        when(certificateToken.getSerialNumber()).thenReturn(java.math.BigInteger.valueOf(42));
        when(certificateToken.getNotBefore()).thenReturn(new java.util.Date(0));
        when(certificateToken.getNotAfter()).thenReturn(new java.util.Date(1893456000000L));
        CertificateDetailsDto certificateDetailsDto = new CertificateDetailsDto();
        certificateDetailsDto.setCertificateToken(certificateToken);
        certificateDetailsDto.setCertificateChain(new CertificateToken[]{certificateToken});
        Context context = new Context(Locale.FRENCH);
        context.setVariable("certificateDetails", certificateDetailsDto);
        context.setVariable("settingsSuccess", true);
        context.setVariable("settingsMessageKey", "settings.operation.certificateChecked");
        return engine.process("fragments/users/settings-result", context);
    }

    @Test
    void certificateDetailsAreReadableInTheModalWithoutReloading() {
        open();
        page.evaluate("() => bootstrap.Modal.getOrCreateInstance(document.getElementById('es-id-test-keystore')).show()");
        page.locator("#es-id-test-keystore-password").fill("test-password");
        page.locator("#es-test-keystore-submit").click();
        assertThat(page.locator("#es-id-test-keystore-result")).containsText("CN=Camille");
        assertThat(page.locator("#es-id-test-keystore")).isVisible();
        assertThat(page.locator("#es-id-test-keystore-result #es-certificate-details-overview ul").first().locator("li"))
                .hasText(new String[]{"CN=Camille", "O=Université", "C=FR"});
        page.locator("#es-id-test-keystore-result #es-certificate-details-chain summary").click();
        assertThat(page.locator("#es-id-test-keystore-result #es-certificate-details-chain details > section")).isVisible();
        assertThat(page.locator("#es-id-test-keystore-password")).hasValue("");
        assertThat(page.locator("#es-id-test-keystore-password")).isHidden();
        assertThat(page.locator("#es-test-keystore-submit")).isHidden();
        page.locator("#es-id-test-keystore [data-bs-dismiss=modal]").click();
        assertThat(page.locator("#es-id-test-keystore")).isHidden();
        page.evaluate("() => bootstrap.Modal.getOrCreateInstance(document.getElementById('es-id-test-keystore')).show()");
        assertThat(page.locator("#es-id-test-keystore-password")).isVisible();
        assertThat(page.locator("#es-test-keystore-submit")).isVisible();
        assertThat(page.locator("#es-id-test-keystore-password")).hasValue("");
        assertThat(page.locator("#es-id-test-keystore-result")).hasCount(0);
        page.locator("#es-id-test-keystore-password").fill("test-password");
        page.locator("#es-test-keystore-submit").click();
        assertThat(page.locator("#es-id-test-keystore-result")).containsText("CN=Camille");
        assertThat(page.locator("#es-id-test-keystore-password")).isHidden();
        assertThat(page.locator("#es-test-keystore-submit")).isHidden();
        assertEquals(1, reads.get("/user/users"));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void certificateFailureKeepsPasswordAndSubmitVisible() {
        page.route("http://settings.test/user/users/view-cert", route -> {
            Context context = new Context(Locale.FRENCH);
            context.setVariable("settingsSuccess", false);
            context.setVariable("settingsMessageKey", "settings.operation.certificateChecked");
            context.setVariable("settingsMessage", new UiMessageDto("error", "Mot de passe incorrect"));
            route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                    .setBody(engine.process("fragments/users/settings-result", context)));
        });
        open();
        page.evaluate("() => bootstrap.Modal.getOrCreateInstance(document.getElementById('es-id-test-keystore')).show()");
        page.locator("#es-id-test-keystore-password").fill("invalid");
        page.locator("#es-test-keystore-submit").click();
        assertThat(page.locator("#es-id-test-keystore-result")).containsText("Mot de passe incorrect");
        assertThat(page.locator("#es-id-test-keystore-password")).isVisible();
        assertThat(page.locator("#es-test-keystore-submit")).isVisible();
    }

    @Test
    void certificateFeedbackPreservesLinesAndEscapesCertificateContent() {
        Context context = new Context(Locale.FRENCH);
        context.setVariable("settingsSuccess", true);
        context.setVariable("settingsMessageKey", "settings.operation.certificateChecked");
        context.setVariable("settingsMessage", new UiMessageDto("custom", "Nom : <Camille>\nValide : true"));
        page.setContent(engine.process("fragments/users/settings-result", context));
        assertThat(page.locator("#es-settings-operation-result")).hasClass(java.util.regex.Pattern.compile(".*\\btext-body-secondary\\b.*"));
        assertThat(page.locator("#es-settings-operation-result")).hasClass(java.util.regex.Pattern.compile(".*\\bsmall\\b.*"));
        assertThat(page.locator("span.text-break")).hasText(new String[]{"Nom : <Camille>", "Valide : true"});
        assertThat(page.locator("camille")).hasCount(0);
    }

    @Test
    void permanentActionsNavigateAndKeepPersonalPropertiesDrafts() {
        open();
        page.locator("#es-settings-primary-delegations").click();
        assertThat(page.locator("#es-id-new-share-modal")).isVisible();
        assertThat(page).hasURL("http://settings.test/user/users#delegations");
        page.locator("#es-id-new-share-modal .btn-close").click();
        select("saisies");
        assertThat(page.locator("#es-personal-properties-section")).isVisible();
        assertThat(page.locator("#es-settings-panel-preferences #es-personal-properties-section")).hasCount(0);
        assertEquals(true, page.evaluate("() => Boolean(document.getElementById('es-personal-properties-section').compareDocumentPosition(document.getElementById('es-settings-memorized-sections')) & Node.DOCUMENT_POSITION_FOLLOWING)"));
        page.locator("#es-personal-property-service").fill("Nouveau service");
        page.locator("#es-settings-save").click();
        assertThat(page.locator("#es-settings-feedback")).hasText("Enregistré");
        assertThat(page).hasURL("http://settings.test/user/users#preferences");
        select("saisies");
        assertThat(page.locator("#es-personal-property-service")).hasValue("Nouveau service");
        page.locator("#es-settings-primary-appareils").click();
        assertThat(page.locator("#es-id-dss-client-pairing-modal")).isVisible();
        page.locator("#es-id-dss-client-pairing-modal .btn-close").click();
        select("saisies");
        assertThat(page.locator("#es-personal-property-service")).hasValue("Nouveau service");
        assertThat(page.locator("#es-settings-heading-saisies")).containsText("camille.martin@example.org");
        assertThat(page.locator("#es-settings-heading-saisies h1 i")).hasCount(1);
        assertEquals(1, reads.get("/user/users"));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void actionLabelsFitAndIconsUseContrastingForegrounds() {
        open();
        assertEquals(true, page.evaluate("""
                () => [...document.querySelectorAll('#es-id-float-buttons [data-settings-action]')].every(button => {
                    const label = button.querySelector('.es-sign-button-label').getBoundingClientRect();
                    const bounds = button.getBoundingClientRect();
                    return label.right <= bounds.right + 1 && label.left >= bounds.left && label.bottom <= bounds.bottom + 1
                        && button.scrollWidth <= button.clientWidth + 1;
                })
                """));
        assertEquals(true, page.evaluate("""
                () => {
                    const luminance = color => {
                        const values = color.match(/[\\d.]+/g).slice(0, 3).map(value => {
                            const channel = Number(value) / 255;
                            if (channel <= 0.04045) return channel / 12.92;
                            return ((channel + 0.055) / 1.055) ** 2.4;
                        });
                        return values[0] * .2126 + values[1] * .7152 + values[2] * .0722;
                    };
                    return [...document.querySelectorAll('#es-id-sidebar a > .rounded-4')].every(icon => {
                        const style = getComputedStyle(icon);
                        const a = luminance(style.color);
                        const b = luminance(style.backgroundColor);
                        return (Math.max(a,b) + .05) / (Math.min(a,b) + .05) >= 4.5;
                    });
                }
                """));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void informationActionOpensTheSectionAndAddsAnInformationRow() {
        open();
        page.locator("#es-settings-save-information").click();
        assertThat(page).hasURL("http://settings.test/user/users#saisies");
        assertThat(page.locator("#es-personal-property-label-new-1")).isFocused();
        assertEquals(1, reads.get("/user/users"));
        assertEquals(1, reads.get("/user/users/personal-properties/row"));
        assertTrue(operations.isEmpty());
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void personalInformationHasExplicitAddDeleteAndSaveControls() {
        open();
        select("saisies");
        assertThat(page.locator("#es-personal-property-add")).hasText(messages.getMessage("user.properties.add", null, Locale.FRENCH));
        page.locator("#es-personal-property-add").click();
        assertThat(page.locator("#es-personal-property-label-new-1")).isFocused();
        page.locator("#es-personal-property-label-new-1").fill("Équipe");
        page.locator("#es-personal-property-value-new-1").fill("Support");
        page.locator("#es-personal-property-row-service [data-remove-personal-property-row]").click();
        assertThat(page.locator("#es-personal-property-row-service")).hasCount(0);
        assertThat(page.locator("#es-personal-properties-deleted input")).hasValue("");
        assertThat(page.locator("#es-settings-dirty-status")).isVisible();
        select("preferences");
        select("saisies");
        assertThat(page.locator("#es-personal-property-value-new-1")).hasValue("Support");
        page.locator("#es-personal-properties-save").click();
        assertThat(page.locator("#es-personal-properties-section")).hasText("Informations enregistrées");
        String submitted = java.net.URLDecoder.decode(operations.getLast(), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(submitted.contains("personalProperties[custom:Service]="));
        assertTrue(submitted.contains("newLabels=Équipe"));
        assertTrue(submitted.contains("newValues=Support"));
        assertEquals(1, reads.get("/user/users"));
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void removingUnsavedInformationRestoresTheEmptyStateWithoutSubmittingIt() {
        open();
        select("saisies");
        page.locator("#es-personal-property-row-service [data-remove-personal-property-row]").click();
        assertThat(page.locator("#es-personal-properties-empty")).isVisible();
        page.locator("#es-personal-property-add").click();
        assertThat(page.locator("#es-personal-properties-empty")).isHidden();
        page.locator("#es-personal-property-row-new-1 [data-remove-personal-property-row]").click();
        assertThat(page.locator("#es-personal-properties-empty")).isVisible();
        assertThat(page.locator("#es-personal-properties-deleted input")).hasCount(1);
        assertEquals(0, operations.size());
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void settingsTablesShareTheHomeStyleAndRightAlignedActions() throws Exception {
        pages.put("/user/users/sections/delegations", render("user/users/shares/list", "shares", true));
        pages.put("/user/users/sections/appareils", render("user/dss-client/index", "dss-client", true));
        open();
        for (String section : List.of("preferences", "delegations", "saisies", "appareils")) {
            select(section);
            assertThat(page.locator("#es-settings-panel-" + section)).isVisible();
            for (Locator button : page.locator("#es-settings-panel-" + section + " table button:visible:enabled").all()) {
                button.click(new Locator.ClickOptions().setTrial(true));
            }
        }
        select("saisies");
        assertThat(page.locator("#es-personal-properties-form thead th").last().locator("span")).isVisible();
        assertTrue(errors.isEmpty(), errors.toString());
    }

    @Test
    void actionRailsUseTheSignatureColorWhileTheNextToggleKeepsItsState() {
        open();
        Context context = new Context(Locale.FRENCH);
        String toggle = engine.process("user/signrequests/includes/show-sections", Set.of("#es-id-sign-goto-next-switch"), context);
        page.evaluate("""
                html => {
                    const rail = document.createElement('div');
                    rail.id = 'es-id-sign-buttons';
                    rail.className = 'es-sign-buttons es-sign-buttons-expanded';
                    rail.innerHTML = '<button id="es-test-rail-dark" class="btn es-btn-transparent text-dark">Action</button>' +
                        '<button id="es-test-rail-danger" class="btn es-btn-transparent text-danger">Action</button>' + html;
                    document.body.append(rail);
                }
                """, toggle);
        for (String css : List.of("navbar-light.css", "navbar-dark.css")) {
            page.addStyleTag(new Page.AddStyleTagOptions().setUrl("http://settings.test/css/" + css));
            assertActionContrast();
        }
        page.evaluate("""
                async () => {
                    const {SignatureFlowController} = await import('/js/modules/ui/signrequests/SignatureFlowController.js?version=@resource.version@');
                    window.esTestFlow = Object.create(SignatureFlowController.prototype);
                    window.esTestFlow.gotoNextToolbarToggleIds = ['es-id-sign-goto-next-switch'];
                    window.esTestFlow.syncGotoNextToolbarButtons(false);
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
        String inactive = page.locator("#es-id-sign-goto-next-switch").evaluate("e => getComputedStyle(e).color").toString();
        page.evaluate("() => window.esTestFlow.syncGotoNextToolbarButtons(true)");
        assertThat(page.locator("#es-id-sign-goto-next-switch")).hasAttribute("aria-pressed", "true");
        assertFalse(inactive.equals(page.locator("#es-id-sign-goto-next-switch").evaluate("e => getComputedStyle(e).color").toString()));
        page.addStyleTag(new Page.AddStyleTagOptions().setUrl("http://settings.test/css/accessibility.css"));
        page.evaluate("() => document.documentElement.setAttribute('data-es-high-contrast', '')");
        assertActionContrast();
        assertTrue(errors.isEmpty(), errors.toString());
    }

    private void assertActionContrast() {
        assertTrue((Boolean) page.evaluate("""
                () => {
                    const luminance = color => {
                        const values = color.match(/[\\d.]+/g).slice(0, 3).map(value => {
                            const channel = Number(value) / 255;
                            if (channel <= 0.04045) return channel / 12.92;
                            return ((channel + 0.055) / 1.055) ** 2.4;
                        });
                        return values[0] * .2126 + values[1] * .7152 + values[2] * .0722;
                    };
                    return ['es-test-rail-dark', 'es-test-rail-danger', 'es-settings-save'].every(id => {
                        const element = document.getElementById(id);
                        let parent = element;
                        let background = 'rgb(255, 255, 255)';
                        while (parent) {
                            const color = getComputedStyle(parent).backgroundColor;
                            if (color !== 'rgba(0, 0, 0, 0)' && color !== 'transparent') {
                                background = color;
                                break;
                            }
                            parent = parent.parentElement;
                        }
                        const foreground = luminance(getComputedStyle(element).color);
                        const backdrop = luminance(background);
                        return (Math.max(foreground, backdrop) + .05) / (Math.min(foreground, backdrop) + .05) >= 4.5;
                    });
                }
                """));
    }

    // This fixture exercises the settings UI with onboarding disabled, without a security filter chain.
    private static class HelpAuthorizationDialect extends AbstractDialect implements IExpressionObjectDialect {
        HelpAuthorizationDialect() { super("Help authorization fixture"); }

        @Override
        public IExpressionObjectFactory getExpressionObjectFactory() {
            return new IExpressionObjectFactory() {
                public Set<String> getAllExpressionObjectNames() { return Set.of("authorization"); }
                public Object buildObject(IExpressionContext context, String name) { return new HelpAuthorization(); }
                public boolean isCacheable(String name) { return true; }
            };
        }
    }

    public static class HelpAuthorization {
        public boolean expression(String expression) { return false; }
    }

    private String render(String template, String section) {
        return render(template, section, false);
    }

    private String render(String template, String section, boolean populated) {
        MockServletContext servlet = new MockServletContext();
        MockHttpServletRequest request = new MockHttpServletRequest(servlet);
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servlet)
                .buildExchange(request, new MockHttpServletResponse()), Locale.FRENCH);
        User user = new User();
        user.setId(1L);
        user.setFirstname("Camille");
        user.setName("Martin");
        user.setEmail("camille.martin@example.org");
        user.setUserType(UserType.ldap);
        GlobalProperties properties = new GlobalProperties();
        properties.setShareMode(1);
        properties.setEnableHelp(false);
        context.setVariable("user", user);
        context.setVariable("authUser", user);
        context.setVariable("activeMenu", "user");
        context.setVariable("currentUri", "/user/users");
        context.setVariable("globalProperties", properties);
        context.setVariable("validationToolsEnabled", false);
        context.setVariable("paramMenu", section);
        context.setVariable("versionApp", "2.0.0-SNAPSHOT");
        context.setVariable("resourceVersion", PlaywrightTestSupport.resourceVersion());
        context.setVariable("userImagesIds", List.of());
        context.setVariable("signImagesJson", signImagesJson);
        context.setVariable("favoriteSignRequestParamsJson", "null");
        context.setVariable("emailAlertFrequencies", org.esupportail.esupsignature.entity.enums.EmailAlertFrequency.values());
        context.setVariable("signatureUiConfigJson", "null");
        context.setVariable("userShares", List.of());
        context.setVariable("signRequests", List.of());
        context.setVariable("devices", List.of());
        if (section.equals("properties")) {
            org.esupportail.esupsignature.dto.ui.global.SignTextpartPrefillDto prefill = new org.esupportail.esupsignature.dto.ui.global.SignTextpartPrefillDto();
            prefill.setId("service");
            prefill.setLabel("Service");
            prefill.setValue("Recherche");
            prefill.setAvailable(true);
            prefill.setEditable(true);
            context.setVariable("signTextpartPrefills", Map.of("custom:Service", prefill));
        }
        if (populated && section.equals("settings")) {
            context.setVariable("userImagesIds", List.of(101L, 102L, 103L, 104L, 105L, 106L));
            user.setDefaultSignImageNumber(999997);
        }
        if (populated) {
            List<UserShareViewDto> shares = new ArrayList<>();
            for (long id : List.of(11L, 12L)) {
                UserShareViewDto share = new UserShareViewDto();
                share.setId(id);
                share.setShareTypes(Set.of(ShareType.sign));
                share.setAllSignRequests(true);
                share.setSignWithOwnSign(false);
                share.setForceTransmitEmails(false);
                share.setToUsers(List.of());
                shares.add(share);
            }
            context.setVariable("userShares", shares);
            DssClientDevice device = new DssClientDevice();
            device.setDeviceId("12345678-test");
            device.setDisplayName("Ordinateur de travail");
            device.setStatus(DssClientDeviceStatus.ACTIVE);
            context.setVariable("devices", List.of(DssClientDeviceDto.from(device, false)));
            User replacement = new User();
            replacement.setId(22L);
            replacement.setEppn("replacement@example.org");
            replacement.setFirstname("Alex");
            replacement.setName("Durand");
            user.setReplaceByUser(replacement);
            user.setReplaceBeginDate(new Date(System.currentTimeMillis() - 3600000));
            user.setReplaceEndDate(new Date(System.currentTimeMillis() + 3600000));
            context.setVariable("userProperties", Map.of(replacement, new Date()));
        }
        StaticWebApplicationContext application = new StaticWebApplicationContext();
        application.setServletContext(servlet);
        application.refresh();
        servlet.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, application);
        Map<String, Object> model = new HashMap<>();
        for (String name : context.getVariableNames()) model.put(name, context.getVariable(name));
        RequestContext springContext = new RequestContext(request, new MockHttpServletResponse(), servlet, model);
        context.setVariable("thymeleafRequestContext", new SpringWebMvcThymeleafRequestContext(springContext, request));
        try {
            return engine.process(template, context);
        } finally {
            application.close();
        }
    }
}
