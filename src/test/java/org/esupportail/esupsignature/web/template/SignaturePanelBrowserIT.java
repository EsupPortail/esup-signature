package org.esupportail.esupsignature.web.template;

import io.github.wimdeblauwe.htmx.spring.boot.thymeleaf.HtmxDialect;
import tools.jackson.databind.json.JsonMapper;
import com.microsoft.playwright.*;
import com.microsoft.playwright.options.BoundingBox;
import org.esupportail.esupsignature.dto.page.user.signbook.SignBookLightDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.ShowSignRequestDto;
import org.esupportail.esupsignature.dto.page.user.signrequest.SignRequestFullDto;
import org.esupportail.esupsignature.entity.User;
import org.esupportail.esupsignature.entity.enums.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.extras.springsecurity6.dialect.SpringSecurityDialect;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

import static org.esupportail.esupsignature.web.template.NativeKeyboard.pressNativeKey;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** Browser contract tests with real templates/controllers and a simulated signing backend. */
class SignaturePanelBrowserIT {
    @TestConfiguration
    @EnableWebSecurity
    static class SecurityConfiguration {
    }

    private static final String OVERLAY_SCROLLBARS_VENDOR = "/vendor/overlayscrollbars/";

    private AnnotationConfigWebApplicationContext applicationContext;
    private MockServletContext servletContext;
    private final ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        BrowserType.LaunchOptions launchOptions = new BrowserType.LaunchOptions().setHeadless(true);
        if ("true".equals(System.getenv("ES_ORCA_TEST"))) {
            launchOptions.setHeadless(false).setChannel("chrome").setArgs(List.of("--force-renderer-accessibility"));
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
    private SignRequestStatus documentStatus = SignRequestStatus.pending;
    private boolean documentSignable = true;
    private boolean documentEditable = false;
    private boolean documentDeleted = false;
    private SignType documentSignType = SignType.signature;
    private String documentContentType = "application/pdf";
    private boolean accessibleDocumentTools = false;
    private boolean showDocumentCounter = false;
    private boolean nextSignRequestAvailable = false;

    @BeforeEach
    void setup() {
        servletContext = new MockServletContext();
        applicationContext = new AnnotationConfigWebApplicationContext();
        applicationContext.setServletContext(servletContext);
        applicationContext.register(SecurityConfiguration.class);
        applicationContext.refresh();
        servletContext.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, applicationContext);
        page = browser.newPage(new Browser.NewPageOptions().setViewportSize(1600, 1000));
        page.onPageError(errors::add);
        page.route("http://signature.test/**", route -> {
            String path = java.net.URI.create(route.request().url()).getPath();
            try {
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=utf-8").setBody(fixture()));
                } else {
                    String resource = switch (path) {
                        case "/bootstrap.js" -> "static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js";
                        case "/bootstrap.css" -> "static/vendor/bootstrap/dist/css/bootstrap.min.css";
                        default -> "static" + path;
                    };
                    try (InputStream stream = getClass().getClassLoader().getResourceAsStream(resource)) {
                        if (stream == null) { route.fulfill(new Route.FulfillOptions().setStatus(404)); return; }
                        route.fulfill(new Route.FulfillOptions().setContentType(path.endsWith(".js") ? "text/javascript" : "text/css")
                                .setBody(new String(stream.readAllBytes(), StandardCharsets.UTF_8)));
                    }
                }
            } catch (Exception e) { throw new RuntimeException(e); }
        });
        if ("true".equals(System.getenv("ES_ORCA_TEST"))) {
            page.addInitScript("window.initialFocusIds = []; document.addEventListener('focusin', event => initialFocusIds.push(event.target.id));");
        }
        page.navigate("http://signature.test/");
        page.waitForFunction("() => window.panelReady === true");
        page.locator("#es-id-refuse-launch-div").evaluate("element => element.classList.remove('es-refuse-slot-hidden')");
    }

    @AfterEach
    void cleanup() {
        try {
            assertThat(errors).isEmpty();
            assertThat(page.evaluate("typeof window.jQuery")).isEqualTo("undefined");
            assertThat(page.evaluate("typeof window.$")).isEqualTo("undefined");
        }
        finally {
            if (page != null) page.context().close();
            SecurityContextHolder.clearContext();
            if (applicationContext != null) applicationContext.close();
        }
    }

    private String readOrcaLog() {
        try {
            return Files.readString(Path.of(System.getenv("ES_ORCA_LOG")));
        } catch (java.io.IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
    }

    @Test
    void signatureModeCardGapsAndPaddingSelectTheRadio() {
        Locator imageMode = page.locator("#es-id-signature-mode-choice-imageStamp");
        Locator certificateMode = page.locator("#es-id-signature-mode-choice-openPkiCert");
        BoundingBox card = imageMode.boundingBox();
        BoundingBox radio = imageMode.locator("input").boundingBox();
        BoundingBox icon = imageMode.locator(".es-signature-mode-icon").boundingBox();
        certificateMode.click();
        page.mouse().click((radio.x + radio.width + icon.x) / 2, radio.y + radio.height / 2);
        assertThat(imageMode.locator("input")).isChecked();
        certificateMode.click();
        page.mouse().click(card.x + 3, card.y + card.height / 2);
        assertThat(imageMode.locator("input")).isChecked();
        Locator unavailableMode = page.locator("#es-id-signature-mode-choice-nexuCert");
        BoundingBox unavailableCard = unavailableMode.boundingBox();
        page.mouse().click(unavailableCard.x + 3, unavailableCard.y + unavailableCard.height / 2);
        assertThat(unavailableMode.locator("input")).isDisabled();
        assertThat(imageMode.locator("input")).isChecked();
    }

    @Test
    void mobileSignatureModesKeepTheirContentAlignedLeft() {
        page.setViewportSize(320, 1000);
        page.locator("#es-id-signature-panel-submit").evaluate("element => element.click()");
        for (int width : List.of(320, 390, 767)) {
            page.setViewportSize(width, 1000);
            Locator card = page.locator("#es-id-signature-mode-choice-imageStamp");
            assertThat(card).isVisible();
            assertThat(card).hasCSS("flex-wrap", "nowrap");
            assertThat(card.locator(".es-signature-mode-copy")).hasCSS("align-items", Pattern.compile("(flex|flow)-start"));
            BoundingBox cardBox = card.boundingBox();
            BoundingBox radioBox = card.locator("input").boundingBox();
            BoundingBox copyBox = card.locator(".es-signature-mode-copy").boundingBox();
            assertThat(radioBox.x - cardBox.x).isLessThan(16);
            assertThat(copyBox.x).isGreaterThan(radioBox.x + radioBox.width);
            assertThat(copyBox.x + copyBox.width).isLessThanOrEqualTo(cardBox.x + cardBox.width);
        }
    }

    @Test
    void rememberChoicesSwitchAndLabelAreVerticallyCentered() {
        for (int width : List.of(1600, 390)) {
            page.setViewportSize(width, 1000);
            if (width == 390) {
                assertThat(page.locator("#es-id-signature-panel-host")).isHidden();
                page.locator("#es-id-signature-panel-submit").evaluate("element => element.click()");
            }
            assertThat(page.locator("#es-id-remember-signature-choices")).isVisible();
            assertThat(page.locator("label[for='es-id-remember-signature-choices']")).isVisible();
            page.locator("#es-id-remember-signature-choices").check();
            assertThat(page.locator("#es-id-remember-signature-choices")).isChecked();
        }
    }

    @Test
    void customScrollbarsPreserveThePdfAndSignaturePanelScrollTargets() {
        page.waitForFunction("""
            () => ['es-id-workspace-pdf', 'es-id-signature-panel-body'].every(id => {
                const viewport = document.getElementById(id);
                const instance = OverlayScrollbarsGlobal.OverlayScrollbars(viewport);
                return instance?.elements().scrollOffsetElement === viewport;
            })
            """);
        page.locator("#es-id-workspace-pdf").evaluate("""
            viewport => {
                const pdf = viewport.querySelector('#es-id-pdf');
                pdf.style.minHeight = (viewport.clientHeight + 400) + 'px';
                viewport.scrollTop = 100;
            }
            """);
        page.waitForFunction("""
            () => {
                const viewport = document.getElementById('es-id-workspace-pdf');
                const instance = OverlayScrollbarsGlobal.OverlayScrollbars(viewport);
                return viewport.scrollTop === 100 && instance.state().overflowAmount.y >= 400;
            }
            """);

        Locator scrollbar = page.locator("#es-id-workspace-pdf > .es-scrollbar.os-scrollbar-vertical");
        Locator handle = scrollbar.locator(".os-scrollbar-handle");
        assertThat(handle).isVisible();
        double handleHeight = handle.boundingBox().height;
        for (boolean atBottom : List.of(false, true)) {
            page.waitForFunction("""
                atBottom => {
                    const viewport = document.getElementById('es-id-workspace-pdf');
                    viewport.scrollTop = atBottom * viewport.scrollHeight;
                    const {track, handle} = OverlayScrollbarsGlobal.OverlayScrollbars(viewport).elements().scrollbarVertical;
                    const edge = atBottom ? 'bottom' : 'top';
                    return Math.abs(track.getBoundingClientRect()[edge] - handle.getBoundingClientRect()[edge]) < 1;
                }
                """, atBottom);
            assertThat(handle.boundingBox().height).isCloseTo(handleHeight, within(0.1));
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "ES_ORCA_TEST", matches = "true")
    void chromeWithOrcaKeepsTheSkipLinkInvisibleDuringLoading() throws Exception {
        int speechStart = readOrcaLog().length();
        page.navigate("http://signature.test/?delay-workspace");
        page.waitForFunction("() => window.panelInitialized === true");
        assertThat(page.locator("#es-skip-link")).hasCSS("clip", "rect(0px, 0px, 0px, 0px)");
        page.bringToFront();
        pressNativeKey(0xff09);
        assertThat(page.locator("#es-skip-link")).isFocused();
        assertThat(page.locator("#es-skip-link")).hasCSS("clip", "rect(0px, 0px, 0px, 0px)");
        String skipLabel = messages.getMessage("accessibility.skip.main", null, Locale.FRENCH);
        page.waitForCondition(() -> readOrcaLog().substring(speechStart).lines()
                .anyMatch(line -> line.contains("SPEECH OUTPUT:") && line.contains(skipLabel)));
        assertThat(page.locator("#es-id-remember-signature-choices")).not().isFocused();
        page.evaluate("finishInitialWorkspace()");
        page.waitForFunction("() => window.panelReady === true");
        String speech = readOrcaLog().substring(speechStart).lines()
                .filter(line -> line.contains("SPEECH OUTPUT:")).collect(java.util.stream.Collectors.joining("\n"));
        assertThat(speech).doesNotContain(messages.getMessage("signModal.rememberChoices", null, Locale.FRENCH));
        assertThat(page.evaluate("initialFocusIds.includes('es-id-remember-signature-choices')")).isEqualTo(false);
    }

    @Test
    void loadingWorkspaceDoesNotExposeSignaturePreferencesToTheFirstTab() {
        page.navigate("http://signature.test/?delay-workspace");
        page.waitForFunction("() => window.panelInitialized === true");
        assertThat(page.locator("#es-skip-link")).hasCSS("clip", "rect(0px, 0px, 0px, 0px)");
        assertThat(page.locator("#es-id-workspace")).hasAttribute("inert", "");
        page.keyboard().press("Tab");
        assertThat(page.locator("#es-id-remember-signature-choices")).not().isFocused();
        page.evaluate("finishInitialWorkspace()");
        page.waitForFunction("() => window.panelReady === true");
        assertThat(page.locator("#es-id-workspace")).not().hasAttribute("inert", "");
    }

    @Test
    void nativeRefusalBindingsStayUniqueAndPreserveTheRedirectFields() {
        nextSignRequestAvailable = true;
        page.reload();
        page.waitForFunction("() => window.panelReady === true");
        page.evaluate("""
                () => {
                    window.previousPreferenceWrites = 0;
                    flow.storeGotoNextPreference = () => previousPreferenceWrites++;
                    flow = ui.signatureFlowController = new flow.constructor(ui);
                    flow.initRefuseModalLifecycle();
                    const modal = document.getElementById('es-id-refuse-modal');
                    const checkbox = document.getElementById('es-id-refuse-goto-next');
                    checkbox.setAttribute('data-es-next-id', '99');
                    modal.dispatchEvent(new Event('shown.bs.modal'));
                    window.preferenceWrites = 0;
                    const store = flow.storeGotoNextPreference.bind(flow);
                    flow.storeGotoNextPreference = value => { preferenceWrites++; store(value); };
                    checkbox.checked = true;
                    checkbox.dispatchEvent(new Event('change', {bubbles: true}));
                    modal.querySelector('form').dispatchEvent(new Event('submit', {bubbles: true, cancelable: true}));
                }
                """);
        assertThat(page.locator("#es-id-refuse-redirect-value")).hasValue("99");
        assertThat(page.locator("#es-id-refuse-submit")).isDisabled();
        assertThat(page.locator("#es-id-refuse-submit")).hasAttribute("aria-busy", "true");
        assertThat(page.evaluate("preferenceWrites")).isEqualTo(2);
        page.evaluate("""
                () => {
                    const checkbox = document.getElementById('es-id-refuse-goto-next');
                    checkbox.checked = false;
                    checkbox.dispatchEvent(new Event('change', {bubbles: true}));
                }
                """);
        assertThat(page.locator("#es-id-refuse-redirect-value")).hasValue("end");
        assertThat(page.evaluate("preferenceWrites")).isEqualTo(3);
        assertThat(page.evaluate("previousPreferenceWrites")).isEqualTo(0);
    }

    @Test
    void dockedPanelIsARegionAndBecomesADialogOnlyWhenOpened() {
        assertThat(page.locator("#es-id-signature-panel-host")).hasAttribute("role", "region");
        assertThat(page.locator("#es-id-signature-panel-host")).not().hasAttribute("aria-modal", "true");
        page.evaluate("ui.signaturePanel.openModal()");
        assertThat(page.locator("#es-id-signature-panel-host")).hasAttribute("role", "dialog");
        assertThat(page.locator("#es-id-signature-panel-host")).hasAttribute("aria-modal", "true");
        page.waitForFunction("() => bootstrap.Modal.getInstance(document.getElementById('es-id-signature-panel-host'))._isTransitioning === false");
        page.evaluate("bootstrap.Modal.getOrCreateInstance(document.getElementById('es-id-signature-panel-host')).hide()");
        assertThat(page.locator("#es-id-signature-panel-host")).hasAttribute("role", "region");
        page.setViewportSize(390, 844);
        page.evaluate("ui.signaturePanel.openModal()");
        assertThat(page.locator("#es-id-signature-panel-host")).hasAttribute("role", "dialog");
        assertThat(page.locator("#es-id-signature-panel-host")).hasAttribute("aria-modal", "true");
    }

    @Test
    void accessibleDocumentToolsStayOutsideTheSignaturePanel() {
        accessibleDocumentTools = true;
        page.reload();
        page.waitForFunction("() => window.panelReady === true");
        assertThat(page.locator("html")).hasAttribute("data-es-high-contrast", "");
        page.locator("#visual").evaluate("""
                element => {
                    const viewport = document.createElement('div');
                    viewport.id = 'es-id-pdf';
                    element.replaceWith(viewport);
                    viewport.append(element);
                }
                """);
        BoundingBox pageBeforeOutline = page.locator("#visual").boundingBox();
        page.locator("#visual").evaluate("element => element.classList.add('page')");
        assertThat(page.locator("#visual")).hasCSS("outline-width", "2px");
        assertThat(page.locator("#visual")).hasCSS("outline-style", "solid");
        assertThat(page.locator("#visual")).hasCSS("outline-color", "rgb(17, 17, 17)");
        assertThat(page.locator("#visual")).hasCSS("outline-offset", "-2px");
        BoundingBox pageAfterOutline = page.locator("#visual").boundingBox();
        assertThat(pageAfterOutline.width).isEqualTo(pageBeforeOutline.width);
        assertThat(pageAfterOutline.height).isEqualTo(pageBeforeOutline.height);
        for (int width : List.of(1600, 1920)) {
            page.setViewportSize(width, 1000);
            for (String fontSize : List.of("100%", "200%")) {
                page.evaluate("size => document.documentElement.style.fontSize = size", fontSize);
                page.waitForFunction("""
                    () => {
                        const tools = document.getElementById('es-id-tools').getBoundingClientRect();
                        const panel = document.getElementById('es-id-signature-panel-body').getBoundingClientRect();
                        return tools.width > 0 && panel.width > 0 && tools.right <= panel.left + 1;
                    }
                    """);
                assertThat(page.locator("#es-id-signature-panel-body")).isVisible();
                assertThat(page.locator("#es-id-tools button").first()).isVisible();
            }
        }
        double constrainedWidth = page.locator("#es-id-tools").boundingBox().width;
        page.evaluate("() => ui.signaturePanel.setDesktopHidden(true)");
        page.waitForFunction("previous => document.getElementById('es-id-tools').getBoundingClientRect().width > previous", constrainedWidth);
        assertThat(page.locator("#es-id-signature-panel-host")).isHidden();
    }

    @Test
    void panelHandleTogglesFitCommandsOnlyOnClickInCardMode() {
        page.evaluate("""
            () => {
                window.fullWidthCalls = 0;
                window.fullHeightCalls = 0;
                ui.workspace.pdfViewer.fullWidth = () => window.fullWidthCalls++;
                ui.workspace.pdfViewer.fullHeight = () => window.fullHeightCalls++;
            }
            """);
        Locator handle = page.locator("#es-id-signature-panel-handle");
        assertThat(handle).isVisible();
        handle.hover();
        page.mouse().down();
        assertThat(((Number) page.evaluate("window.fullWidthCalls")).intValue()).isZero();
        page.mouse().up();
        assertThat(((Number) page.evaluate("window.fullWidthCalls")).intValue()).isEqualTo(1);

        assertThat(page.locator("#es-id-signature-panel-host")).isHidden();
        assertThat(handle).isVisible();
        assertThat(handle.locator(".fi-rr-angle-small-left")).hasCount(1);
        assertThat(handle).hasAttribute("aria-label", messages.getMessage("signRequestTools.reducedWidth", null, Locale.FRENCH));
        handle.click();
        assertThat(((Number) page.evaluate("window.fullHeightCalls")).intValue()).isEqualTo(1);
        assertThat(page.locator("#es-id-signature-panel-host")).isVisible();
        assertThat(handle.locator(".fi-rr-angle-small-right")).hasCount(1);

        page.evaluate("document.body.classList.add('es-signature-panel-modal-mode')");
        assertThat(handle).isHidden();
        handle.dispatchEvent("click");
        assertThat(((Number) page.evaluate("window.fullWidthCalls")).intValue()).isEqualTo(1);

        page.evaluate("document.body.classList.remove('es-signature-panel-modal-mode')");
        page.setViewportSize(390, 844);
        assertThat(handle).isHidden();
        handle.dispatchEvent("click");
        assertThat(((Number) page.evaluate("window.fullWidthCalls")).intValue()).isEqualTo(1);
    }

    @Test
    void toolbarSubmitIsHiddenOnlyWhileDesktopPanelIsVisible() {
        Locator toolbarSubmit = page.locator("#es-id-sign-action-buttons");
        assertThat(page.locator("#es-id-signature-panel-host")).isVisible();
        assertThat(toolbarSubmit).isHidden();
        assertThat(page.locator("#es-id-signature-panel-submit-bottom")).isVisible();

        page.evaluate("() => ui.signaturePanel.setDesktopHidden(true)");
        assertThat(page.locator("#es-id-signature-panel-host")).isHidden();
        assertThat(toolbarSubmit).isVisible();

        page.evaluate("() => ui.signaturePanel.setDesktopHidden(false)");
        assertThat(toolbarSubmit).isHidden();

        page.setViewportSize(388, 844);
        assertThat(page.locator("#es-id-signature-panel-host")).hasAttribute("aria-hidden", "true");
        assertThat(page.locator("#es-id-signature-panel-host")).isHidden();
        assertThat(toolbarSubmit).isVisible();
        Locator submit = page.locator("#es-id-signature-panel-submit");
        Locator label = submit.locator(".es-signature-submit-label");
        assertThat(label).hasCSS("clip-path", "none");

        page.setViewportSize(387, 844);
        assertThat(label).hasCSS("clip-path", "none");
        page.setViewportSize(320, 844);
        assertThat(label).hasCSS("clip-path", "none");
        assertThat(label).isVisible();
        assertThat(submit).hasAccessibleName(Pattern.compile(".*Signer.*"));
        submit.evaluate("element => element.click()");
        assertThat(page.locator("#es-id-signature-panel-host .es-signature-panel-footer #es-id-signature-panel-submit")).isVisible();
        assertThat(toolbarSubmit).isHidden();
        assertThat(label).hasCSS("clip-path", "none");
    }

    @Test
    void responsiveSidebarOpensAndClosesUsingItsPrefixedId() {
        Locator sidebar = page.locator("#es-id-sidebar");
        Locator toggle = page.locator("#es-id-navbar-circuit-toggle");
        Locator header = sidebar.locator("#es-id-signrequest-sidebar-header");
        assertThat(sidebar).hasCount(1);
        assertThat(page.locator("#sidebar")).hasCount(0);
        assertThat(toggle).hasAttribute("aria-controls", "es-id-sidebar");
        for (int width : List.of(390, 1024)) {
            page.setViewportSize(width, 1000);
            assertThat(sidebar).isHidden();
            // At tablet widths the circuit is opened from the document toolbar.
            if (width < 576) {
                toggle.click();
            } else {
                page.evaluate("() => bootstrap.Offcanvas.getOrCreateInstance(document.getElementById('es-id-sidebar')).show()");
            }
            assertThat(sidebar).hasClass(java.util.regex.Pattern.compile(".*\\bshow\\b.*"));
            assertThat(sidebar).isVisible();
            assertThat(header).isVisible();
            assertThat(header.locator("h2")).hasText(messages.getMessage("signRequestSidebar.workflow", null, Locale.FRENCH));
            assertThat(header.locator("h2")).hasClass(Pattern.compile(".*offcanvas-title.*"));
            assertThat(header).hasCSS("border-bottom-width", "1px");
            header.locator(".btn-close").click();
            assertThat(sidebar).isHidden();
        }
        page.setViewportSize(1440, 1000);
        assertThat(header).isHidden();
    }

    @Test
    void sameFieldsRemainInResponsiveHostWithoutLosingChoice() {
        assertThat(page.locator("#es-id-signature-panel-host .es-signature-mode-choices")).isVisible();
        assertThat(page.locator("[data-signature-mode='imageStamp'] .es-signature-mode-icon")).hasClass(java.util.regex.Pattern.compile(".*fi-rr-picture.*"));
        assertThat(page.locator("[data-signature-mode='openPkiCert'] .es-signature-mode-icon")).hasClass(java.util.regex.Pattern.compile(".*fi-rr-shield-check.*"));
        assertThat(page.locator("#es-id-signature-mode-wrapper > #refresh-certType")).isVisible();
        assertThat(page.locator("input[name='certType'][value='nexuCert']")).isDisabled();
        page.evaluate("() => ui.setSignatureModeAvailability('nexuCert', true)");
        assertThat(page.locator("input[name='certType'][value='nexuCert']")).isEnabled();
        page.evaluate("() => ui.setSignatureModeAvailability('nexuCert', false)");
        assertThat(page.locator("input[name='certType'][value='nexuCert']")).isDisabled();
        page.evaluate("() => { ui.signaturePanel.selection.preferred = 'openPkiCert'; ui.signaturePanel.refresh(); }");
        page.locator("input[name='certType'][value='openPkiCert']").check();
        assertThat(page.locator("input[name='certType']:checked")).hasValue("openPkiCert");
        page.setViewportSize(390, 844);
        assertThat(page.locator("#es-id-signature-panel-host")).hasAttribute("aria-hidden", "true");
        assertThat(page.locator("#es-id-signature-panel-host")).isHidden();
        assertThat(page.locator("#es-id-refuse-launch-button")).isVisible();
        page.locator("#es-id-signature-panel-submit").evaluate("element => element.click()");
        assertThat(page.locator("#es-id-signature-panel-host .es-signature-mode-choices")).isVisible();
        Locator imageMode = page.locator("[data-signature-mode='imageStamp']");
        assertThat(imageMode.locator(".es-signature-mode-title").boundingBox().y)
                .isGreaterThan(imageMode.locator(".es-signature-mode-icon").boundingBox().y);
        assertThat(page.locator(".es-signature-mode-unavailable")).isVisible();
        assertThat(page.locator("input[name='certType']:checked")).hasValue("openPkiCert");
        assertThat(page.locator("#certType-openPkiCert")).hasCount(1);
        page.setViewportSize(1600, 1000);
        page.evaluate("() => ui.signaturePanel.placeContent()");
        assertThat(page.locator("#es-id-signature-panel-host .es-signature-mode-choices")).isVisible();
        assertThat(page.locator(".modal-backdrop")).hasCount(0);
        assertThat(page.locator("body")).not().hasClass(java.util.regex.Pattern.compile(".*modal-open.*"));
    }

    @Test
    void directSigningUsesDisplayedModeAndLocksConcurrentLaunches() {
        page.locator("input[name='certType'][value='openPkiCert']").check();
        page.evaluate("() => { window.formPromise = new Promise(resolve => window.resolveForm = resolve); ui.workspace.workflow = true; ui.workspace.pdfViewer.checkForm = () => formPromise; flow.launchFromPanel(); flow.launchFromPanel(); }");
        assertThat(page.locator("#es-id-signature-panel-submit")).isDisabled();
        assertThat(page.locator("#es-id-signature-panel-submit")).hasText(messages.getMessage("client.flow.progress", null, Locale.FRENCH));
        page.evaluate("() => resolveForm('ok')");
        page.waitForFunction("() => window.submissions.length === 1");
        assertThat(page.evaluate("() => submissions[0].certType")).isEqualTo("openPkiCert");
        assertThat(page.locator("#es-id-wait")).hasCSS("position", "fixed");
        assertThat(page.locator("#es-id-signature-panel-host")).isVisible();
        page.evaluate("() => flow.launchFromPanel()");
        assertThat(page.evaluate("() => submissions.length")).isEqualTo(1);
    }

    @Test
    void responsivePrimaryLaunchOpensPanelBeforeSigning() {
        page.setViewportSize(390, 844);
        assertThat(page.locator("#es-id-signature-panel-host")).hasAttribute("hidden", "");

        page.locator("#es-id-signature-panel-submit").evaluate("element => element.click()");

        assertThat(page.locator("#es-id-signature-panel-host")).isVisible();
        assertThat(page.evaluate("() => submissions.length")).isEqualTo(0);

        page.locator("#es-id-signature-panel-submit").click();
        page.waitForFunction("() => window.submissions.length === 1");
    }

    @Test
    void technicalCancellationUnlocksAndPreservesExplicitChoice() {
        page.locator("input[name='certType'][value='openPkiCert']").check();
        page.evaluate("() => flow.requestContextualInfo = () => Promise.resolve(false)");
        page.locator("#es-id-signature-panel-submit").evaluate("element => element.click()");
        assertThat(page.locator("#es-id-signature-panel-submit")).isEnabled();
        assertThat(page.evaluate("() => submissions.length")).isEqualTo(0);
        assertThat(page.evaluate("() => localStorage.getItem(ui.signaturePanel.selection.key)")).isEqualTo("openPkiCert");
    }

    @Test
    void missingVisualCancellationActivatesAddSignature() {
        page.evaluate("""
            () => {
                window.addSignatureClickCount = 0;
                const button = document.getElementById('es-id-add-sign-button');
                button.addEventListener('click', () => window.addSignatureClickCount++);
                esupDialog.confirm = options => {
                    const cancel = document.createElement('button');
                    cancel.className = 'bootbox-cancel';
                    options.callback(false, {target: cancel});
                };
                ui.workspace.checkSignsPositions = () => 42;
                ui.selectCertType('openPkiCert');
                flow.prepareLaunchSign();
            }
            """);

        page.waitForFunction("() => window.addSignatureClickCount === 1");
        assertThat(page.locator("#es-id-signature-panel-submit")).isEnabled();
    }

    @Test
    void visualCardsTrackInsertionMovementAndDeletion() {
        page.evaluate("() => { window.sign = {id: 5, signPageNumber: 1, xPos: 82, yPos: 292, cross: document.getElementById('visual')}; ui.workspace.signPlacementController.getActiveSigns = () => [sign]; ui.signaturePanel.refresh(); }");
        assertThat(page.locator(".es-signature-elements")).containsText("Page 1");
        assertThat(page.locator(".es-signature-elements")).containsText("Coordonnées : X 82, Y 292");
        page.getByRole(com.microsoft.playwright.options.AriaRole.BUTTON, new Page.GetByRoleOptions().setName(messages.getMessage("common.action.view", null, Locale.FRENCH)).setExact(true)).click();
        assertThat(page.locator("#visual")).hasAttribute("data-viewed", "5");
        page.evaluate("() => { sign.signPageNumber = 2; sign.xPos = 51; sign.yPos = 306; ui.signaturePanel.refresh(); }");
        assertThat(page.locator(".es-signature-elements")).containsText("Page 2");
        assertThat(page.locator(".es-signature-elements")).containsText("Coordonnées : X 51, Y 306");
        page.getByRole(com.microsoft.playwright.options.AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Supprimer").setExact(true)).click();
        assertThat(page.locator(".es-signature-elements")).containsText("Aucun visuel ajouté");
    }

    @Test
    void desktopWorkspaceReservesTheSignaturePanelWidth() {
        assertThat(page.locator("#es-id-workspace")).hasCount(1);
        assertThat(page.locator("#es-id-workspace > #es-id-workspace-pdf")).hasCount(1);
        assertThat((Boolean) page.evaluate("""
                () => {
                    const pdf = document.getElementById('es-id-workspace-pdf').getBoundingClientRect();
                    const panel = document.getElementById('es-id-signature-panel-host').getBoundingClientRect();
                    return pdf.right <= panel.left + 1;
                }
                """)).isTrue();
        page.waitForFunction("() => ui.workspace.pdfViewer.zoomConstraintCalls === 1");
        assertThat(page.evaluate("() => ui.workspace.pdfViewer.zoomConstraintCalls")).isEqualTo(1);
        double panelLimit = ((Number) page.evaluate("""
            () => PdfViewer.prototype.getMaxZoomLimit.call({
                pages: [{getViewport: () => ({width: 600})}],
                getPageRotation: () => 0,
                getAvailableWorkspaceWidth: PdfViewer.prototype.getAvailableWorkspaceWidth
            })
            """)).doubleValue();
        page.evaluate("() => ui.signaturePanel.setDesktopHidden(true)");
        double fullWidthLimit = ((Number) page.evaluate("""
            () => PdfViewer.prototype.getMaxZoomLimit.call({
                pages: [{getViewport: () => ({width: 600})}],
                getPageRotation: () => 0,
                getAvailableWorkspaceWidth: PdfViewer.prototype.getAvailableWorkspaceWidth
            })
            """)).doubleValue();
        assertThat(panelLimit).isLessThan(fullWidthLimit);
        page.evaluate("() => ui.signaturePanel.setDesktopHidden(false)");

        page.setViewportSize(1280, 1000);
        assertThat(page.locator("#es-id-workspace-pdf")).isVisible();
    }

    @Test
    void pdfFitCommandsPersistPanelVisibilityAndSubmitRestoresItLikeResponsiveMode() {
        List<?> result = (List<?>) page.evaluate("""
            () => {
                const viewer = {
                    scale: 1.2,
                    pages: [],
                    saveScrolling: 0,
                    navigationController: {getScrollTop: () => 0},
                    fireEvent: () => {},
                    getWorkspaceWidthMetrics: PdfViewer.prototype.getWorkspaceWidthMetrics,
                    getAvailableWorkspaceWidth: PdfViewer.prototype.getAvailableWorkspaceWidth,
                    getMaxZoomLimit: PdfViewer.prototype.getMaxZoomLimit,
                    setSignaturePanelHidden: PdfViewer.prototype.setSignaturePanelHidden
                };
                PdfViewer.prototype.fullWidth.call(viewer);
                return [
                    document.getElementById('es-id-signature-panel-host').hidden,
                    localStorage.getItem(ui.signaturePanel.visibilityStorageKey)
                ];
            }
            """);

        assertThat(page.locator("#es-id-signature-panel-host")).isHidden();
        assertThat(result.get(0)).isEqualTo(true);
        assertThat(result.get(1)).isEqualTo("true");

        page.reload();
        page.waitForFunction("() => window.panelReady === true");
        assertThat(page.locator("#es-id-signature-panel-host")).isHidden();

        page.locator("#es-id-signature-panel-submit").evaluate("element => element.click()");

        assertThat(page.locator("#es-id-signature-panel-host")).isVisible();
        assertThat(page.locator("#es-id-signature-panel-host")).hasClass(java.util.regex.Pattern.compile(".*show.*"));
        assertThat(page.locator("body")).hasClass(java.util.regex.Pattern.compile(".*es-signature-panel-hidden.*"));
        assertThat(page.locator("body")).hasClass(java.util.regex.Pattern.compile(".*es-signature-panel-modal-mode.*"));
        assertThat(page.locator("#es-id-workspace-pdf")).hasCSS("padding-right", "1px");
        assertThat(page.locator("#es-id-signature-panel-host .es-signature-panel-footer #es-id-signature-panel-submit")).isVisible();
        assertThat(page.evaluate("() => submissions.length")).isEqualTo(0);
        assertThat(page.evaluate("() => localStorage.getItem(ui.signaturePanel.visibilityStorageKey)")).isEqualTo("true");

        page.locator("#es-id-signature-panel-submit").click();
        page.waitForFunction("() => submissions.length === 1");
        assertThat(page.locator("#es-id-signature-panel-host")).isHidden();
        assertThat(page.locator("body")).not().hasClass(java.util.regex.Pattern.compile(".*es-signature-panel-modal-mode.*"));
        assertThat(page.evaluate("() => localStorage.getItem(ui.signaturePanel.visibilityStorageKey)")).isEqualTo("true");

        double fullHeightScale = ((Number) page.evaluate("""
            () => {
                const viewer = {
                    scale: 1.2,
                    pages: [],
                    saveScrolling: 0,
                    navigationController: {getScrollTop: () => 0},
                    fireEvent: () => {},
                    getMaxZoomLimit: () => 3.2,
                    setSignaturePanelHidden: PdfViewer.prototype.setSignaturePanelHidden
                };
                PdfViewer.prototype.fullHeight.call(viewer);
                return viewer.scale;
            }
            """)).doubleValue();

        page.waitForFunction("() => !document.getElementById('es-id-signature-panel-host').classList.contains('show')");
        assertThat(page.locator("#es-id-signature-panel-host")).isVisible();
        assertThat(page.evaluate("() => localStorage.getItem(ui.signaturePanel.visibilityStorageKey)")).isEqualTo("false");
        assertThat(fullHeightScale).isEqualTo(3.2);
    }

    @Test
    void fullWidthModalKeepsMissingVisualSignatureControl() {
        page.evaluate("""
            () => {
                ui.signaturePanel.setDesktopHidden(true);
                window.addSignatureClickCount = 0;
                document.getElementById('es-id-add-sign-button').addEventListener('click', () => window.addSignatureClickCount++);
                ui.workspace.checkSignsPositions = () => 42;
                ui.selectCertType('openPkiCert');
                esupDialog.confirm = options => {
                    const cancel = document.createElement('button');
                    cancel.className = 'bootbox-cancel';
                    options.callback(false, {target: cancel});
                };
            }
            """);

        page.locator("#es-id-signature-panel-submit").evaluate("element => element.click()");

        page.waitForFunction("() => window.addSignatureClickCount === 1");
        assertThat(page.locator("#es-id-signature-panel-host")).isHidden();
        assertThat(page.evaluate("() => submissions.length")).isEqualTo(0);
        assertThat(page.evaluate("() => localStorage.getItem(ui.signaturePanel.visibilityStorageKey)")).isEqualTo("true");
    }

    @Test
    void signingTipFollowsPanelVisibilityAndResponsiveLayout() {
        Locator tip = page.locator("#es-id-signing-tip");
        assertThat(tip).hasText(messages.getMessage("signModal.signingTip.pdf", null, Locale.FRENCH));
        page.evaluate("() => ui.signaturePanel.setDesktopHidden(true)");
        assertThat(tip).hasText(messages.getMessage("signModal.signingTip.pdf.fullwidth", null, Locale.FRENCH));
        page.reload();
        page.waitForFunction("() => window.panelReady === true");
        assertThat(tip).hasText(messages.getMessage("signModal.signingTip.pdf.fullwidth", null, Locale.FRENCH));
        page.evaluate("() => ui.signaturePanel.setDesktopHidden(false)");
        assertThat(tip).hasText(messages.getMessage("signModal.signingTip.pdf", null, Locale.FRENCH));
        page.setViewportSize(1024, 1000);
        assertThat(tip).hasText(messages.getMessage("signModal.signingTip.pdf.fullwidth", null, Locale.FRENCH));
        page.setViewportSize(1600, 1000);
        assertThat(tip).hasText(messages.getMessage("signModal.signingTip.pdf", null, Locale.FRENCH));
    }

    @Test
    void signingTipReflectsEveryDocumentStatusAndSigningRights() {
        for (SignRequestStatus status : SignRequestStatus.values()) {
            documentStatus = status;
            documentSignable = false;
            page.reload();
            page.waitForFunction("() => window.panelReady === true");
            assertThat(page.locator("#es-id-signing-tip")).hasText(
                    messages.getMessage("signRequestTools.statusTip." + status, null, Locale.FRENCH));
        }
        documentStatus = SignRequestStatus.pending;
        documentSignable = true;
        documentDeleted = true;
        page.reload();
        page.waitForFunction("() => window.panelReady === true");
        assertThat(page.locator("#es-id-signing-tip")).hasText(
                messages.getMessage("signRequestTools.statusTip.deleted", null, Locale.FRENCH));
    }

    @Test
    void validationAndNonPdfSigningTipsDoNotReferToThePanel() {
        documentSignType = SignType.hiddenVisa;
        page.reload();
        page.waitForFunction("() => window.panelReady === true");
        assertThat(page.locator("#es-id-signing-tip")).hasText(
                messages.getMessage("signRequestTools.validationTip", null, Locale.FRENCH));
        page.evaluate("() => ui.signaturePanel.setDesktopHidden(true)");
        assertThat(page.locator("#es-id-signing-tip")).hasText(
                messages.getMessage("signRequestTools.validationTip", null, Locale.FRENCH));
        documentSignType = SignType.signature;
        documentContentType = "text/plain";
        page.reload();
        page.waitForFunction("() => window.panelReady === true");
        assertThat(page.locator("#es-id-signing-tip")).hasText(
                messages.getMessage("signRequestTools.signingTip", null, Locale.FRENCH));
    }

    @Test
    void qualifiedMinimumAllowsDetectedNexuAndDisplaysBothQualifications() {
        assertThat(page.locator("#certType-nexuCert")).hasAttribute("data-level", "4");
        assertThat(page.locator("[data-signature-mode='nexuCert'] .es-signature-mode-level .badge")).hasCount(2);
        page.evaluate("() => { ui.signaturePanel.requiredLevel = 4; ui.setSignatureModeAvailability('nexuCert', true); ui.signaturePanel.refresh(); }");
        assertThat(page.locator("#certType-nexuCert")).isEnabled();
        assertThat(page.locator("#certType-nexuCert")).isChecked();
        assertThat(page.locator("[data-signature-mode='openPkiCert']")).isHidden();
        assertThat(page.locator("#es-id-signature-panel-submit")).isEnabled();
    }

    @Test
    void qualifiedWithoutAvailableCompatibleModeBlocksSigning() {
        page.evaluate("() => { ui.signaturePanel.requiredLevel = 4; ui.signaturePanel.refresh(); }");
        assertThat(page.locator("#es-id-signature-panel-submit")).isDisabled();
        String noModeMessage = messages.getMessage("signModal.noMode", null, Locale.FRENCH);
        assertThat(page.locator("#es-id-signature-mode-message")).hasText(noModeMessage);
        assertThat(page.locator("[data-signature-mode='nexuCert'] .es-signature-mode-unavailable")).isVisible();
        assertThat(page.locator("#es-id-no-options")).hasCount(0);
        assertThat(page.locator("[data-signature-mode='imageStamp']")).isHidden();
        assertThat(page.locator("[data-signature-mode='openPkiCert']")).isHidden();
        assertThat(page.locator("[data-signature-mode='nexuCert']")).isVisible();
        assertThat(page.locator("#certType-nexuCert")).isDisabled();
        page.evaluate("() => flow.launchFromPanel()");
        assertThat(page.evaluate("() => submissions.length")).isEqualTo(0);
    }

    @Test
    void unavailableModesWithoutACompatibleClientShowOneShortMessage() {
        page.evaluate("""
                () => {
                    ui.signaturePanel.requiredLevel = 4;
                    document.getElementById('certType-nexuCert').dataset.level = '3';
                    ui.signaturePanel.refresh();
                }
                """);
        String noModeMessage = messages.getMessage("signModal.noMode", null, Locale.FRENCH);
        assertThat(page.locator("#es-id-signature-mode-message")).hasText(noModeMessage);
        assertThat(page.getByText(noModeMessage, new Page.GetByTextOptions().setExact(true))).hasCount(1);
        assertThat(page.locator("[data-signature-mode='nexuCert']")).isHidden();
    }

    @Test
    void noModeMessageRemainsVisibleWhenThePanelIsClosed() {
        page.setViewportSize(850, 900);
        page.evaluate("() => { ui.signaturePanel.requiredLevel = 4; ui.signaturePanel.refresh(); }");
        Locator message = page.locator("#es-id-signature-mode-message");
        assertThat(page.locator("#es-id-signature-panel-host")).isHidden();
        assertThat(page.locator("#es-id-nav-tools + #es-id-signature-mode-message")).isVisible();
        Locator submit = page.locator("#es-id-signature-panel-submit");
        assertThat(submit).isEnabled();
        submit.press("Enter");
        assertThat(submit).isDisabled();
        assertThat(page.locator("#es-id-signature-panel-host #es-id-signature-mode-message")).isVisible();
        page.locator("#es-id-signature-mode-section summary").click();
        assertThat(message).isVisible();
    }

    @Test
    void nonPdfPanelHandleWorksWithoutAPdfViewer() {
        documentContentType = "application/msword";
        page.reload();
        page.waitForFunction("() => window.panelReady === true");
        page.evaluate("() => { delete ui.workspace.pdfViewer; ui.signaturePanel.setDesktopHidden(false); }");
        Locator handle = page.locator("#es-id-signature-panel-handle");
        Locator panel = page.locator("#es-id-signature-panel-host");
        assertThat(panel).isVisible();
        handle.click();
        assertThat(panel).isHidden();
        handle.click();
        assertThat(panel).isVisible();
        assertThat(page.locator("#es-id-signature-panel-submit")).isVisible();
    }

    @Test
    void nonPdfTipReturnsToInformationalStyleWhenAModeBecomesAvailable() {
        documentContentType = "application/msword";
        page.reload();
        page.waitForFunction("() => window.panelReady === true");
        Locator tip = page.locator("#es-id-signing-tip");
        assertThat(tip).hasClass(Pattern.compile(".*bg-light.*"));
        page.evaluate("() => { ui.signaturePanel.requiredLevel = 4; ui.signaturePanel.refresh(); }");
        assertThat(tip).hasClass(Pattern.compile(".*bg-danger-subtle.*"));
        assertThat(tip).hasClass(Pattern.compile(".*text-danger-emphasis.*"));
        assertThat(tip).hasClass(Pattern.compile(".*border-danger-subtle.*"));
        assertThat(tip.locator("i")).hasClass(Pattern.compile(".*text-danger-emphasis.*"));
        page.evaluate("() => { ui.signaturePanel.requiredLevel = 2; ui.signaturePanel.refresh(); }");
        assertThat(tip).hasClass(Pattern.compile(".*bg-light.*"));
        assertThat(tip).not().hasClass(Pattern.compile(".*danger.*"));
        assertThat(tip.locator("i")).hasClass(Pattern.compile(".*text-info-emphasis.*"));
    }

    @Test
    void nonPdfKeepsTheWarningInTheToolbarAndPanelAndTheSubmitVisible() {
        documentContentType = "application/msword";
        page.reload();
        page.waitForFunction("() => window.panelReady === true");
        assertThat(page.locator("#es-id-signature-panel-submit")).isVisible();
        assertThat(page.locator("#es-id-signature-panel-submit-bottom")).isHidden();
        page.evaluate("() => ui.signaturePanel.setDesktopHidden(true)");
        page.evaluate("() => { ui.signaturePanel.requiredLevel = 4; ui.signaturePanel.refresh(); }");
        assertThat(page.locator("#es-id-signing-tip #es-id-signature-mode-message")).isVisible();
        assertThat(page.locator("#es-id-signature-mode-message")).hasJSProperty("tagName", "SPAN");
        assertThat(page.locator("#es-id-signing-tip > i")).hasJSProperty("hidden", false);
        assertThat(page.locator("#es-id-signature-panel-mode-message")).hasClass("border border-danger-subtle rounded-3 bg-danger-subtle text-danger-emphasis p-3 mb-2 small");
        page.setViewportSize(390, 900);
        assertThat(page.locator("#es-id-signature-panel-host")).hasAttribute("aria-hidden", "true");
        assertThat(page.locator("#es-id-signing-tip #es-id-signature-mode-message")).isVisible();
        page.setViewportSize(1600, 1000);
        page.waitForFunction("() => ui.signaturePanel.media.matches && document.getElementById('es-id-signature-panel-host').hidden && !document.getElementById('es-id-signature-panel-host').hasAttribute('aria-hidden')");
        Locator submit = page.locator("#es-id-signature-panel-submit");
        submit.evaluate("element => element.click()");
        assertThat(page.locator("#es-id-signature-panel-host")).isVisible();
        assertThat(submit).isVisible();
        assertThat(submit).isDisabled();
        assertThat(page.locator("#es-id-signature-mode-section #es-id-signature-panel-mode-message")).isVisible();
        assertThat(page.locator("#es-id-signature-panel-host .es-signature-panel-footer #es-id-signature-panel-submit")).isVisible();
    }

    @Test
    void compactInsertionMenuOpensAboveDocumentTools() {
        accessibleDocumentTools = true;
        page.setViewportSize(1100, 900);
        page.reload();
        page.waitForFunction("() => window.panelReady === true");
        page.locator("#es-id-workspace").evaluate("element => element.style.maxWidth = '850px'");
        page.locator("#es-id-nav-tools").evaluate("element => element.classList.remove('es-tools-disabled')");
        Locator toggle = page.locator("#es-id-insert-tools-toggle");
        for (int width : new int[]{1100, 540, 390, 320}) {
            page.setViewportSize(width, 900);
            toggle.click();
            assertThat(toggle).hasAttribute("aria-expanded", "true");
            assertThat(page.locator("#es-id-insert-tools-menu")).isVisible();
            assertThat((Boolean) page.locator("#es-id-insert-tools-menu").evaluate("""
                    menu => [...menu.querySelectorAll('.btn')].filter(button => button.getClientRects().length > 0)
                        .every(button => {
                            const bounds = button.getBoundingClientRect();
                            return menu.contains(document.elementFromPoint(bounds.left + bounds.width / 2,
                                bounds.top + bounds.height / 2));
                        })
                    """)).as("insertion menu remains clickable at " + width + " px").isTrue();
            toggle.click();
            assertThat(toggle).hasAttribute("aria-expanded", "false");
            assertThat(page.locator("#es-id-insert-tools-menu")).isHidden();
        }
    }

    @Test
    void toolbarActionsAdaptToTheirContainerWithoutHorizontalScrolling() {
        documentEditable = true;
        page.reload();
        page.waitForFunction("() => window.panelReady === true");
        for (int width : new int[]{1200, 950, 800, 650, 480, 320}) {
            page.locator("#es-id-workspace").evaluate("(element, width) => { element.style.flex = '0 0 ' + width + 'px'; element.style.maxWidth = width + 'px'; }", width);
            assertToolbarDoesNotOverflow(width);
            if (width <= 900) {
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-insert-tools-toggle")).isVisible();
            }
        }
        page.locator("#es-id-workspace").evaluate("element => { element.style.flex = ''; element.style.maxWidth = ''; }");
        for (int width : new int[]{1280, 1024, 768, 390, 320}) {
            page.setViewportSize(width, 1000);
            assertToolbarDoesNotOverflow(width);
        }
    }

    @Test
    void mobileActionsRemainClickableBesideTheDocumentCounterAndSigningControls() {
        showDocumentCounter = true;
        page.reload();
        page.waitForFunction("() => window.panelReady === true");
        page.locator("#ws-tabs-mobile").evaluate("tabs => tabs.classList.remove('es-tabs-loading')");
        page.locator("#es-id-nav-tools").evaluate("toolbar => toolbar.classList.remove('es-tools-disabled')");
        Locator toggle = page.locator("#es-id-sign-buttons-mobile-toggle");
        for (int width : new int[]{575, 480, 430, 412, 390, 388, 350, 349, 320}) {
            page.setViewportSize(width, 844);
            assertThat(toggle.locator("i")).hasCSS("font-size", "20px");
            Locator insertLabel = page.locator("#es-id-add-sign-button-short-label");
            if (width >= 384) {
                assertThat(insertLabel).isVisible();
            } else {
                assertThat(insertLabel).isHidden();
            }
            assertThat(page.locator("#ws-tabs-mobile .es-document-counter")).isVisible();
            Locator sidebarToggle = page.locator("#es-id-document-subnav-content-ws-tabs-mobile .es-display-side-btn");
            assertThat(sidebarToggle.evaluate("button => getComputedStyle(button, '::after').content")).isEqualTo("none");
            assertThat(sidebarToggle).hasCSS("margin-inline-start", "4px");
            assertToolbarDoesNotOverflow(width);
            BoundingBox insertSignature = page.locator("#es-id-add-sign-button").boundingBox();
            assertThat(insertSignature.width).as("insert button width at " + width + " px").isGreaterThanOrEqualTo(44);
            assertThat(insertSignature.height).as("insert button height at " + width + " px").isGreaterThanOrEqualTo(44);
            assertThat((Boolean) toggle.evaluate("""
                    button => {
                        const bounds = button.getBoundingClientRect();
                        const actions = button.parentElement.getBoundingClientRect();
                        const breadcrumb = document.getElementById('es-id-nav-tools-breadcrumb').getBoundingClientRect();
                        const submit = document.getElementById('es-id-signature-panel-submit').getBoundingClientRect();
                        const overlaps = rect => rect.left < bounds.right && bounds.left < rect.right
                            && rect.top < bounds.bottom && bounds.top < rect.bottom;
                        return actions.right - bounds.right <= 16
                            && !overlaps(breadcrumb) && !overlaps(submit)
                            && [bounds.left + 2, bounds.right - 2].every(x =>
                                button.contains(document.elementFromPoint(x, bounds.top + bounds.height / 2)));
                    }
                    """)).as("actions toggle at " + width + " px").isTrue();
        }
    }

    private void assertToolbarDoesNotOverflow(int availableWidth) {
        assertThat((Boolean) page.locator("#es-id-nav-tools-actions").evaluate("""
                element => {
                    const bounds = element.getBoundingClientRect();
                    const children = Array.from(element.children, child => child.getBoundingClientRect())
                        .filter(child => child.width > 0 && child.height > 0);
                    const wraps = getComputedStyle(element).flexWrap === 'wrap';
                    return element.scrollWidth <= element.clientWidth + 1
                        && !['auto', 'scroll'].includes(getComputedStyle(element).overflowX)
                        && children.every(child => child.right <= bounds.right + 1
                            && (wraps || Math.abs(child.top + child.height / 2 - bounds.top - bounds.height / 2) <= 1));
                }
                """)).as("toolbar content at container width " + availableWidth).isTrue();
    }

    @Test
    void responsiveActionsStayWithinViewport() throws Exception {
        for (int width : new int[]{1920, 1700, 1440, 1280, 1024, 768, 390, 320}) {
            page.setViewportSize(width, 1000);
            assertToolbarDoesNotOverflow(width);
            String submitSelector = width >= 1400 ? "#es-id-signature-panel-submit-bottom" : "#es-id-signature-panel-submit";
            for (String selector : List.of(submitSelector, "#es-id-add-sign-button", "#es-id-refuse-launch-button")) {
                assertThat(page.locator(selector)).isVisible();
                BoundingBox box = page.locator(selector).boundingBox();
                assertThat(box.x).as(selector + " at " + width).isGreaterThanOrEqualTo(0);
                assertThat(box.x + box.width).as(selector + " at " + width).isLessThanOrEqualTo(width + 1);
            }
            if (width >= 1400) {
                BoundingBox actionsBox = page.locator("#es-id-signing-actions").boundingBox();
                BoundingBox tipBox = page.locator("#es-id-signing-tip").boundingBox();
                boolean separated = actionsBox.x + actionsBox.width <= tipBox.x
                        || tipBox.x + tipBox.width <= actionsBox.x
                        || actionsBox.y + actionsBox.height <= tipBox.y
                        || tipBox.y + tipBox.height <= actionsBox.y;
                assertThat(separated).as("signing actions and tip at " + width).isTrue();
            }
            Files.createDirectories(Path.of("target/signature-panel"));
            page.screenshot(new Page.ScreenshotOptions().setPath(Path.of("target/signature-panel/" + width + ".png")));
        }
    }

    @Test
    void keyboardValidationFocusSkipsAnInertBottomButton() {
        page.evaluate("""
            async () => {
                const {focusSignatureSubmit} = await import('/js/modules/ui/signrequests/SignKeyboardNavigation.js');
                document.getElementById('es-id-add-sign-button').focus();
                document.getElementById('es-id-signature-panel-submit-bottom').inert = true;
                focusSignatureSubmit();
                requestAnimationFrame(() => ui.signaturePanel.setDesktopHidden(true));
            }
            """);
        assertThat(page.locator("#es-id-signature-panel-submit")).isFocused();
    }

    @Test
    void keyboardValidationFocusWaitsForPanelStateToSettle() {
        page.evaluate("""
            async () => {
                const {focusSignatureSubmit} = await import('/js/modules/ui/signrequests/SignKeyboardNavigation.js');
                document.getElementById('es-id-add-sign-button').focus();
                ui.signaturePanel.submit.disabled = true;
                ui.signaturePanel.bottomSubmit.disabled = true;
                focusSignatureSubmit();
                requestAnimationFrame(() => ui.signaturePanel.syncLaunchState());
            }
            """);
        assertThat(page.locator("#es-id-signature-panel-submit-bottom")).isFocused();
    }

    @Test
    void contextualPasswordUsesNativeModalValidationAndKeyboardConfirmation() {
        page.evaluate("() => window.esupMessage = key => key");
        page.addScriptTag(new Page.AddScriptTagOptions().setUrl("http://signature.test/js/modules/ui/ModalUi.js"));
        page.evaluate("""
                () => {
                    ui.getSelectedCertType = () => 'userCert';
                    ui.nbPendingSignRequests = 2;
                    flow.setContextualPassword('');
                    flow.setContextualSignAll(null);
                    flow.requestContextualInfo().then(value => {window.contextAccepted = value;});
                }
                """);
        Locator password = page.locator("#es-id-bootbox-user-cert-password");
        assertThat(password).isFocused();
        password.press("Enter");
        assertThat(password).hasAttribute("aria-invalid", "true");
        assertThat(page.locator("#es-id-bootbox-user-cert-password-error")).isVisible();
        password.fill("certificate-password");
        page.locator("#es-id-sign-context-all").check();
        password.press("Enter");
        page.waitForFunction("() => window.contextAccepted === true");
        assertThat(page.locator(".bootbox")).hasCount(0);
        assertThat(page.evaluate("flow.getContextualPassword()")).isEqualTo("certificate-password");
        assertThat(page.evaluate("flow.getContextualSignAll()")).isEqualTo(true);
        assertThat(errors).isEmpty();
    }

    @Test
    void keyboardModeChoicesSkipDisabledRadiosAndReturnToValidation() {
        page.evaluate("""
            async () => {
                const {SignKeyboardNavigation, focusSignatureMode} = await import('/js/modules/ui/signrequests/SignKeyboardNavigation.js');
                const pdf = document.createElement('div');
                pdf.id = 'es-id-pdf';
                document.getElementById('visual').append(pdf);
                ui.workspace.signPlacementController.getPlacedSignatureCount = () => 1;
                window.keyboardNavigation = new SignKeyboardNavigation(ui.workspace);
                focusSignatureMode();
            }
            """);
        assertThat(page.locator("#es-id-signature-mode-choices input:focus")).isEnabled();
        assertThat(page.locator("#certType-nexuCert")).isDisabled();
        page.keyboard().press("ArrowLeft");
        assertThat(page.locator("#es-id-signature-mode-choices input:focus")).isEnabled();
        assertThat(page.locator("#es-id-signature-mode-choices input:focus")).isChecked();
        assertThat(page.locator("#certType-nexuCert")).not().isFocused();
        for (int tab = 0; tab < 20 && !"es-id-signature-panel-submit-bottom".equals(page.evaluate("document.activeElement.id")); tab++) {
            page.keyboard().press("Tab");
            assertThat(page.locator("#certType-nexuCert")).not().isFocused();
        }
        assertThat(page.locator("#es-id-signature-panel-submit-bottom")).isFocused();
        for (int tab = 0; tab < 20 && page.locator("#es-id-signature-mode-choices input:focus").count() == 0; tab++) {
            page.keyboard().press("Shift+Tab");
            assertThat(page.locator("#certType-nexuCert")).not().isFocused();
        }
        assertThat(page.locator("#es-id-signature-mode-choices input:focus")).isChecked();
    }

    @Test
    void certificateActionRemainsOutsideSummaryWithoutCollapsingSection() {
        page.locator("#certType-imageStamp").focus();
        page.keyboard().press("ArrowDown");
        assertThat(page.locator("#es-id-signature-mode-choices input:focus")).isChecked();
        page.keyboard().press("ArrowUp");
        assertThat(page.locator("#certType-imageStamp")).isFocused();
        assertThat(page.locator("#certType-imageStamp")).isChecked();
        page.keyboard().press("Tab");
        assertThat(page.locator("#refresh-certType")).isFocused();
        assertThat(page.locator("#es-id-signature-mode-choices input:focus")).hasCount(0);
        page.keyboard().press("Enter");
        assertThat(page.locator("#es-id-signature-mode-section")).hasAttribute("open", "");
        page.keyboard().press("Space");
        assertThat(page.locator("#es-id-signature-mode-section")).hasAttribute("open", "");
        page.keyboard().press("Shift+Tab");
        assertThat(page.locator("#certType-imageStamp")).isFocused();
        assertThat(page.locator("#es-id-signature-mode-section summary button")).hasCount(0);
        page.locator("#es-id-signature-mode-section summary").click();
        assertThat(page.locator("#refresh-certType")).isVisible();
    }

    @Test
    void keyboardModeFocusOpensResponsivePanelBeforeValidation() throws Exception {
        page.setViewportSize(1024, 900);
        assertThat(page.locator("#es-id-signature-panel-host")).hasAttribute("aria-hidden", "true");
        assertThat(page.locator("#es-id-signature-panel-host")).hasJSProperty("hidden", true);
        assertThat(page.locator("#es-id-signature-panel-host")).isHidden();
        String globalUi = Files.readString(Path.of("src/main/resources/static/js/modules/ui/GlobalUi.js"));
        int classStart = globalUi.indexOf("export class GlobalUi");
        int classEnd = globalUi.indexOf("\n}\n", classStart) + 2;
        String modalFocusCode = globalUi.substring(classStart, classEnd).replace("export class GlobalUi", "class GlobalUi");
        page.addScriptTag(new Page.AddScriptTagOptions().setContent(modalFocusCode + "\nwindow.GlobalUi = GlobalUi;"));
        page.evaluate("""
            async () => {
                const {focusSignatureMode} = await import('/js/modules/ui/signrequests/SignKeyboardNavigation.js');
                document.addEventListener('shown.bs.modal', event => GlobalUi.focusModalContent(event.target));
                focusSignatureMode();
            }
            """);
        assertThat(page.locator("#es-id-signature-mode-choices input:focus")).isChecked();
        assertThat(page.locator("#es-id-signature-panel-host")).isVisible();
        for (int tab = 0; tab < 20 && !"es-id-signature-panel-submit".equals(page.evaluate("document.activeElement.id")); tab++) {
            page.keyboard().press("Tab");
            assertThat(page.locator("#certType-nexuCert")).not().isFocused();
        }
        assertThat(page.locator("#es-id-signature-panel-submit")).isFocused();
        assertThat(page.evaluate("submissions.length")).isEqualTo(0);
    }

    @Test
    void radioFocusUsesASubtleRingAndPreservesTheAccessibleOutline() {
        page.evaluate("""
            async () => {
                const {focusSignatureMode} = await import('/js/modules/ui/signrequests/SignKeyboardNavigation.js');
                focusSignatureMode();
            }
            """);
        page.keyboard().press("ArrowRight");
        com.microsoft.playwright.Locator focusedRadio = page.locator("#es-id-signature-mode-choices input:focus");
        assertThat(focusedRadio).isEnabled();
        for (boolean highContrast : List.of(false, true)) {
            page.evaluate("enabled => document.documentElement.toggleAttribute('data-es-high-contrast', enabled)", highContrast);
            com.fasterxml.jackson.databind.node.ObjectNode objectNode =
                    org.esupportail.esupsignature.playwright.AccessibilityAuditProbes.focusAppearance(page);
            org.assertj.core.api.Assertions.assertThat(objectNode.path("complete").asBoolean()).isTrue();
            org.assertj.core.api.Assertions.assertThat(objectNode.path("suspect").asBoolean()).as(objectNode.toString()).isFalse();
        }
    }

    private String fixture() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/"); resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addDialect(new HtmxDialect(JsonMapper.builder().build()));
        engine.setTemplateResolver(resolver);
        engine.addDialect(new SpringSecurityDialect());
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messages);
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                "browser-test", null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        SecurityContextHolder.getContext().setAuthentication(authentication);
        MockHttpServletRequest servletRequest = new MockHttpServletRequest(servletContext);
        servletRequest.setUserPrincipal(authentication);
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(servletRequest, new MockHttpServletResponse()), Locale.FRENCH);
        context.setVariable(ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(applicationContext, null));
        ShowSignRequestDto.SignRequestLightDto request = new ShowSignRequestDto.SignRequestLightDto(); request.setId(42L); request.setStatus(documentStatus); request.setDeleted(documentDeleted);
        SignRequestFullDto full = new SignRequestFullDto(); full.setSignable(documentSignable); full.setEditable(documentEditable); full.setManager(false);
        full.setSpotAddAllowed(documentEditable);
        full.setCurrentSignType(documentSignType); full.setCurrentStepNumber(2);
        full.setNotSigned(true);
        full.setCurrentStepMultiSign(false);
        full.setCurrentStepSingleSignWithAnnotation(false);
        full.setNbSignRequests(1);
        SignBookLightDto book = new SignBookLightDto(); book.setId(7L); book.setStatus(SignRequestStatus.pending);
        book.setEditable(false);
        ShowSignRequestDto show = new ShowSignRequestDto(); show.setSignRequestLight(request); show.setSignBookLight(book); show.setSignRequestFull(full); show.setToSignDocumentContentType(documentContentType);
        show.setViewedByCurrentUser(true);
        if (nextSignRequestAvailable) {
            show.setNextSignRequestId(99L);
            show.setUrlProfil("user");
        }
        show.setWorkflow(new ShowSignRequestDto.WorkflowMetaDto());
        show.setSignatureIds(List.of());
        show.setSignRequestTabs(List.of());
        if (showDocumentCounter) {
            ShowSignRequestDto.SignRequestTabDto currentTab = new ShowSignRequestDto.SignRequestTabDto();
            currentTab.setId(request.getId());
            show.setCurrentSignRequestTab(currentTab);
            show.setCurrentSignRequestTabIndex(0);
            show.setSignRequestTabCount(2);
        }
        User user = new User();
        user.setUserType(UserType.ldap);
        context.setVariable("user", user);
        context.setVariable("globalProperties", new org.esupportail.esupsignature.config.GlobalProperties());
        context.setVariables(new HashMap<>(Map.of("signRequestLight", request, "signRequestFull", full, "showSignRequest", show,
                "signRequest", request, "signable", true, "currentSignType", SignType.signature,
                "currentStepMinSignLevel", SignLevel.simple, "signWiths", List.of(SignWith.imageStamp, SignWith.openPkiCert, SignWith.nexuCert), "sealCertOK", true)));
        context.setVariable("signWithLevels", Map.of(SignWith.imageStamp, List.of(SignLevel.simple),
                SignWith.openPkiCert, List.of(SignLevel.advanced), SignWith.nexuCert, List.of(SignLevel.advanced, SignLevel.qualified)));
        context.setVariable("expiredSignWiths", Set.of());
        context.setVariable("formInProgress", false);
        context.setVariable("signatureIds", List.of()); context.setVariable("stepRepeatable", false); context.setVariable("panel", true);
        context.setVariable("currentUri", "/");
        String tools = engine.process("user/signrequests/includes/tools", Set.of("tools"), context) + engine.process("fragments/widgets/client-templates", Set.of("templates"), context);
        String breadcrumb = engine.process("user/signrequests/includes/show-sections", Set.of("breadcrumb"), context);
        String skipLink = engine.process("fragments/layout/page", Set.of("#es-skip-link"), context);
        String sidebarHeader = engine.process("fragments/sides/side-sign", Set.of("#es-id-signrequest-sidebar-header"), context);
        String circuitToggle = engine.process("fragments/layout/nav", Set.of("#es-id-navbar-circuit-toggle"), context);
        String modal = engine.process("fragments/signatures/sign-validation-modal", Set.of("sign-modal"), context);
        if (nextSignRequestAvailable) modal += engine.process("user/signrequests/includes/modals/show-modals", Set.of("#es-id-refuse-modal"), context);
        String documentTools = "";
        String accessibleAttribute = "";
        if (accessibleDocumentTools) {
            documentTools = engine.process("user/signrequests/includes/workspace", Set.of("document-tools"), context);
            accessibleAttribute = " data-es-high-contrast";
        }
        return """
            <!doctype html><html%s><head><meta name="viewport" content="width=device-width,initial-scale=1">
            <link rel="stylesheet" href="/bootstrap.css"><link rel="stylesheet" href="/css/app.css"><link rel="stylesheet" href="/css/accessibility.css">
            <link rel="stylesheet" href="%sstyles/overlayscrollbars.min.css">
            <script src="%sbrowser/overlayscrollbars.browser.es6.min.js"></script>
            <script type="module" src="/js/modules/bootstrap/ScrollbarsBootstrap.js"></script>
            <script src="/bootstrap.js"></script></head>
            <body id="es-id-page" class="es-signrequest-page d-flex flex-column" data-esup-user-id="42"><header class="fixed-top" style="height:50px">ESUP-Signature
            """.formatted(accessibleAttribute, OVERLAY_SCROLLBARS_VENDOR, OVERLAY_SCROLLBARS_VENDOR) + circuitToggle + "</header>" + skipLink + breadcrumb + """
            <main><div id="es-id-content" class="es-content-full es-page-layout es-layout-viewport es-layout-signrequest es-main-content es-signrequest-main-content d-flex">
            <nav id="es-id-sidebar" class="offcanvas-xxl offcanvas-start">
            """ + sidebarHeader + """
            <div class="offcanvas-body">Circuit</div></nav><div id="es-id-workspace" inert class="es-workspace d-flex flex-column">
            """ + tools + """
            """ + documentTools + modal + """
            <div id="es-id-workspace-pdf"><div id="es-id-pdf"><div id="visual" style="background:white;min-height:800px">Document PDF</div></div><button id="es-id-sign-drop_5" hidden>Supprimer</button></div>
            </div></div></main>
            <div id="es-id-wait" class="modal"><div class="modal-dialog"><div class="modal-content">Signature en cours</div></div></div>
            <div id="es-id-sign-spinner"></div><div id="es-id-sign-error"></div><div id="es-id-close-modal"></div><div id="es-id-sign-request-reload"></div>
            <script type="module">
            import {SignaturePanelController} from '/js/modules/ui/signrequests/SignaturePanelController.js';
            import {SignatureFlowController} from '/js/modules/ui/signrequests/SignatureFlowController.js';
            import {PdfViewer} from '/js/modules/utils/PdfViewer.js';
            window.PdfViewer = PdfViewer;
            window.submissions = [];
            window.esupDialog = {alert: message => { throw new Error(String(message)); }};
            window.ui = {
                state: {}, isPdf: DOCUMENT_IS_PDF, currentSignType: 'signature', signRequestId: 42, nbPendingSignRequests: 1,
                certTypeInputs: Array.from(document.querySelectorAll("input[name='certType']")), sealCertificatSelect: document.getElementById('es-id-seal-certificat'), signLaunchButton: document.getElementById('es-id-signature-panel-submit'),
                signTypeLabel: document.getElementById('es-id-sign-type-label'), wait: document.getElementById('es-id-wait'),
                csrf: {}, workspace: {workflow: false, signType: 'signature', currentSignRequestParamses: [],
                    checkSignsPositions: () => null, saveData: () => {}, waitForDraftSaves: () => Promise.resolve(),
                    pdfViewer: {promiseSaveValues: () => Promise.resolve(), zoomConstraintCalls: 0,
                        constrainZoomToWorkspace() { this.zoomConstraintCalls++; }},
                    signPlacementController: {getActiveSigns: () => [], addEventListener: () => {}, hasInvalidSignaturePlacement: () => false,
                        focusSignPlacement: id => { document.getElementById('visual').setAttribute('data-viewed', id); return true; },
                        deleteSignPlacement: () => { ui.workspace.signPlacementController.getActiveSigns = () => []; ui.signaturePanel.refresh(); return true; },
                        signRequestParamses: new Map()}},
                getCertTypeInput(value) { return this.certTypeInputs.find(input => input.value === value); },
                getSelectedCertType() { return this.certTypeInputs.find(input => input.checked)?.value ?? null; },
                selectCertType(value, triggerChange = false) {
                    this.certTypeInputs.forEach(input => input.checked = false);
                    const input = this.getCertTypeInput(value);
                    if (input == null) return;
                    input.checked = true;
                    if (triggerChange) input.dispatchEvent(new Event('change', {bubbles: true}));
                },
                setSignatureModeAvailability(value, available) {
                    const input = this.getCertTypeInput(value);
                    input.setAttribute('data-mode-available', String(available));
                    if (!available) input.checked = false;
                    this.signaturePanel?.refresh();
                },
                hasValidSelectedCertType() { return this.certTypeInputs.some(input => input.checked && !input.disabled); },
                checkAfterChangeSignType: () => {},
                updateSignTypeLabel() {
                    const label = this.certTypeInputs.find(input => input.checked)?.closest('.es-signature-mode-choice')?.querySelector('.es-signature-mode-title')?.textContent ?? '';
                    const signTypeLabel = document.getElementById('es-id-sign-type-label');
                    if (signTypeLabel != null) signTypeLabel.textContent = label;
                },
                normalizeInteger: (value, fallback) => value ?? fallback, normalizeFloat: (value, fallback) => value ?? fallback
            };
            window.flow = ui.signatureFlowController = new SignatureFlowController(ui);
            ui.signaturePanel = new SignaturePanelController(ui);
            flow.sendData = data => submissions.push(data);
            document.getElementById('es-id-signature-panel-submit')?.addEventListener('click', event => ui.signaturePanel.handlePrimaryLaunch(event));
            window.releaseInitialWorkspace = () => document.getElementById('es-id-workspace').removeAttribute('inert');
            window.panelInitialized = true;
            if (location.search.includes('delay-workspace')) {
                await new Promise(resolve => window.finishInitialWorkspace = resolve);
            }
            releaseInitialWorkspace();
            window.panelReady = true;
            </script></body></html>
            """.replace("DOCUMENT_IS_PDF", Boolean.toString("application/pdf".equals(documentContentType)));
    }
}
