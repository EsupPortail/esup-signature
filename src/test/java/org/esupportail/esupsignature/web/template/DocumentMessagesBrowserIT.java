package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.BoundingBox;
import org.esupportail.esupsignature.dto.page.user.signrequest.*;
import org.esupportail.esupsignature.entity.enums.SignRequestStatus;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.junit.jupiter.api.*;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.*;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.io.InputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;

class DocumentMessagesBrowserIT {
    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        BrowserType browserType = playwright.chromium();
        if ("webkit".equals(System.getProperty("esup.test.browser"))) browserType = playwright.webkit();
        browser = browserType.launch(new BrowserType.LaunchOptions().setHeadless(true));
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
    private final List<DocumentMessageViewDto> messages = new ArrayList<>();
    private final AtomicInteger reads = new AtomicInteger();
    private final AtomicInteger countReads = new AtomicInteger();
    private boolean failSend;
    private String csrf;
    private String postedBody;
    private SignRequestStatus requestStatus = SignRequestStatus.pending;
    private boolean loadingWorkspace;

    private final List<Long> acknowledgements = new ArrayList<>();

    @BeforeEach
    void setup() {
        messages.add(message(1L, "Une remarque <script>alert(1)</script>", true));
        Browser.NewPageOptions options = new Browser.NewPageOptions().setViewportSize(1200, 900);
        if ("webkit".equals(System.getProperty("esup.test.browser"))) {
            options.setDeviceScaleFactor(3).setIsMobile(true).setHasTouch(true);
        }
        page = browser.newPage(options);
        page.setDefaultTimeout(10000);
        page.onPageError(errors::add);
        page.addInitScript("""
            window.resizeObserverErrors = [];
            window.messageResizeCallbacks = [];
            const NativeResizeObserver = window.ResizeObserver;
            window.ResizeObserver = class extends NativeResizeObserver {
                constructor(callback) {
                    super(callback);
                    window.messageResizeCallbacks.push(() => callback([], this));
                }
            };
            window.addEventListener('error', event => {
                if (event.message.includes('ResizeObserver')) {
                    window.resizeObserverErrors.push(event.message);
                }
            });
            """);
        page.route("http://signature.test/**", route -> {
            String path = URI.create(route.request().url()).getPath();
            try {
                if (path.equals("/") || path.equals("/user/signrequests/42")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(fixture()));
                } else if (path.endsWith("/messages/acknowledge")) {
                    assertEquals("test-csrf", route.request().headers().get("x-csrf-token"));
                    acknowledgements.add(Long.valueOf(parameter(route.request().postData(), "commentId")));
                    route.fulfill(new Route.FulfillOptions().setStatus(204));
                } else if (path.endsWith("/messages/count")) {
                    countReads.incrementAndGet();
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(render("count")));
                } else if (path.startsWith("/user/signrequests/42/messages")) {
                    if (route.request().method().equals("POST")) {
                        csrf = route.request().headers().get("x-csrf-token");
                        postedBody = route.request().postData();
                        if (failSend) {
                            route.fulfill(new Route.FulfillOptions().setStatus(500).setContentType("text/html").setBody(""));
                            return;
                        }
                        if (path.endsWith("/delete")) messages.removeIf(message -> message.getCommentId().equals(1L));
                        else if (path.endsWith("/update")) messages.getFirst().setText(parameter(postedBody, "comment"));
                        else {
                            DocumentMessageViewDto added = message((long) messages.size() + 1, parameter(postedBody, "comment"), false);
                            if (postedBody.contains("pageNumber=")) {
                                added.setType("annotation");
                                added.setPageNumber(Integer.valueOf(parameter(postedBody, "pageNumber")));
                                added.setPosX(Integer.valueOf(parameter(postedBody, "posX")));
                                added.setPosY(Integer.valueOf(parameter(postedBody, "posY")));
                            }
                            added.setOwn(true);
                            messages.add(added);
                        }
                    } else reads.incrementAndGet();
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(render("update")));
                } else if (path.equals("/test-bootstrap.js")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody("""
                        import '/js/modules/signrequests/DocumentMessages.js?version=@resource.version@';
                        import {CommentManager} from '/js/modules/ui/signrequests/CommentManager.js?version=@resource.version@';
                        import {SignToolbar} from '/js/modules/ui/signrequests/SignToolbar.js?version=@resource.version@';
                        window.manager = new CommentManager({}, {
                            getPdfViewer: () => ({scale: 2, pdfDiv: document.getElementById('es-id-pdf'), animateScrollToPosition: top => {window.focusTop = top;}}),
                            isEditable: () => true
                        });
                        manager.bind('.testMessages');
                        manager.getPageOffsets = () => ({top: 100, left: 10});
                        manager.refresh();
                        window.toolbar = new SignToolbar();
                        toolbar.bindDocumentToolsPosition();
                        """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion())));
                } else {
                    String resource = "static" + path;
                    if (path.startsWith("/vendor/")) {
                        resource = PlaywrightTestSupport.vendorResource(path);
                    }
                    try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
                        assertNotNull(input, resource);
                        if (path.endsWith(".woff2") || path.endsWith(".woff")) {
                            route.fulfill(new Route.FulfillOptions().setContentType("font/woff2").setBodyBytes(input.readAllBytes()));
                            return;
                        }
                        String type = "text/javascript";
                        if (path.endsWith(".css")) type = "text/css";
                        route.fulfill(new Route.FulfillOptions().setContentType(type).setBody(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
                    }
                }
            } catch (Exception e) { throw new IllegalStateException(e); }
        });
        page.clock().install();
        page.navigate("http://signature.test/");
        page.waitForFunction("() => window.manager != null");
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
    void focusesComposerWhenOpeningWithMessageToggle() {
        page.locator("#es-id-message-toggle").click();
        assertThat(page.locator("#es-id-message-text")).isFocused();
    }

    @Test
    void sendsEditsAndDeletesWithoutNavigationAndEscapesContent() {
        page.locator("#es-id-message-toggle").click();
        assertThat(page.locator("#es-message-comment-1")).containsText("<script>alert(1)</script>");
        assertThat(page.locator("#es-id-message-panel script")).hasCount(0);
        page.locator("#es-id-message-options-toggle").click();
        page.locator("#es-id-message-force-email").check();
        page.locator("#es-id-message-options-toggle").click();
        page.locator("#es-id-message-text").fill("Message envoyé");
        page.locator("#es-id-message-send").click();
        assertThat(page.locator("#es-message-comment-2")).containsText("Message envoyé");
        assertThat(page.locator("#es-message-header-comment-2 strong")).hasText("Alice");
        assertTrue((Boolean) page.locator("#es-message-comment-2").evaluate("element => element.getBoundingClientRect().left > element.parentElement.getBoundingClientRect().left"));
        assertTrue((Boolean) page.locator("#es-message-comment-1").evaluate("element => Math.abs(element.getBoundingClientRect().left - element.parentElement.getBoundingClientRect().left) < 1"));
        assertTrue((Boolean) page.locator("#es-id-message-list").evaluate("element => Array.from(element.querySelectorAll('.es-message')).every(message => Math.abs(message.getBoundingClientRect().width - element.getBoundingClientRect().width * .9) < 1)"));
        assertThat(page.locator("#es-message-context-comment-1")).isVisible();
        assertThat(page.locator("#es-message-context-comment-2")).hasText("Message");
        assertTrue((Boolean) page.locator("#es-message-context-comment-2").evaluate("element => element.getBoundingClientRect().right <= element.nextElementSibling.getBoundingClientRect().left"));
        assertTrue((Boolean) page.locator("#es-message-menu-2").evaluate("element => Math.abs(element.getBoundingClientRect().right - element.parentElement.getBoundingClientRect().right) < 1"));
        assertThat(page.locator("#es-id-message-text")).hasValue("");
        assertEquals("test-csrf", csrf);
        assertTrue(postedBody.contains("forceSend=true"));
        assertEquals("http://signature.test/", page.url());
        assertThat(page.locator("#es-id-message-count")).hasText("2");
        assertThat(page.locator("#es-id-message-arrival-dot")).isHidden();
        assertThat(page.locator("#es-message-comment-2")).hasCSS("background-color", "rgb(220, 248, 198)");
        page.locator("#es-message-menu-1").click();
        page.locator("#es-message-editor-1").fill("Texte modifié");
        page.locator("#es-message-edit-1 button").click();
        assertThat(page.locator("#es-message-comment-1 .es-message-text")).hasText("Texte modifié");
        page.locator("#es-message-menu-1").click();
        page.locator("#es-message-delete-1 button").click();
        assertThat(page.locator("#es-message-comment-1")).hasCount(0);
        assertThat(page.locator("#es-id-message-count")).hasText("1");
    }

    @Test
    void pdfCompletionDoesNotWaitForTheLoadingAnimation() {
        page.evaluate("""
            () => {
                const progress = document.createElement('div');
                progress.id = 'es-id-pdf-progress-bar';
                progress.className = 'es-progress-visible';
                progress.style.transition = 'opacity 10s linear';
                document.body.append(progress);
            }
            """);
        assertThat(page.locator("#es-id-pdf-progress-bar")).hasCSS("opacity", "1");
        assertTrue((Boolean) page.evaluate("""
            async () => {
                const {PdfRendererController} = await import('/js/modules/utils/pdf/PdfRendererController.js?version=@resource.version@');
                const events = [];
                const viewer = {
                    renderFinishedFired: false, renderComplete: false, renderScale: 1,
                    applyScaleWithoutRerender: () => {}, enableScrollBtn: () => {},
                    progressController: {stopProgress: () => {}},
                    fireEvent: event => events.push(event)
                };
                const renderer = new PdfRendererController(viewer);
                renderer.clearInitialRenderTransform = () => {};
                renderer.postRenderAll = async () => {};
                renderer.ensureAllTextLayers = () => {};
                await renderer.finishInitialRender();
                return viewer.renderComplete && events.join(',') === 'renderFinished,renderComplete'
                    && Number(getComputedStyle(document.getElementById('es-id-pdf-progress-bar')).opacity) > 0;
            }
            """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion())));
    }

    @Test
    void loadingStateShowsDisabledControlsBeforeRevealingPdf() {
        page.evaluate("""
            async () => {
                const {SignWorkspaceController} = await import('/js/modules/ui/signrequests/SignWorkspaceController.js?version=@resource.version@');
                const workspace = Object.create(SignWorkspaceController.prototype);
                workspace.isPdf = true;
                workspace.signable = false;
                workspace.pdfViewer = {renderComplete: false, renderFailed: false, pdfDiv: document.getElementById('es-id-pdf')};
                workspace.draftRestorationComplete = true;
                workspace.setToolsBarDisabled = disabled => document.getElementById('es-id-prev').disabled = disabled;
                workspace.updateAnnotationActionButtonsAvailability = () => {};
                const inspector = document.createElement('aside');
                inspector.id = 'es-id-signature-panel-host';
                inspector.textContent = 'Signature';
                const progress = document.createElement('div');
                progress.id = 'es-id-pdf-progress-bar';
                progress.className = 'es-progress-visible';
                document.getElementById('es-id-workspace').append(inspector, progress);
                window.loadingWorkspace = workspace;
                workspace.beginPdfRender();
            }
            """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
        assertThat(page.locator("#es-id-nav-tools")).isHidden();
        assertThat(page.locator("#es-id-tools")).isHidden();
        page.clock().runFor(10001);
        assertEquals(0, countReads.get());
        page.evaluate("() => { document.body.classList.add('es-signrequest-ui-ready'); document.getElementById('es-id-pdf').style.opacity = '1'; }");
        assertThat(page.locator("#es-id-nav-tools")).isVisible();
        assertThat(page.locator("#es-id-signature-panel-host")).isVisible();
        assertThat(page.locator("#es-id-document-tools-overlay")).hasCSS("opacity", "0.55");
        assertThat(page.locator("#es-id-document-tools-overlay")).hasAttribute("inert", "");
        assertThat(page.locator("#es-id-pdf")).hasCSS("opacity", "0");
        page.evaluate("() => { loadingWorkspace.setPdfRenderComplete(true); loadingWorkspace.releaseToolsLoadingState(); }");
        assertThat(page.locator("#es-id-prev")).isDisabled();
        page.evaluate("() => { document.getElementById('es-id-pdf-progress-bar').classList.remove('es-progress-visible'); loadingWorkspace.pdfViewer.renderComplete = true; loadingWorkspace.draftRestorationComplete = false; loadingWorkspace.completePdfRender(); }");
        assertThat(page.locator("#es-id-pdf")).hasCSS("opacity", "0");
        assertThat(page.locator("#es-id-pdf-progress-bar")).hasCSS("opacity", "1");
        page.evaluate("() => { loadingWorkspace.draftRestorationComplete = true; loadingWorkspace.releaseToolsLoadingState(); }");
        assertThat(page.locator("#es-id-prev")).isEnabled();
        assertEquals(false, page.locator("#es-id-document-tools-overlay").evaluate("element => element.inert"));
        assertThat(page.locator("#es-id-pdf")).hasCSS("opacity", "1");
        assertThat(page.locator("#es-id-pdf-progress-bar")).isHidden();
        assertThat(page.locator("#es-id-pdf")).hasCSS("transition-duration", "0.16s");
        assertThat(page.locator("#es-id-pdf")).hasCSS("transition-delay", "0s");
        page.emulateMedia(new Page.EmulateMediaOptions().setReducedMotion(com.microsoft.playwright.options.ReducedMotion.REDUCE));
        assertThat(page.locator("#es-id-pdf")).hasCSS("transition-duration", "0s");
        page.waitForCondition(() -> countReads.get() > 0);
        page.evaluate("() => { loadingWorkspace.beginPdfRender(); loadingWorkspace.pdfViewer.renderFailed = true; loadingWorkspace.releaseToolsLoadingState(); }");
        assertThat(page.locator("#es-id-prev")).isDisabled();
        page.evaluate("""
            () => loadingWorkspace.showPdfRenderError(new Error('PDF unavailable'), {
                probableCause: 'PDF unavailable', technicalDetail: 'HTTP 503', browser: 'Chromium', pdfJsVersion: 'test'
            })
            """);
        assertThat(page.locator("#es-id-pdf-render-error")).isVisible();
    }

    @Test
    void acknowledgesDisplayedMessagesWithoutInteractionWhileKeepingTheArrivalDot() {
        page.clock().runFor(10001);
        assertTrue(acknowledgements.isEmpty());
        page.locator("#es-id-message-toggle").click();
        page.waitForCondition(() -> acknowledgements.contains(1L));
        page.locator("#es-id-message-window-close").click();
        messages.add(message(2L, "Message reçu en direct", false));
        page.clock().runFor(10001);
        assertThat(page.locator("#es-message-comment-2")).isInViewport();
        page.waitForCondition(() -> acknowledgements.contains(2L));
        assertThat(page.locator("#es-id-message-arrival-dot")).isVisible();
        page.locator("#es-id-message-text").click();
        page.waitForCondition(() -> acknowledgements.contains(2L));
    }

    @Test
    void acknowledgesInitiallyRenderedMessagesEvenWhenRefreshingTheThreadFails() {
        page.route("**/user/signrequests/42/messages", route -> route.fulfill(new Route.FulfillOptions().setStatus(503)));
        page.locator("#es-id-message-toggle").click();
        assertThat(page.locator("#es-message-comment-1")).isInViewport();
        page.waitForCondition(() -> acknowledgements.contains(1L));
        assertEquals(0, reads.get());
    }

    @Test
    void acknowledgesOnReturningToTheVisibleTabBeforeAnyRefresh() {
        page.evaluate("() => { window.testTabHidden = true; Object.defineProperty(document, 'hidden', {get: () => window.testTabHidden}); }");
        page.locator("#es-id-message-toggle").click();
        assertTrue(acknowledgements.isEmpty());
        assertEquals(0, reads.get());
        page.route("**/user/signrequests/42/messages", route -> route.fulfill(new Route.FulfillOptions().setStatus(503)));
        page.evaluate("() => { window.testTabHidden = false; document.dispatchEvent(new Event('visibilitychange')); }");
        page.waitForCondition(() -> acknowledgements.contains(1L));
        assertEquals(0, reads.get());
    }

    @Test
    void sendButtonStaysCircularWithItsIconCentered() {
        page.locator("#es-id-message-toggle").click();
        for (int width : new int[]{1200, 600}) {
            page.setViewportSize(width, 900);
            page.locator("#es-id-message-text").fill("Ligne 1\nLigne 2\nLigne 3");
            assertTrue((Boolean) page.locator("#es-id-message-send").evaluate("""
                element => {
                    const button = element.getBoundingClientRect();
                    const icon = element.querySelector('i').getBoundingClientRect();
                    return Math.abs(button.width - button.height) < 1
                        && Math.abs(button.left + button.width / 2 - icon.left - icon.width / 2) < 1
                        && Math.abs(button.top + button.height / 2 - icon.top - icon.height / 2) < 1;
                }
                """));
        }
    }

    @Test
    void firstOpeningStartsAtTheLatestMessageWithoutUnreadBanner() {
        for (long i = 2; i < 25; i++) messages.add(message(i, "Message long\n".repeat(8), false));
        page.reload();
        page.waitForFunction("() => window.manager != null");
        page.locator("#es-id-message-toggle").click();
        page.waitForCondition(() -> reads.get() > 0);
        assertThat(page.locator("#es-message-comment-24")).isInViewport();
        assertThat(page.locator("#es-id-message-unread")).isHidden();
        assertThat(page.locator("#es-id-message-arrival-dot")).isHidden();
    }

    @Test
    void pollingPreservesDraftAndRevealsIncomingMessagesEvenWhenCollapsed() {
        page.locator("#es-id-message-toggle").click();
        assertThat(page.locator("#es-id-message-list")).isVisible();
        page.waitForCondition(() -> reads.get() > 0);
        page.locator("#es-id-message-text").fill("Brouillon");
        for (long i = 2; i < 25; i++) messages.add(message(i, "Message long\n".repeat(8), false));
        page.clock().runFor(10001);
        assertThat(page.locator("#es-message-comment-24")).hasCount(1);
        page.locator("#es-id-message-scroll").evaluate("element => {element.scrollTop = 0;}");
        messages.add(message(25L, "Nouveau message entrant", false));
        page.clock().runFor(10001);
        assertThat(page.locator("#es-id-message-unread")).isHidden();
        assertThat(page.locator("#es-id-message-arrival-dot")).isVisible();
        assertThat(page.locator("#es-message-comment-25")).isInViewport();
        assertThat(page.locator("#es-id-message-text")).hasValue("Brouillon");
        page.locator("#es-id-message-header-toggle").click();
        int before = reads.get();
        int beforeCount = countReads.get();
        messages.add(message(26L, "Message reçu lorsque le panneau est replié", false));
        page.clock().runFor(20001);
        page.waitForCondition(() -> reads.get() > before);
        assertTrue(countReads.get() > beforeCount);
        assertThat(page.locator("#es-id-message-count")).hasText("26");
        messages.add(message(27L, "Message suivant", false));
        page.clock().runFor(10001);
        assertThat(page.locator("#es-id-message-count")).hasText("27");
        assertThat(page.locator("#es-message-comment-27")).hasCount(1);
        assertThat(page.locator("#es-message-comment-27")).isInViewport();
        assertThat(page.locator("#es-id-message-text")).hasValue("Brouillon");
    }

    @Test
    void failureKeepsDraftAndAnnotationFocusUsesDocumentCoordinates() {
        page.locator("#es-id-message-toggle").click();
        failSend = true;
        page.locator("#es-id-message-text").fill("À conserver");
        page.locator("#es-id-message-send").click();
        assertThat(page.locator("#es-id-message-error")).isVisible();
        assertThat(page.locator("#es-id-message-text")).hasValue("À conserver");
        page.locator("#es-message-comment-1").click();
        assertEquals(120, ((Number) page.evaluate("() => window.focusTop")).intValue());
        assertThat(page.locator("#es-message-point-1")).hasCount(1);
        page.locator("#es-id-message-header-toggle").click();
        assertThat(page.locator("#es-message-point-1")).isVisible();
        page.locator("#es-message-point-1").press("Enter");
        assertThat(page.locator("#es-id-message-panel")).isVisible();
    }

    @Test
    void opensAndFocusesTheStatusMessageAfterLoadingWithoutReopeningOnRefresh() {
        for (String status : List.of("refused", "expired", "completed")) {
            requestStatus = SignRequestStatus.valueOf(status);
            loadingWorkspace = true;
            messages.clear();
            for (long id = 1; id <= 40; id++) messages.add(message(id, "Message " + id, false));
            DocumentMessageViewDto statusMessage = messages.get(14);
            statusMessage.setType("refusal");
            statusMessage.setContext("refusal");
            String expectedBadge = "Motif de refus";
            if (status.equals("expired")) {
                statusMessage.setType("expiration");
                statusMessage.setContext("expiration");
                expectedBadge = "Demande expirée";
            }
            statusMessage.setOwn(true);
            statusMessage.setEditable(false);
            statusMessage.setDeletable(false);
            page.reload();
            page.waitForFunction("() => window.manager != null");
            assertThat(page.locator("#es-id-message-body")).isHidden();
            page.evaluate("""
                () => {
                    document.body.classList.remove('es-pdf-render-mode');
                    document.dispatchEvent(new CustomEvent('es-signrequest-workspace-ready'));
                    document.getElementById('es-id-message-header-toggle').focus();
                }
                """);
            assertThat(page.locator("#es-id-message-body")).isVisible();
            assertThat(page.locator("#es-message-comment-15")).isFocused();
            assertFalse(acknowledgements.contains(40L));
            assertThat(page.locator("#es-message-context-comment-15 .badge")).hasText(expectedBadge);
            assertTrue((Boolean) page.evaluate("""
                () => {
                    const message = document.getElementById('es-message-comment-15');
                    const scroll = document.getElementById('es-id-message-scroll');
                    const bounds = message.getBoundingClientRect();
                    const viewport = scroll.getBoundingClientRect();
                    const color = getComputedStyle(message).backgroundColor;
                    return bounds.top >= viewport.top && bounds.bottom <= viewport.bottom
                        && color !== getComputedStyle(document.getElementById('es-message-comment-16')).backgroundColor;
                }
                """));
            page.locator("#es-id-message-window-close").click();
            page.clock().runFor(10000);
            assertThat(page.locator("#es-id-message-body")).isHidden();
        }
    }

    @Test
    void createsAnnotationThroughTheSameThreadWithoutReloading() {
        page.evaluate("document.getElementById('es-id-comment-div').style.display = 'block'");
        assertThat(page.locator("#es-id-comment-title")).hasText(translatedMessage("documentMessages.type.annotation"));
        assertThat(page.locator("#es-id-comment-div")).isVisible();
        page.locator("#es-id-postit-comment").fill("Vérifier ce point");
        page.evaluate("""
            async () => {
                document.getElementById('es-id-comment-pos-x').value = '40';
                document.getElementById('es-id-comment-pos-y').value = '60';
                document.getElementById('es-id-comment-page-number').value = '2';
                await manager.saveComment();
            }
            """);
        assertThat(page.locator("#es-message-comment-2")).hasAttribute("data-page-number", "2");
        assertThat(page.locator("#es-message-context-comment-2")).hasText(translatedMessage("documentMessages.type.annotation"));
        assertThat(page.locator("#es-id-postit-comment")).hasValue("");
        assertThat(page.locator("#es-message-point-2")).hasCount(1);
        assertTrue(postedBody.contains("posX=40"));
        assertTrue(postedBody.contains("posY=60"));
        assertEquals("http://signature.test/", page.url());
    }

    @Test
    void collapsedConversationStaysAtTheLeftAndExpandsToTheAvailableHeight() {
        assertThat(page.locator("#es-id-tools #es-id-message-toggle")).hasCount(0);
        assertThat(page.locator("#es-id-document-tools-overlay > #es-id-message-panel")).hasCount(1);
        assertThat(page.locator("#es-id-message-panel")).hasCount(1);
        assertThat(page.locator("#es-id-message-count")).hasText("1");
        assertThat(page.locator("#es-id-sign-buttons #es-id-message-toggle")).hasCount(1);
        messages.getFirst().setCreatedAt(new Date());
        for (int width : List.of(1200, 390)) {
            page.setViewportSize(width, 900);
            assertThat(page.locator("#es-id-message-panel")).isVisible();
            assertThat(page.locator("#es-id-message-body")).isHidden();
            assertThat(page.locator("#es-id-message-header-toggle")).hasAttribute("aria-expanded", "false");
            page.locator("#es-id-message-header-toggle").click();
            assertThat(page.locator("#es-id-message-body")).isVisible();
            assertThat(page.locator("#es-id-message-toggle")).hasAttribute("aria-expanded", "true");
            assertThat(page.locator("#es-message-date-comment-1")).hasText(translatedMessage("documentMessages.today"));
            assertEquals(true, page.evaluate("""
                () => {
                    const panel = document.getElementById('es-id-message-body').getBoundingClientRect();
                    const capsule = document.getElementById('es-id-message-header-toggle').getBoundingClientRect();
                    const tools = document.getElementById('es-id-tools').getBoundingClientRect();
                    const workspace = document.getElementById('es-id-workspace').getBoundingClientRect();
                    return panel.left >= workspace.left && Math.abs(panel.left - capsule.left) < 1
                        && panel.right <= innerWidth && Math.abs(workspace.bottom - panel.bottom - 8) <= 2
                        && panel.width > capsule.width && panel.top >= capsule.bottom
                        && (innerWidth < 576 || panel.top >= tools.bottom);
                }
                """));
            assertEquals(true, page.evaluate("""
                () => {
                    const header = document.getElementById('es-id-message-header-toggle').getBoundingClientRect();
                    const tools = document.getElementById('es-id-tools').getBoundingClientRect();
                    if (innerWidth < 576) {
                        const actions = document.getElementById('es-id-nav-tools-actions').getBoundingClientRect();
                        return Math.abs(header.top + header.height / 2 - actions.top - actions.height / 2) < 1;
                    }
                    return header.right <= tools.left && Math.abs(header.top - tools.top) < 1;
                }
                """));
            page.locator("#es-id-message-header-toggle").click();
        }
    }

    @Test
    void capsuleLayoutSettlesWithoutResizeObserverErrors() {
        page.clock().resume();
        for (int width : List.of(1200, 1000, 992, 980, 390, 1200)) {
            page.setViewportSize(width, 900);
            page.locator("#es-id-message-header-toggle").click();
            page.waitForTimeout(300);
            page.evaluate("""
                () => {
                    window.capsuleLayoutChanges = 0;
                    window.capsuleLayoutObserver = new MutationObserver(records => {
                        window.capsuleLayoutChanges += records.length;
                    });
                    for (const id of ['es-id-tools', 'es-id-message-panel']) {
                        window.capsuleLayoutObserver.observe(document.getElementById(id),
                            {attributes: true, attributeFilter: ['style']});
                    }
                }
                """);
            page.waitForTimeout(200);
            assertEquals(0, ((Number) page.evaluate("window.capsuleLayoutChanges")).intValue());
            page.evaluate("window.capsuleLayoutObserver.disconnect()");
        }
        assertEquals(List.of(), page.evaluate("window.resizeObserverErrors"));
        assertTrue(((Number) page.evaluate("window.messageResizeCallbacks.length")).intValue() >= 2);
        assertEquals(0, ((Number) page.evaluate("""
            () => {
                document.getElementById('es-id-tools').style.setProperty('--es-message-tools-width', '1px');
                document.getElementById('es-id-message-panel').style.setProperty('--es-message-available-height', '1px');
                const mutations = new MutationObserver(() => {});
                for (const id of ['es-id-tools', 'es-id-message-panel']) {
                    mutations.observe(document.getElementById(id),
                        {attributes: true, attributeFilter: ['style']});
                }
                try {
                    for (const callback of window.messageResizeCallbacks) callback();
                    return mutations.takeRecords().length;
                } finally {
                    mutations.disconnect();
                }
            }
            """)).intValue());
    }

    @Test
    void recordsErrorReceptionAndNativeAlertLifecycle() throws Exception {
        page.navigate("http://signature.test/user/signrequests/42");
        page.clock().resume();
        String globalUi = new ClassPathResource("static/js/modules/ui/GlobalUi.js").getContentAsString(StandardCharsets.UTF_8);
        int start = globalUi.indexOf("window.onerror = ");
        int end = globalUi.indexOf("\n        };", start);
        String handler = globalUi.substring(start, end + 11);
        page.evaluate("""
            handler => {
                window.diagnosticReports = [];
                const owner = {stringifyClientError: () => null,
                    reportClientSideError: error => window.diagnosticReports.push(JSON.parse(JSON.stringify(error)))};
                new Function('applicationEmail', handler).call(owner, '');
            }
            """, handler);
        java.util.concurrent.atomic.AtomicReference<Dialog> dialog = new java.util.concurrent.atomic.AtomicReference<>();
        page.onDialog(dialog::set);
        page.evaluate("""
            () => setTimeout(() => window.dispatchEvent(new ErrorEvent('error', {
                message: 'ResizeObserver loop completed with undelivered notifications.'
            })), 0)
            """);
        page.waitForCondition(() -> dialog.get() != null);
        page.waitForTimeout(200);
        dialog.get().dismiss();
        page.waitForFunction("window.diagnosticReports.length === 2");
        assertEquals(true, page.evaluate("""
            () => {
                const first = diagnosticReports[0].msg;
                const last = diagnosticReports[1].msg;
                const snapshot = JSON.parse(last.split('ResizeObserverDiagnostics: ')[1]);
                const opened = snapshot.timeline.findLast(event => event.type === 'alert-open');
                const closed = snapshot.timeline.findLast(event => event.type === 'alert-close');
                return first.includes('error-received') && first.includes('alert-open')
                    && !first.includes('alert-close') && last.includes('phase: alert-closed')
                    && closed.time >= opened.time && snapshot.capturedAt >= closed.time;
            }
            """));
    }

    @Test
    void capturesTransientContentSizeBeforeErrorWithoutResizeDelivery() {
        page.navigate("http://signature.test/user/signrequests/42");
        page.clock().resume();
        page.evaluate("""
            () => {
                const target = document.createElement('div');
                target.id = 'es-test-transient';
                target.style.cssText = 'position:absolute;width:100px;height:20px';
                document.getElementById('es-id-pdf').append(target);
                window.transientDeliveries = 0;
                window.transientObserver = new ResizeObserver(() => transientDeliveries++);
                transientObserver.observe(target);
            }
            """);
        page.waitForFunction("window.transientDeliveries > 0");
        assertEquals(true, page.evaluate("""
            async () => {
                const target = document.getElementById('es-test-transient');
                const deliveries = transientDeliveries;
                target.style.width = '120px';
                await Promise.resolve();
                target.style.width = '100px';
                await Promise.resolve();
                window.dispatchEvent(new ErrorEvent('error', {message: 'ResizeObserver loop completed with undelivered notifications.'}));
                const snapshot = window.esResizeObserverDiagnostics();
                const changes = snapshot.dimensionChanges.filter(change => change.target.includes('es-test-transient'));
                const last = changes[changes.length - 1];
                return changes.some(change => change.after.content[0] === 120)
                    && last.after.content[0] === 100 && transientDeliveries === deliveries
                    && last.time <= snapshot.timeline.findLast(event => event.type === 'error-received').time;
            }
            """));
        page.evaluate("window.transientObserver.disconnect()");
    }

    @Test
    void mobilePollingKeepsObservedContentStable() {
        page.navigate("http://signature.test/user/signrequests/42");
        page.clock().resume();
        for (int width : List.of(428, 393, 280)) {
            page.setViewportSize(width, 695);
            page.waitForTimeout(15000);
            assertEquals(List.of(), page.evaluate("window.resizeObserverErrors"),
                    String.valueOf(page.evaluate("JSON.stringify(window.esResizeObserverDiagnostics())")));
        }
        assertTrue(countReads.get() >= 3);
    }

    @Test
    void capturesNativeResizeObserverDiagnosticsOnSignRequestPage() {
        page.navigate("http://signature.test/user/signrequests/42");
        page.clock().resume();
        page.waitForFunction("() => window.esResizeObserverDiagnostics?.().recent.length > 0");
        page.evaluate("document.getElementById('es-id-pdf').setAttribute('aria-busy', 'true')");
        assertEquals(true, page.evaluate("""
            () => {
                const snapshot = window.esResizeObserverDiagnostics();
                return snapshot.pdf.busy === 'true'
                    && snapshot.observed.some(observer => observer.targets.some(target => target.current != null && target.lastNotified != null))
                    && snapshot.source.includes('ResizeObserverDiagnostics.js?version=')
                    && snapshot.recent.some(trace => trace.origin.includes('DocumentMessages.js'))
                    && snapshot.recent.some(trace => trace.targets.some(target => target.target.includes('es-id-tools')));
            }
            """));
    }

    @Test
    void signatureToolbarAndPlacementsSettleWithoutResizeObserverErrors() throws Exception {
        page.clock().resume();
        page.addScriptTag(new Page.AddScriptTagOptions().setContent(new ClassPathResource("static/vendor/konva/konva.min.js").getContentAsString(StandardCharsets.UTF_8)));
        page.addScriptTag(new Page.AddScriptTagOptions().setContent(new ClassPathResource("static/js/modules/utils/PlacementInteractions.js").getContentAsString(StandardCharsets.UTF_8)));
        page.addScriptTag(new Page.AddScriptTagOptions().setContent(new ClassPathResource("static/vendor/overlayscrollbars/browser/overlayscrollbars.browser.es6.js").getContentAsString(StandardCharsets.UTF_8)));
        page.addStyleTag(new Page.AddStyleTagOptions().setContent(new ClassPathResource("static/vendor/overlayscrollbars/styles/overlayscrollbars.css").getContentAsString(StandardCharsets.UTF_8)));
        page.evaluate("""
            async () => {
                await import('/js/modules/bootstrap/ScrollbarsBootstrap.js?version=@resource.version@');
                toolbar.bind();
                const pdf = document.getElementById('es-id-pdf');
                pdf.style.width = '800px';
                pdf.style.height = '1100px';
                for (let index = 0; index < 3; index++) {
                    const placement = document.createElement('div');
                    placement.id = 'es-test-placement-' + index;
                    placement.className = 'es-cross position-absolute';
                    Object.assign(placement.style, {left: (40 + index * 100) + 'px', top: '100px', width: '100px', height: '50px'});
                    pdf.append(placement);
                    placementInteractions.drag(placement, {containment: '#es-id-pdf'});
                    placementInteractions.resize(placement, {handles: 'e, s, se', minWidth: 20, minHeight: 20});
                }
            }
            """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
        page.locator("#es-test-placement-0").scrollIntoViewIfNeeded();
        BoundingBox placement = page.locator("#es-test-placement-0").boundingBox();
        page.mouse().move(placement.x + 20, placement.y + 20);
        page.mouse().down();
        page.mouse().move(placement.x + 60, placement.y + 50, new Mouse.MoveOptions().setSteps(8));
        page.mouse().up();
        page.waitForTimeout(100);
        BoundingBox movedPlacement = page.locator("#es-test-placement-0").boundingBox();
        assertTrue(movedPlacement.x > placement.x + 20);
        assertTrue(movedPlacement.y > placement.y + 10);
        BoundingBox handle = page.locator("#es-test-placement-0 > .es-placement-resizable-e").boundingBox();
        page.mouse().move(handle.x + handle.width / 2, handle.y + handle.height / 2);
        page.mouse().down();
        page.mouse().move(handle.x + handle.width / 2 + 60, handle.y + handle.height / 2, new Mouse.MoveOptions().setSteps(8));
        page.mouse().up();
        assertTrue(page.locator("#es-test-placement-0").boundingBox().width > placement.width + 40);
        for (int width : List.of(1200, 1000, 992, 980, 768, 576, 390, 1200)) {
            page.setViewportSize(width, 900);
            page.locator("#es-id-message-header-toggle").click();
            page.evaluate("""
                () => {
                    for (const element of document.querySelectorAll('[id^="es-test-placement-"]')) {
                        element.style.width = (80 + innerWidth / 10) + 'px';
                        element.classList.toggle('es-resize-locked');
                    }
                }
                """);
            page.waitForTimeout(200);
        }
        assertEquals(List.of(), page.evaluate("window.resizeObserverErrors"));
    }

    @Test
    void discussionRemainsClickableWithInsertionToolsOpenAfterPdfLoading() {
        page.evaluate("""
            () => {
                document.body.classList.add('es-pdf-render-mode', 'es-signrequest-ui-ready');
                const toggle = document.createElement('button');
                toggle.id = 'es-id-insert-tools-toggle';
                toggle.setAttribute('aria-expanded', 'true');
                document.getElementById('es-id-nav-tools-actions').append(toggle);
            }
            """);
        page.evaluate("() => document.body.classList.remove('es-pdf-render-mode')");
        for (int width : List.of(320, 390, 540)) {
            page.setViewportSize(width, 900);
            page.locator("#es-id-message-header-toggle").click();
            assertThat(page.locator("#es-id-message-body")).isVisible();
            page.locator("#es-id-message-header-toggle").click();
            assertThat(page.locator("#es-id-message-body")).isHidden();
        }
    }

    @Test
    void discussionCapsuleStaysBesideTheToolbarAtEveryWidth() {
        for (int width : List.of(1600, 1100, 950, 850, 838, 780, 768, 720, 650, 540, 390, 320)) {
            page.setViewportSize(width, 900);
            page.waitForFunction("""
                () => {
                    const header = document.getElementById('es-id-message-header-toggle').getBoundingClientRect();
                    const tools = document.getElementById('es-id-tools').getBoundingClientRect();
                    const workspace = document.getElementById('es-id-workspace-pdf');
                    const right = innerWidth < 992 ? document.documentElement.clientWidth
                        : workspace.getBoundingClientRect().left + workspace.clientWidth - parseFloat(getComputedStyle(workspace).paddingRight);
                    const toolbar = document.getElementById('es-id-tools');
                    if (innerWidth < 576) {
                        const actions = document.getElementById('es-id-nav-tools-actions').getBoundingClientRect();
                        return Math.abs(header.top + header.height / 2 - actions.top - actions.height / 2) < 1;
                    }
                    return Math.abs(header.top - tools.top) < 1 && header.right < tools.left
                        && tools.right <= right && header.left >= 0
                        && toolbar.scrollWidth <= toolbar.clientWidth + 1;
                }
                """);
            if (width >= 850) {
                assertTrue((Boolean) page.locator("#es-id-message-header-label").evaluate("element => element.clientWidth > 1"));
            }
        }
        assertThat(page.locator("#es-id-message-header-toggle")).hasAccessibleName(java.util.regex.Pattern.compile("Discussion.*"));
        page.setViewportSize(1600, 900);
        page.locator("#es-id-workspace-pdf").evaluate("element => element.style.paddingRight = '384px'");
        page.waitForFunction("""
            () => {
                const workspace = document.getElementById('es-id-workspace-pdf');
                const tools = document.getElementById('es-id-tools').getBoundingClientRect();
                const right = workspace.getBoundingClientRect().left + workspace.clientWidth - 384;
                return tools.right <= right && !document.getElementById('es-id-message-header-label').classList.contains('visually-hidden');
            }
            """);
    }

    @Test
    void modalKeepsItsDraftDuringPollingAndAfterAnError() {
        page.locator("#es-id-message-header-toggle").click();
        assertThat(page.locator("#es-message-comment-1 .es-message-anchor")).hasCount(0);
        assertThat(page.locator("#es-message-comment-1")).containsText(translatedMessage("documentMessages.type.annotation"));
        page.locator("#es-message-menu-1").click();
        assertThat(page.locator("#es-id-message-actions-modal")).isVisible();
        assertEquals(null, page.evaluate("() => window.focusTop"));
        page.locator("#es-message-editor-1").fill("Modification en cours");
        int before = reads.get();
        page.clock().runFor(20001);
        assertEquals(before, reads.get());
        assertThat(page.locator("#es-message-editor-1")).hasValue("Modification en cours");
        failSend = true;
        page.locator("#es-message-edit-1 button").click();
        assertThat(page.locator("#es-id-message-actions-error")).isVisible();
        assertThat(page.locator("#es-message-editor-1")).hasValue("Modification en cours");
        failSend = false;
        page.locator("#es-message-edit-1 button").click();
        assertThat(page.locator("#es-id-message-actions-modal")).isHidden();
        assertThat(page.locator("#es-message-comment-1 .es-message-text")).hasText("Modification en cours");
        page.locator("#es-message-comment-1").press("Enter");
        assertEquals(120, ((Number) page.evaluate("() => window.focusTop")).intValue());
    }

    @Test
    void arrivalDotBlinksForNewIncomingMessagesAndClearsAfterReading() {
        assertThat(page.locator("#es-id-message-arrival-dot")).isHidden();
        assertThat(page.locator("#es-id-message-thread .border-success")).hasCount(0);
        messages.add(message(2L, "Nouveau message", false));
        page.clock().runFor(10001);
        assertThat(page.locator("#es-id-message-count")).hasText("2");
        assertThat(page.locator("#es-id-message-arrival-dot")).isVisible();
        assertThat(page.locator("#es-id-message-arrival-dot")).hasCSS("animation-name", "es-message-arrival");
        assertThat(page.locator("#es-id-message-body")).isVisible();
        assertThat(page.locator("#es-message-comment-2")).hasCount(1);
        assertThat(page.locator("#es-message-comment-2")).isInViewport();
        assertThat(page.locator("#es-message-comment-2")).hasClass(java.util.regex.Pattern.compile(".*border-success.*"));
        page.locator("#es-id-message-text").click();
        assertThat(page.locator("#es-id-message-arrival-dot")).isHidden();
        page.clock().runFor(10001);
        assertThat(page.locator("#es-message-comment-2")).hasClass(java.util.regex.Pattern.compile(".*border-success.*"));
        assertThat(page.locator("#es-id-message-summary")).hasText("2 messages");
        page.locator("#es-id-message-window-close").click();
        assertThat(page.locator("#es-id-message-body")).isHidden();
        assertThat(page.locator("#es-id-message-thread .border-success")).hasCount(0);
        DocumentMessageViewDto own = message(3L, "Mon message depuis un autre onglet", false);
        own.setOwn(true);
        messages.add(own);
        page.clock().runFor(10001);
        assertThat(page.locator("#es-id-message-count")).hasText("3");
        assertThat(page.locator("#es-id-message-arrival-dot")).isHidden();
        assertThat(page.locator("#es-id-message-body")).isHidden();
        messages.removeIf(message -> message.getCommentId().equals(1L));
        messages.add(message(4L, "Autre message reçu", false));
        page.clock().runFor(10001);
        assertThat(page.locator("#es-id-message-arrival-dot")).isVisible();
        assertThat(page.locator("#es-id-message-body")).isVisible();
        assertThat(page.locator("#es-message-comment-4")).isInViewport();
        page.emulateMedia(new Page.EmulateMediaOptions().setReducedMotion(com.microsoft.playwright.options.ReducedMotion.REDUCE));
        assertThat(page.locator("#es-id-message-arrival-dot")).hasCSS("animation-name", "none");
        assertThat(page.locator("#es-message-comment-4")).hasClass(java.util.regex.Pattern.compile(".*border-success.*"));
        messages.add(message(5L, "Dernier message reçu", false));
        page.clock().runFor(10001);
        assertThat(page.locator("#es-message-comment-5")).hasClass(java.util.regex.Pattern.compile(".*border-success.*"));
        assertThat(page.locator("#es-id-message-thread .border-success")).hasCount(1);
        page.locator("#es-id-message-window-close").click();
        page.locator("#es-id-message-header-toggle").click();
        assertThat(page.locator("#es-id-message-thread .border-success")).hasCount(0);
    }

    @Test
    void documentToolbarKeepsItsOriginalAlignmentOnTheFirstPdfPage() {
        page.evaluate("""
            () => {
                const pdf = document.getElementById('es-id-pdf');
                pdf.style.width = '760px';
                pdf.style.marginLeft = '260px';
                const firstPage = document.createElement('div');
                firstPage.id = 'es-id-page_1';
                firstPage.style.width = '760px';
                pdf.append(firstPage);
            }
            """);
        assertToolbarAlignedWithPdf();
        page.locator("#es-id-message-header-toggle").click();
        assertToolbarAlignedWithPdf();
        page.locator("#es-id-message-window-close").click();
        assertToolbarAlignedWithPdf();
        page.evaluate("""
            () => {
                document.getElementById('es-id-pdf').style.width = '900px';
                document.getElementById('es-id-pdf').style.marginLeft = '180px';
                document.getElementById('es-id-page_1').style.width = '900px';
            }
            """);
        assertToolbarAlignedWithPdf();
    }

    private void assertToolbarAlignedWithPdf() {
        page.waitForFunction("""
            () => {
                const tools = document.getElementById('es-id-tools').getBoundingClientRect();
                const firstPage = document.getElementById('es-id-page_1').getBoundingClientRect();
                const pdf = document.getElementById('es-id-pdf').getBoundingClientRect();
                const workspace = document.getElementById('es-id-workspace-pdf');
                return Math.abs(tools.left + tools.width / 2 - firstPage.left - firstPage.width / 2) < 1
                    && Math.abs(tools.top + tools.height / 2 - pdf.top - workspace.scrollTop) < 1;
            }
            """);
    }

    private String fixture() {
        return """
                <!DOCTYPE html><html><head><meta charset='UTF-8'><meta name='_csrf_header' content='X-CSRF-TOKEN'><meta name='_csrf' content='test-csrf'>
                <link rel='stylesheet' href='/vendor/bootstrap/dist/css/bootstrap.min.css'><link rel='stylesheet' href='/vendor/@flaticon/flaticon-uicons/css/regular/rounded.css'><link rel='stylesheet' href='/css/layout.css'><link rel='stylesheet' href='/css/style.css'><link rel='stylesheet' href='/css/medias.css'>
                </head><body id='es-id-page' class='d-flex flex-column es-signrequest-page
                """ + loadingClass() + "'><main id='es-test-main'><div id='es-test-wrapper' class='es-wrapper'><div id='es-id-content' class='es-content-full es-page-layout es-layout-viewport es-main-content d-flex es-layout-signrequest es-signrequest-main-content'><div id='es-id-workspace' class='es-workspace d-flex flex-column position-relative mt-0'><div id='es-id-nav-tools' class='es-nav-tools d-flex flex-row flex-lg-column flex-wrap flex-sm-nowrap flex-shrink-0 rounded m-1 border'><div id='es-id-nav-tools-actions' class='es-tools-actions d-flex align-items-center w-100'></div></div>" + render("document-tools") + "<div id='es-id-workspace-pdf'><div id='es-id-pdf' class='position-relative'></div></div>" + render("annotation-form")
                + render("annotation-editor")
                + "</div></div></div></main><aside id='es-id-sign-buttons' class='position-absolute end-0 top-0'>" + render("message-panel-toggle") + "</aside>" + render("actions-modal")
                + "<script src='/js/modules/utils/ResizeObserverDiagnostics.js?version=" + PlaywrightTestSupport.resourceVersion() + "'></script><script src='/vendor/bootstrap/dist/js/bootstrap.bundle.min.js'></script><script type='module' src='/test-bootstrap.js'></script></body></html>";
    }

    private String render(String fragment) {
        SpringTemplateEngine engine = new SpringTemplateEngine();
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        engine.setTemplateResolver(resolver);
        ResourceBundleMessageSource bundle = new ResourceBundleMessageSource();
        bundle.setBasename("i18n/messages");
        bundle.setDefaultEncoding("UTF-8");
        bundle.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(bundle);
        MockServletContext servlet = new MockServletContext();
        WebContext context = new WebContext(JakartaServletWebApplication.buildApplication(servlet)
                .buildExchange(new MockHttpServletRequest(servlet), new MockHttpServletResponse()), Locale.FRENCH);
        SignRequestMessagesDto dto = new SignRequestMessagesDto();
        dto.setSignRequestId(42L);
        dto.setReadable(true);
        dto.setWritable(true);
        dto.setMessages(new ArrayList<>(messages));
        ShowSignRequestDto show = new ShowSignRequestDto();
        show.setUrlProfil("user");
        show.setToSignDocumentContentType("application/pdf");
        show.setViewedByCurrentUser(true);
        ShowSignRequestDto.SignRequestLightDto light = new ShowSignRequestDto.SignRequestLightDto();
        light.setId(42L);
        light.setStatus(requestStatus);
        context.setVariable("showSignRequest", show);
        context.setVariable("signRequestLight", light);
        context.setVariable("documentMessages", dto);
        context.setVariable("messageProfile", "user");
        context.setVariable("outOfBand", null);
        SignRequestFullDto full = new SignRequestFullDto();
        full.setSignable(false);
        context.setVariable("signRequestFull", full);
        if (fragment.equals("document-tools") || fragment.equals("annotation-editor")) {
            return engine.process("user/signrequests/includes/workspace", Set.of(fragment), context);
        }
        return engine.process("user/signrequests/cards/messages", Set.of(fragment), context);
    }

    private String loadingClass() {
        if (loadingWorkspace) return " es-pdf-render-mode";
        return "";
    }

    private DocumentMessageViewDto message(Long id, String text, boolean annotation) {
        DocumentMessageViewDto message = new DocumentMessageViewDto();
        message.setViewId("comment-" + id);
        message.setCommentId(id);
        message.setAuthorName("Alice");
        message.setText(text);
        message.setCreatedAt(new Date(0));
        message.setType("note");
        message.setContext("request");
        message.setEditable(true);
        message.setDeletable(true);
        if (annotation) {
            message.setType("annotation");
            message.setPageNumber(1);
            message.setPosX(20);
            message.setPosY(50);
        }
        return message;
    }

    private String parameter(String body, String name) {
        for (String pair : body.split("&")) {
            String[] parts = pair.split("=", 2);
            if (parts[0].equals(name)) return URLDecoder.decode(parts[1], StandardCharsets.UTF_8);
        }
        throw new IllegalArgumentException(name);
    }
}
