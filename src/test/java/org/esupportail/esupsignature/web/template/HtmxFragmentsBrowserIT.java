package org.esupportail.esupsignature.web.template;

import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/** Real HTMX transport/swaps under an enforced CSP, with controlled backend responses. */
class HtmxFragmentsBrowserIT {
    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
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
    void setup() {
        page = browser.newPage();
        page.setDefaultTimeout(10000);
        page.onPageError(errors::add);
        page.route("**/*", route -> {
            String path = java.net.URI.create(route.request().url()).getPath();
            if (path.equals("/")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                        .setHeaders(Map.of("Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self'"))
                        .setBody(fixture()));
            } else if (path.equals("/test-bootstrap.js")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody(bootstrap()));
            } else {
                String resource = "static" + path;
                if (path.startsWith("/vendor/")) {
                    resource = PlaywrightTestSupport.vendorResource(path);
                }
                try (InputStream stream = getClass().getClassLoader().getResourceAsStream(resource)) {
                    if (stream == null) {
                        route.fulfill(new Route.FulfillOptions().setStatus(404));
                    } else {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/javascript")
                                .setBody(new String(stream.readAllBytes(), StandardCharsets.UTF_8)));
                    }
                } catch (Exception exception) {
                    throw new IllegalStateException(path, exception);
                }
            }
        });
        page.navigate("http://signature.test/");
        page.waitForFunction("() => window.ready === true");
    }

    @AfterEach
    void cleanup() {
        try {
            assertEquals(List.of(), errors);
            assertEquals(true, page.evaluate("() => window.jQuery === undefined && window.$ === undefined"));
            assertEquals(List.of(), page.evaluate("() => window.cspViolations ?? []"));
        } finally {
            if (page != null) page.context().close();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "selfSignStart,selfSignDisplayForm,/user/wizard/wiz-start-sign/self",
            "fastStartSign,fastSignDisplayForm,/user/wizard/wiz-start-sign/fast",
            "workflowSignStart,workflowSignDisplayForm,/user/wizard/wiz-start-sign/workflow",
            "wizardFormStart,startFormDisplayForm,/user/wizard/wiz-start-form/7",
            "wizardWorkflowStart,workflowSignNextStepDisplay,/user/wizard/wiz-start-workflow",
            "wizardEnd,saveWorkflowDisplay,/user/wizard/wiz-save-workflow/55"
    })
    void wizardLoadsHtmlBeforeInitializingAndNeverExecutesResponseScripts(String method, String initializer, String path) {
        page.route("**" + path + "*", route -> route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                .setBody("<div id='es-id-test-loaded'>Loaded</div><script>window.responseScriptRan=true</script>")));
        page.evaluate("initializer => wizard[initializer] = () => { window.initializedAfterSwap = !!document.getElementById('es-id-test-loaded'); }", initializer);
        Request request = page.waitForRequest("**" + path + "*", () -> page.locator("[data-test-start='" + method + "']").click());
        assertEquals("GET", request.method());
        assertEquals("partial", request.headers().get("hx-request-type"));
        assertEquals("text/html", request.headers().get("accept"));
        assertEquals("XMLHttpRequest", request.headers().get("x-requested-with"));
        assertThat(page.locator("#es-id-test-loaded")).hasText("Loaded");
        page.waitForFunction("() => window.initializedAfterSwap === true");
        assertEquals(false, page.evaluate("() => window.responseScriptRan === true"));
        assertThat(page.locator("#es-id-test-wizard script")).hasCount(0);
    }

    @Test
    void wizardSaveKeepsModalOpenAndAllowsRetryAfterFailure() {
        page.route("**/user/wizard/wiz-save-signbook/44*", route -> route.fulfill(new Route.FulfillOptions()
                .setStatus(409).setContentType("application/json").setBody("{\"message\":\"Réduisez le titre\"}")));
        page.evaluate("""
                () => {
                    wizard.div.innerHTML = `<form id="es-id-save-workflow-form">
                        <input id="workflowName" required maxlength="255" value="Circuit">
                        <button id="es-id-save-workflow" type="button">Save</button></form>
                        <p id="es-wizard-save-error" class="d-none" data-error-message="Réessayez"
                            data-title-error-message="Titre trop long"></p>`;
                    wizard.modal = document.createElement('div');
                    wizard.initListeners();
                    wizard.saveWorkflowDisplay();
                    wizard.saveWorkflow();
                    const event = new Event('hide.bs.modal', {cancelable: true});
                    wizard.modal.dispatchEvent(event);
                    window.closePrevented = event.defaultPrevented;
                    window.saveDisabled = document.querySelector('#es-id-save-workflow').disabled;
                }
                """);
        assertEquals(true, page.evaluate("() => window.closePrevented && window.saveDisabled"));
        assertThat(page.locator("#es-wizard-save-error")).hasText("Réduisez le titre");
        assertThat(page.locator("#es-id-save-workflow")).isEnabled();
        page.locator("#es-id-save-workflow").click();
        assertThat(page.locator("#es-id-save-workflow")).isEnabled();
        page.evaluate("() => { document.querySelector('#workflowName').value = 'A'.repeat(256); wizard.saveWorkflow(); }");
        assertThat(page.locator("#es-wizard-save-error")).hasText("Titre trop long");
        assertThat(page.locator("#es-id-save-workflow")).isEnabled();
    }

    @Test
    void fastSignReuseInitializesBeforeCallingItsCallbackWithoutManualProcessing() {
        page.route("**/wiz-start-sign/fast*", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("text/html").setBody("<div id='es-id-test-loaded'>Fast</div>")));
        page.evaluate("""
                () => {
                    wizard.fastSignDisplayForm = () => window.fastFormInitialized = true;
                    wizard.fastStartSign(loaded => {
                        window.reuseReady = loaded === wizard && window.fastFormInitialized
                            && !!document.getElementById('es-id-test-loaded');
                    });
                }
                """);
        page.waitForFunction("() => window.reuseReady === true");
        assertThat(page.locator("#es-id-test-loaded")).hasText("Fast");
    }

    @ParameterizedTest
    @CsvSource({
            "home,es-id-to-sign-list,es-home-refresh,/user/home/documents",
            "global,es-id-ui-fragments-cache,es-ui-refresh,/ws-secure/ui/ui-data-fragments"
    })
    void startupWaitsForNativeInitializationAndSubsequentLoadsRemainImmediate(
            String mode, String targetId, String trigger, String path) {
        List<Request> requests = new ArrayList<>();
        String fragment = mode.equals("home")
                ? "<div data-home-bootstrap='{\"toSignSignBooks\":[]}'></div>"
                : "<div data-ui-bootstrap='{\"currentUser\":null}'></div>";
        page.route("**" + path, route -> {
            requests.add(route.request());
            route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(fragment));
        });
        page.evaluate("""
                async ([mode, targetId, trigger, path]) => {
                    const {HomeUi} = await import('/js/modules/ui/HomeUi.js');
                    document.getElementById(targetId)?.remove();
                    const host = document.createElement('div');
                    host.id = 'es-id-test-startup-host';
                    document.body.append(host);
                    const ui = mode === 'home' ? Object.create(HomeUi.prototype) : globalUi;
                    const load = () => mode === 'home' ? ui.loadHomeFragment() : ui.refreshUiFetchData();
                    let pending;
                    host.addEventListener('htmx:before:settle', () => {
                        window.initializedBeforeLoad = document.getElementById(targetId).hasAttribute('data-htmx-powered');
                        pending = load();
                    }, {once: true});
                    await window.htmx.swap({sourceElement: host, target: host, swap: 'innerHTML',
                        text: `<div id="${targetId}" hx-get="${path}" hx-trigger="${trigger}" hx-target="this"></div>`});
                    await pending;
                    await load();
                }
                """, List.of(mode, targetId, trigger, path));
        assertEquals(false, page.evaluate("() => window.initializedBeforeLoad"));
        assertEquals(2, requests.size());
        assertThat(page.locator("#" + targetId)).hasAttribute("data-htmx-powered", "true");
    }

    @Test
    void addStepKeepsTheJsonArrayAndCsrfContract() throws Exception {
        page.route("**/wiz-add-step-signbook/**", route -> route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                .setBody("<div id='es-id-test-loaded'>Step</div>")));
        Request request = page.waitForRequest("**/wiz-add-step-signbook/**",
                () -> page.locator("#es-id-test-add-step").click());
        assertEquals("POST", request.method());
        assertEquals("application/json", request.headers().get("content-type"));
        assertEquals("test-token", request.headers().get("x-csrf-token"));
        assertEquals("A & B", new ObjectMapper().readTree(request.postData()).get(0).get("title").asText());
        assertThat(page.locator("#es-id-test-loaded")).hasText("Step");
    }

    @Test
    void httpFailureKeepsTheOldFragmentAndAllowsRetry() {
        page.route("**/wiz-start-sign/self*", route -> route.fulfill(new Route.FulfillOptions().setStatus(403)
                .setContentType("text/html").setBody("<div id='es-id-forbidden'>Forbidden</div>")));
        page.locator("[data-test-start=selfSignStart]").click();
        page.waitForFunction("() => !document.querySelector('[data-test-start=selfSignStart]').classList.contains('htmx-request')");
        assertThat(page.locator("#es-id-test-old-fragment")).hasCount(1);
        assertThat(page.locator("#es-id-forbidden")).hasCount(0);
        page.route("**/wiz-start-sign/self*", route -> route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                .setBody("<div id='es-id-test-loaded'>Retry</div>")));
        page.locator("[data-test-start=selfSignStart]").click();
        page.waitForFunction("() => !document.querySelector('[data-test-start=selfSignStart]').classList.contains('htmx-request')");
        assertThat(page.locator("#es-id-test-loaded")).hasText("Retry");
    }

    @Test
    void replacingAFragmentReleasesWidgetInstancesWithoutJquery() {
        page.route("**/wiz-start-sign/self*", route -> route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                .setBody("<div id='es-id-test-loaded'>Replacement</div>")));
        page.evaluate("""
                () => {
                    wizard.div.innerHTML = '<select id="es-id-test-select"></select><input id="es-id-test-file">';
                    window.destroyed = [];
                    window.oldSelect = document.getElementById('es-id-test-select');
                    oldSelect.slim = {destroy: () => destroyed.push('select')};
                    document.getElementById('es-id-test-file').filesInputFilePond = {destroy: () => destroyed.push('file')};
                }
                """);
        page.locator("[data-test-start=selfSignStart]").click();
        page.waitForFunction("() => !document.querySelector('[data-test-start=selfSignStart]').classList.contains('htmx-request')");
        assertThat(page.locator("#es-id-test-loaded")).hasText("Replacement");
        assertEquals(List.of("file", "select"), page.evaluate("() => destroyed.sort()"));
        assertEquals(false, page.evaluate("() => oldSelect.isConnected"));
    }

    @Test
    void nexuModalPreservesItsBooleanResultAndInitializesEachSwapOnce() {
        page.route("**/nexu-sign/start-fragment?**", route -> route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                .setBody("<div id='es-id-test-nexu'>Nexu</div><script>window.responseScriptRan=true</script>")));
        assertEquals(true, page.evaluate("async () => await signUi.openNexuProcessModal([42, 43])"));
        assertEquals(true, page.evaluate("async () => await signUi.openNexuProcessModal([42])"));
        assertEquals(2, ((Number) page.evaluate("() => nexuInitializations")).intValue());
        assertThat(page.locator("#es-id-test-nexu")).hasCount(1);
        page.route("**/nexu-sign/start-fragment?**", route -> route.fulfill(new Route.FulfillOptions().setStatus(500)));
        assertEquals(false, page.evaluate("async () => await signUi.openNexuProcessModal([42])"));
        assertThat(page.locator("#es-id-test-nexu-error")).not().hasClass("d-none");
        assertEquals(2, ((Number) page.evaluate("() => nexuInitializations")).intValue());
    }

    @Test
    void userSnapshotsKeepTheirBootstrapAndUpdateAllSixDestinations() {
        List<String> ids = List.of("es-id-navbar-su-users-list", "es-id-navbar-user-signatures-content",
                "es-id-navbar-keystore-content", "es-id-user-settings-signatures-body",
                "es-id-user-settings-delete-sign-forms", "es-id-user-settings-current-keystore");
        StringBuilder html = new StringBuilder("<div data-ui-bootstrap='{\"currentUser\":{\"id\":42,\"user\":{\"userType\":\"user\",\"defaultSignImageNumber\":7}}}'>");
        for (String id : ids) {
            html.append("<template data-ui-target='").append(id).append("'><span>Snapshot</span></template>");
        }
        html.append("</div>");
        page.route("**/ws-secure/ui/ui-data-fragments", route -> route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                .setBody(html.toString())));
        page.evaluate("async () => await globalUi.refreshUiFetchData()");
        page.evaluate("""
                ids => {
                    for (const id of ids) {
                        const target = document.createElement('div');
                        target.id = id;
                        document.body.append(target);
                    }
                    globalUi.applyUserFragments(appliedUiData.currentUser);
                    userUi.applyUiMe(appliedUiData.currentUser);
                }
                """, ids);
        for (String id : ids) assertThat(page.locator("#" + id)).hasText("Snapshot");
        assertEquals(6, ((Number) page.evaluate("() => Object.keys(appliedUiData.currentUser.fragments).length")).intValue());
        assertEquals(7, ((Number) page.evaluate("() => userUi.defaultSignImageNumber")).intValue());
        assertThat(page.locator("[data-ui-bootstrap]")).hasCount(0);
    }

    @Test
    void loginRedirectNavigatesInsteadOfSwappingTheLoginPage() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/user/wizard/wiz-start-sign/self", exchange -> {
            exchange.getResponseHeaders().set("Location", "/login");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/login", exchange -> {
            byte[] html = "<main id='es-id-test-login'>Login</main>".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html");
            exchange.sendResponseHeaders(200, html.length);
            exchange.getResponseBody().write(html);
            exchange.close();
        });
        server.start();
        try {
            page.route("**/wiz-start-sign/self*", Route::resume);
            page.route("**/login", Route::resume);
            page.navigate("http://127.0.0.1:" + server.getAddress().getPort() + "/");
            page.waitForFunction("() => window.ready === true");
            page.locator("[data-test-start=selfSignStart]").click();
            page.waitForURL("**/login");
            assertThat(page.locator("#es-id-test-login")).hasText("Login");
        } finally {
            server.stop(0);
        }
    }

    private String fixture() {
        return """
                <!doctype html><html><head>
                <meta name="_csrf" content="test-token"><meta name="_csrf_header" content="X-CSRF-TOKEN">
                <meta name="htmx-config" content='{"includeIndicatorCSS":false,"history":false}'>
                <script src="/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"></script>
                <script type="module" src="/test-bootstrap.js"></script>
                </head><body>
                <button data-test-start="selfSignStart" data-es-wizard-start="self" hx-get="/user/wizard/wiz-start-sign/self" hx-target="#es-id-test-wizard">Self</button>
                <button data-test-start="fastStartSign" data-es-wizard-start="fast" hx-get="/user/wizard/wiz-start-sign/fast" hx-target="#es-id-test-wizard">Fast</button>
                <button data-test-start="workflowSignStart" data-es-wizard-start="workflow" hx-get="/user/wizard/wiz-start-sign/workflow" hx-target="#es-id-test-wizard">Workflow</button>
                <button data-test-start="wizardFormStart" data-es-wizard-start="form" hx-get="/user/wizard/wiz-start-form/7" hx-target="#es-id-test-wizard">Form</button>
                <button data-test-start="wizardWorkflowStart" data-es-wizard-start="new-workflow" hx-get="/user/wizard/wiz-start-workflow" hx-target="#es-id-test-wizard">New</button>
                <button data-test-start="wizardEnd" data-es-wizard-action="save-workflow" hx-get="/user/wizard/wiz-save-workflow/55" hx-target="#es-id-test-wizard">Save</button>
                <button id="es-id-test-add-step" data-es-wizard-action="add-step" hx-post="/user/wizard/wiz-add-step-signbook/44" hx-target="#es-id-test-wizard">Add</button>
                <div id="es-id-ui-fragments-cache" hidden hx-get="/ws-secure/ui/ui-data-fragments" hx-trigger="es-ui-refresh" hx-target="this"></div>
                <div id="es-test-wizard-modal" class="modal show"><div id="es-id-test-wizard" hx-get="/user/wizard/wiz-start-sign/fast" hx-trigger="es-wizard-load" hx-target="this" data-es-wizard-start="fast"><div id="es-id-test-old-fragment">Old</div></div></div>
                <div id="es-id-test-nexu-modal" class="modal"><div class="modal-dialog"><div class="modal-content">
                <div id="es-id-test-nexu-loading"></div><div id="es-id-test-nexu-error" class="d-none"></div>
                <div id="es-id-test-nexu-content" hx-get="/nexu-sign/start-fragment" hx-trigger="es-nexu-open" hx-target="this"></div></div></div></div>
                </body></html>
                """;
    }

    private String bootstrap() {
        return """
                import {WizUi} from '/js/modules/ui/WizUi.js';
                import {SignUi} from '/js/modules/ui/signrequests/SignUi.js';
                const signSource = await (await fetch('/js/modules/ui/signrequests/SignUi.js')).text();
                const nexuPath = signSource.split('from "./NexuProcessUi.js')[1].split('"')[0];
                const {NexuProcessUi} = await import('/js/modules/ui/signrequests/NexuProcessUi.js' + nexuPath);
                import {GlobalUi} from '/js/modules/ui/GlobalUi.js';
                import {UserUi} from '/js/modules/ui/users/UserUi.js';
                window.cspViolations = [];
                document.addEventListener('securitypolicyviolation', event => cspViolations.push(event.violatedDirective));
                globalThis.esupMessage = key => key;
                window.wizard = Object.create(WizUi.prototype);
                Object.assign(wizard, {div: document.querySelector('#es-id-test-wizard'), newSignBookId: '44', newWorkflowId: '55', workflowId: '7',
                    csrf: {parameterName: '_csrf', token: 'test-token'}, end: false, start: false, close: false,
                    manageMinMaxLevels() {}, selfSignDisplayForm() {}, workflowSignNextStepDisplay() {},
                    buildSteps() { return [{title: 'A & B', recipients: []}]; }});
                wizard.modal = wizard.div.closest('.modal');
                wizard.initListeners();
                wizard.div.esWizard = wizard;
                window.nexuInitializations = 0;
                NexuProcessUi.initWithin = () => nexuInitializations++;
                window.signUi = Object.create(SignUi.prototype);
                Object.assign(signUi, {state: {signRequestId: 42}, nexuProcessModal: document.getElementById('es-id-test-nexu-modal'),
                    nexuProcessContent: document.getElementById('es-id-test-nexu-content'), nexuProcessLoading: document.getElementById('es-id-test-nexu-loading'),
                    nexuProcessError: document.getElementById('es-id-test-nexu-error'), signatureFlowController: {resetLaunchUiState() {}}});
                window.globalUi = Object.create(GlobalUi.prototype);
                window.userUi = Object.create(UserUi.prototype);
                globalUi.applyUiData = data => window.appliedUiData = data;
                window.ready = true;
                """;
    }
}
