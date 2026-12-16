package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SigningControllersBrowserIT {
    private static Playwright playwright;
    private static Browser browser;
    private Page page;
    private final List<String> errors = new ArrayList<>();
    private final List<String> jqueryRequests = new ArrayList<>();

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void closeBrowser() {
        browser.close();
        playwright.close();
    }

    @BeforeEach
    void open() {
        page = browser.newPage();
        page.onPageError(errors::add);
        page.onRequest(request -> {
            if (request.url().toLowerCase().contains("jquery")) jqueryRequests.add(request.url());
        });
        page.route("http://signing.test/**", route -> {
            String path = URI.create(route.request().url()).getPath();
            try {
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(fixture()));
                } else {
                    String resource = "static" + path;
                    if (path.startsWith("/vendor/")) resource = PlaywrightTestSupport.vendorResource(path);
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody(
                            new ClassPathResource(resource).getContentAsString(StandardCharsets.UTF_8)));
                }
            } catch (Exception exception) {
                throw new IllegalStateException(path, exception);
            }
        });
        page.navigate("http://signing.test/");
        page.evaluate("""
                async () => {
                    window.Nexu = (await import('/js/modules/ui/signrequests/Nexu.js?version=@resource.version@')).Nexu;
                    window.SignUi = (await import('/js/modules/ui/signrequests/SignUi.js?version=@resource.version@')).SignUi;
                    window.SignWorkspaceController = (await import('/js/modules/ui/signrequests/SignWorkspaceController.js?version=@resource.version@')).SignWorkspaceController;
                    window.NexuProcessUi = (await import('/js/modules/ui/signrequests/NexuProcessUi.js?version=@resource.version@')).NexuProcessUi;
                    window.csrf = {parameterName: '_csrf', token: 'test-token', headerName: 'X-CSRF-TOKEN'};
                    window.ui = Object.create(SignUi.prototype);
                    Object.assign(ui, {state: {signRequestId: 42, currentStepNumber: 2}, csrf,
                        certTypeInputs: Array.from(document.querySelectorAll("input[name='certType']")),
                        sealCertificatSelect: document.getElementById('es-id-seal-certificat'),
                        toolsBar: document.getElementById('es-id-nav-tools'), signTypeLabel: document.getElementById('es-id-sign-type-label'),
                        signLaunchButton: document.getElementById('es-id-signature-panel-submit'),
                        nexuProcessModal: document.getElementById('es-id-nexu-process-modal'),
                        nexuProcessContent: document.getElementById('es-id-nexu-process-modal-content'),
                        nexuProcessLoading: document.getElementById('es-id-nexu-process-modal-loading'),
                        nexuProcessError: document.getElementById('es-id-nexu-process-modal-error')});
                    window.workspace = Object.create(SignWorkspaceController.prototype);
                    Object.assign(workspace, {isPdf: false, signRequestId: 42, csrf, dataDraftSavePromise: Promise.resolve()});
                    window.esupMessage = key => key;
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
    }

    @AfterEach
    void cleanup() {
        try {
            assertEquals(List.of(), errors);
            assertEquals(List.of(), jqueryRequests);
            assertEquals("undefined", page.evaluate("typeof window.jQuery"));
            assertEquals("undefined", page.evaluate("typeof window.$"));
        } finally {
            page.context().close();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"hide.bs.modal", "popstate", "pagehide", "beforeunload"})
    void leavingWssSendsOneCancellationBeaconAndRemovesListeners(String eventName) {
        page.evaluate("""
                () => {
                    window.cancellationBeacons = [];
                    Object.defineProperty(navigator, 'sendBeacon', {configurable:true, value:(url, body) => {
                        cancellationBeacons.push({url, body: body.toString()});
                        return true;
                    }});
                    const root = document.getElementById('es-id-nexu-process-modal-content');
                    window.processUi = new NexuProcessUi(root);
                    window.attempt = processUi.bindDssClientCancellation('device', 'a'.repeat(32), 'http://signing.test');
                }
                """);
        page.evaluate("""
                eventName => {
                    if (eventName === 'hide.bs.modal') {
                        document.getElementById('es-id-nexu-process-modal').dispatchEvent(new Event(eventName));
                    } else {
                        window.dispatchEvent(new Event(eventName));
                    }
                    window.dispatchEvent(new Event('pagehide'));
                }
                """, eventName);
        assertEquals(1, page.evaluate("cancellationBeacons.length"));
        assertEquals(true, page.evaluate("attempt.cancelled"));
        assertEquals(true, page.evaluate("cancellationBeacons[0].url.endsWith('/nexu-sign/dss-client-cancel')"));
        assertEquals(true, page.evaluate("cancellationBeacons[0].body.includes('deviceId=device') && cancellationBeacons[0].body.includes('preparationId=' + 'a'.repeat(32))"));
        page.evaluate("""
                () => {
                    attempt.cleanup();
                    window.nextAttempt = processUi.bindDssClientCancellation('device', 'b'.repeat(32), 'http://signing.test');
                    nextAttempt.cleanup();
                    window.dispatchEvent(new Event('popstate'));
                }
                """);
        assertEquals(false, page.evaluate("nextAttempt.cancelled"));
        assertEquals(1, page.evaluate("cancellationBeacons.length"));
    }

    @Test
    void cancellationRevealsTheErrorPanelAfterWssSigning() {
        page.route("**/nexu-sign/dss-client-documents?*", route -> {
            String preparationId = java.net.URI.create(route.request().url()).getQuery().split("preparationId=")[1].split("&")[0];
            route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(
                    "<div id='es-dss-client-documents' data-preparation-id='" + preparationId + "'></div>"));
        });
        page.route("**/nexu-sign/dss-client-sign", route -> route.fulfill(new Route.FulfillOptions()
                .setStatus(400).setContentType("application/json").setBody("""
                        {"errorCode":"user.cancel","userMessage":"Signature annulée"}
                        """)));
        page.evaluate("""
                async () => {
                    const root = document.getElementById('es-id-nexu-process-modal-content');
                    root.innerHTML = `
                        <input class="dss-client-device" type="radio" checked value="device">
                        <div id="es-dss-client-documents"></div>
                        <div id="es-nexu-process-surface">
                            <div id="es-id-error" data-nexu-view="error" style="display:none">
                                <h3 id="es-id-error-text"></h3>
                                <p id="es-id-error-description"></p>
                                <details id="es-id-collapse-error"><textarea id="es-id-errorcontent"></textarea></details>
                            </div>
                        </div>
                        <button id="es-test-wss-retry" data-nexu-action-state="error" class="d-none">Retry</button>`;
                    window.processUi = new NexuProcessUi(root);
                    processUi.getConfig = () => ({dssClientMode:true, ids:[1], rootUrl:'http://signing.test', urlProfil:'user'});
                    processUi.setProcessState('active');
                    window.surfaceWasHidden = root.querySelector('#es-nexu-process-surface').classList.contains('d-none');
                    await processUi.startDssClientSignature();
                }
                """);
        assertEquals(true, page.evaluate("surfaceWasHidden"));
        assertThat(page.locator("#es-nexu-process-surface")).isVisible();
        assertThat(page.locator("#es-id-error-text")).isVisible();
        assertThat(page.locator("#es-id-error-text")).hasText("Signature annulée");
        assertThat(page.locator("#es-id-error-description")).isVisible();
        assertThat(page.locator("#es-test-wss-retry")).isVisible();
        assertEquals(false, page.evaluate("processUi.dssClientSignatureStarted"));
    }

    @Test
    void nexuDialogKeepsItsDimensionsAcrossClientModes() {
        page.evaluate("""
                () => {
                    const root = document.getElementById('es-id-nexu-process-modal-content');
                    window.processUi = new NexuProcessUi(root);
                    processUi.getConfig = () => ({dssClientMode: true});
                    processUi.startNexu();
                }
                """);
        assertThat(page.locator("#es-id-nexu-process-modal .modal-dialog")).hasClass(
                java.util.regex.Pattern.compile(".*es-dss-client-dialog.*"));
        page.evaluate("processUi.getConfig = () => ({dssClientMode: false, legacyNexuEnabled: false}); processUi.startNexu()");
        assertEquals(true, page.locator("#es-id-nexu-process-modal .modal-dialog").evaluate(
                "dialog => dialog.classList.contains('es-dss-client-dialog')"));
        assertEquals(true, page.locator("#es-id-nexu-process-modal .modal-dialog").evaluate(
                "dialog => dialog.classList.contains('modal-fullscreen-lg-down')"));
    }

    @Test
    void nexuDetectsTheClientAndKeepsScopedStatesAndProgress() {
        page.route("http://127.0.0.1:9795/nexu-info", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("application/json").setHeaders(Map.of("Access-Control-Allow-Origin", "*"))
                .setBody("{\"version\":\"1.24.0\"}")));
        page.evaluate("""
                () => {
                    window.available = null;
                    window.client = new Nexu(null, null, 'nexuSign', 'user', null, null,
                        document.getElementById('es-id-nexu-process-modal-content'), value => available = value);
                }
                """);
        page.waitForFunction("() => available === true");
        assertThat(page.locator("#nexu_ready_alert")).isVisible();
        assertThat(page.locator("#es-id-nexu-missing-alert")).isHidden();
        assertEquals("9795", page.evaluate("client.detectedPort"));
        page.evaluate("Nexu.updateProgressBar('Signing', '65%')");
        assertThat(page.locator("#bar")).hasCSS("width", "130px");
        assertThat(page.locator(".progress")).hasAttribute("aria-valuenow", "65");
        assertThat(page.locator("#es-id-bar-text")).hasText("Signing");
        page.evaluate("Nexu.setProcessState('error'); Nexu.setProcessState('active')");
        assertThat(page.locator("#es-test-nexu-active")).hasCSS("display", "flex");
        assertThat(page.locator("#es-test-nexu-error-action")).hasClass("d-none");
    }

    @Test
    void nexuUnavailableDoesNotLeaveSigningControlsEnabled() {
        page.route("http://127.0.0.1:9795/nexu-info", Route::abort);
        page.evaluate("window.client = new Nexu(null, null, 'nexuSign', null, null, null, null, value => window.available = value)");
        page.waitForFunction("() => window.available === false");
        assertThat(page.locator("#es-id-nexu-missing-alert")).isVisible();
        assertThat(page.locator("#nexu_ready_alert")).isHidden();
    }

    @Test
    void nexuJsonPostPreservesTheServerContractAndCancellationPayload() {
        List<String> requests = new ArrayList<>();
        page.route("**/nexu-sign/get-data-to-sign?**", route -> {
            assertEquals("POST", route.request().method());
            assertEquals("test-token", route.request().headerValue("X-CSRF-TOKEN"));
            assertEquals("XMLHttpRequest", route.request().headerValue("X-Requested-With"));
            assertEquals("application/json; charset=utf-8", route.request().headerValue("Content-Type"));
            requests.add(route.request().postData());
            route.fulfill(new Route.FulfillOptions().setContentType("application/json").setBody("{\"dataToSign\":\"YWJj\"}"));
        });
        page.evaluate("""
                async () => {
                    Nexu.rootUrl = location.origin;
                    await Nexu.postJson('/nexu-sign/get-data-to-sign?massSignReportId=7&addExtra=true&id=42',
                        {signingCertificate: 'cert', certificateChain: ['chain'], encryptionAlgorithm: 'RSA'},
                        data => window.signedPayload = data);
                }
                """);
        assertEquals(List.of("{\"signingCertificate\":\"cert\",\"certificateChain\":[\"chain\"],\"encryptionAlgorithm\":\"RSA\"}"), requests);
        assertEquals("YWJj", page.evaluate("signedPayload.dataToSign"));
        page.route("**/nexu-sign/sign", route -> route.fulfill(new Route.FulfillOptions().setStatus(409)
                .setContentType("application/json").setBody("{\"errorCode\":\"user.cancel\",\"userMessage\":\"Cancelled\",\"technicalDetail\":\"PIN cancelled\"}")));
        page.evaluate("async () => { Nexu._retrieving = true; await Nexu.postJson('/nexu-sign/sign', {}, () => window.unexpectedSuccess = true); }");
        assertEquals(false, page.evaluate("Nexu._retrieving"));
        assertEquals(true, page.evaluate("Nexu._userCanceled"));
        assertThat(page.locator("#es-id-error-text")).hasText("Cancelled");
        assertThat(page.locator("#es-id-errorcontent")).hasText("PIN cancelled");
        assertThat(page.locator("#es-id-error")).isVisible();
        assertEquals("undefined", page.evaluate("typeof unexpectedSuccess"));
    }

    @Test
    void certificateErrorDisplaysClearTitleAndTechnicalDetail() {
        page.route("**/nexu-sign/error**", route -> route.fulfill(new Route.FulfillOptions().setStatus(204)));
        page.evaluate("""
                async () => {
                    Nexu.rootUrl = location.origin;
                    Nexu.ids = [42];
                    await Nexu.error({responseJSON: {
                        errorCode: 'certificate.expired',
                        userMessage: 'Votre certificat de signature est expiré. Sélectionnez un certificat valide.',
                        technicalDetail: 'Expired certificate found. [The signing certificate has expired]'
                    }});
                }
                """);
        assertThat(page.locator("#es-id-error-text")).hasText("Votre certificat de signature est expiré. Sélectionnez un certificat valide.");
        assertThat(page.locator("#es-id-errorcontent")).hasText("Expired certificate found. [The signing certificate has expired]");
        assertThat(page.locator("#es-id-error")).isVisible();
    }

    @Test
    void nexuPassesTheDigestToTheClientAndPostsTheSignatureUnchanged() {
        List<String> requests = new ArrayList<>();
        page.route("**/nexu-sign/get-data-to-sign?**", route -> {
            requests.add(URI.create(route.request().url()).getQuery());
            route.fulfill(new Route.FulfillOptions().setContentType("application/json").setBody("{\"dataToSign\":\"YWJj\"}"));
        });
        page.route("**/nexu-sign/sign-document?**", route -> {
            requests.add(URI.create(route.request().url()).getQuery());
            requests.add(route.request().postData());
            route.fulfill(new Route.FulfillOptions().setContentType("application/json").setBody("{}"));
        });
        page.evaluate("""
                () => {
                    Object.assign(Nexu, {rootUrl: location.origin, ids: [42], i: 0, massSignReportId: 7, addExtra: true});
                    Nexu.downloadSignedDocument = () => window.signatureCompleted = true;
                    window.nexu_sign_with_token_infos = (token, key, digest, algorithm, success) => {
                        window.clientArguments = [token, key, digest, algorithm];
                        success({response: {signatureValue: 'c2lnbmF0dXJl'}});
                    };
                    Nexu.getDataToSign({response: {certificate:'cert', certificateChain:['chain'], encryptionAlgorithm:'RSA',
                        tokenId:{id:'token-1'}, keyId:'key-2'}});
                }
                """);
        page.waitForFunction("() => window.signatureCompleted === true");
        assertEquals(List.of("token-1", "key-2", "YWJj", "SHA256"), page.evaluate("clientArguments"));
        assertEquals(List.of("massSignReportId=7&addExtra=true&id=42", "massSignReportId=7&id=42",
                "{\"signatureValue\":\"c2lnbmF0dXJl\"}"), requests);
    }

    @Test
    void nexuReportsNonJsonErrorsOnceAndRejectsForeignServerUrls() {
        List<String> reports = new ArrayList<>();
        page.route("**/nexu-sign/error", route -> {
            reports.add(route.request().postData());
            route.fulfill(new Route.FulfillOptions().setStatus(204));
        });
        page.route("**/nexu-sign/broken", route -> route.fulfill(new Route.FulfillOptions()
                .setStatus(500).setContentType("text/plain").setBody("certificate is expired")));
        page.evaluate("""
                async () => {
                    Object.assign(Nexu, {rootUrl: location.origin, ids: [42,43], massSignReportId:7});
                    await Nexu.postJson('/nexu-sign/broken', {}, () => window.unexpectedSuccess = true);
                    await Nexu.postJson('/nexu-sign/broken', {}, () => window.unexpectedSuccess = true);
                }
                """);
        page.waitForCondition(() -> reports.size() == 1);
        assertEquals(List.of("_csrf=test-token&massSignReportId=7&ids=42%2C43"), reports);
        assertThat(page.locator("#es-id-errorcontent")).hasText("certificate is expired");
        assertEquals("undefined", page.evaluate("typeof unexpectedSuccess"));
        assertEquals(true, page.evaluate("() => { try { Nexu.serverUrl('https://foreign.test', '/nexu-sign/sign'); return false; } catch (error) { return error instanceof TypeError; } }"));
        page.route("**/nexu-sign/broken", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("application/json").setBody("")));
        page.evaluate("async () => { await Nexu.postJson('/nexu-sign/broken', {}, () => window.unexpectedSuccess = true); }");
        assertEquals("undefined", page.evaluate("typeof unexpectedSuccess"));
        page.route("**/nexu-sign/no-content", route -> route.fulfill(new Route.FulfillOptions().setStatus(204)));
        page.evaluate("async () => { await Nexu.postJson('/nexu-sign/no-content', {}, () => window.emptySuccess = true); }");
        assertEquals(true, page.evaluate("emptySuccess"));
    }

    @Test
    void signatureModesKeepAvailabilityLabelsAndTheSealDefault() {
        page.evaluate("ui.ensureSealCertificateSelection(); ui.selectCertType('imageStamp', true); ui.updateSignTypeLabel(); ui.updateMobileCertTypeVisibility()");
        assertEquals("seal-7", page.inputValue("#es-id-seal-certificat"));
        assertThat(page.locator("#es-id-sign-type-label")).hasText("Image");
        assertEquals("imageStamp", page.evaluate("ui.getSelectedCertType()"));
        page.evaluate("ui.setNexuCertAvailability(true); ui.selectCertType('nexuCert'); ui.updateSignTypeLabel()");
        assertThat(page.locator("#es-id-sign-type-label")).hasText("Certificate");
        assertEquals(true, page.evaluate("ui.hasValidSelectedCertType()"));
        page.evaluate("ui.setNexuCertAvailability(false)");
        assertEquals(null, page.evaluate("ui.getSelectedCertType()"));
        assertEquals(false, page.evaluate("ui.hasValidSelectedCertType()"));
        assertThat(page.locator("#es-id-sign-type-label")).hasClass("d-none");
        assertThat(page.locator("#es-test-nexu-level")).isHidden();
        assertThat(page.locator("#es-test-nexu-unavailable")).isVisible();
        assertThat(page.locator("#es-id-nav-tools")).hasClass("es-tools-single-cert-type-mobile");
    }

    @Test
    void nativeListenersLaunchOnceAndHandleBootstrapEventsAndTransferLock() {
        page.evaluate("""
                () => {
                    window.launches = 0; window.resets = 0;
                    ui.signatureFlowController = {launchSign() {launches++;}, resetLaunchUiState() {resets++;}};
                    ui.signaturePanel = {handlePrimaryLaunch() {launches++;}};
                    ui.initListeners(); ui.initListeners();
                    document.getElementById('es-id-signature-panel-submit').click();
                    document.getElementById('es-id-check-validate-sign-button-end').click();
                    document.getElementById('es-id-refuse-modal').dispatchEvent(new Event('shown.bs.modal'));
                }
                """);
        assertEquals(2, page.evaluate("launches"));
        assertThat(page.locator("#es-id-refuse-comment")).isFocused();
        assertEquals(true, page.evaluate("document.body.classList.contains('es-signrequest-sidepanel-open')"));
        page.evaluate("document.getElementById('es-id-refuse-modal').dispatchEvent(new Event('hidden.bs.modal'))");
        assertEquals(false, page.evaluate("document.body.classList.contains('es-signrequest-sidepanel-open')"));
        page.evaluate("document.getElementById('es-id-send-sign-form').dispatchEvent(new Event('submit', {cancelable:true}))");
        assertThat(page.locator("#es-test-transfer")).isDisabled();
        assertThat(page.locator("#es-test-transfer")).hasAttribute("aria-busy", "true");
        page.evaluate("document.getElementById('es-id-nexu-process-modal').dispatchEvent(new Event('hidden.bs.modal'))");
        assertEquals(1, page.evaluate("resets"));
    }

    @Test
    void nexuStagesShareOneFrameAndKeepStableDimensions() throws Exception {
        String modal = org.jsoup.Jsoup.parse(new ClassPathResource(
                "templates/user/signrequests/includes/modals/show-modals.html").getContentAsString(StandardCharsets.UTF_8))
                .selectFirst("#es-id-nexu-process-modal").outerHtml();
        String template = org.jsoup.Jsoup.parse(new ClassPathResource(
                "templates/fragments/signatures/flow-templates.html").getContentAsString(StandardCharsets.UTF_8))
                .selectFirst("#es-id-sign-context-template").outerHtml();
        page.evaluate("""
                html => {
                    document.getElementById('es-id-nexu-process-modal').outerHTML = html.modal;
                    document.body.insertAdjacentHTML('beforeend', html.template);
                    ui.nexuProcessModal = document.getElementById('es-id-nexu-process-modal');
                    ui.nexuProcessContent = document.getElementById('es-id-nexu-process-modal-content');
                    ui.nexuProcessLoading = document.getElementById('es-id-nexu-process-modal-loading');
                    ui.nexuProcessError = document.getElementById('es-id-nexu-process-modal-error');
                    ui.signatureFlowController = {setContextualSignAll() {}};
                }
                """, Map.of("modal", modal, "template", template));
        for (String resource : List.of("static/vendor/bootstrap/dist/css/bootstrap.min.css", "static/css/style.css", "static/css/overrides.css")) {
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(new ClassPathResource(resource).getContentAsString(StandardCharsets.UTF_8)));
        }
        for (int width : List.of(1400, 390)) {
            page.setViewportSize(width, 900);
            page.evaluate("() => { window.choice = ui.showNexuPreparation(true); }");
            page.waitForFunction("() => !bootstrap.Modal.getInstance(ui.nexuProcessModal)._isTransitioning");
            com.microsoft.playwright.options.BoundingBox initial = page.locator("#es-id-nexu-process-modal .modal-content").boundingBox();
            com.microsoft.playwright.options.BoundingBox close = page.locator("#es-nexu-process-close").boundingBox();
            com.microsoft.playwright.options.BoundingBox title = page.locator("#es-id-nexu-process-modal-label").boundingBox();
            assertEquals(true, close.x < title.x);
            assertThat(page.locator("#es-nexu-process-modal-heading > #es-nexu-process-modal-subtitle")).hasCount(1);
            assertThat(page.locator("#es-nexu-process-modal-subtitle")).hasAttribute("th:text", "#{requestModal.dss.subtitle}");
            assertThat(page.locator("#es-id-nexu-process-modal-stage #es-id-sign-context-scope")).isVisible();
            page.locator("#es-id-nexu-context-continue").click();
            assertThat(page.locator("#es-id-nexu-process-modal-stage .es-spinner")).isVisible();
            assertEquals("0px", page.locator("#es-id-nexu-process-modal-stage").evaluate("element => getComputedStyle(element).borderTopWidth"));
            page.evaluate("""
                    () => {
                        ui.setNexuPreparing(false);
                        ui.nexuProcessContent.innerHTML = '<div style="height: 1400px"></div>';
                        const process = new NexuProcessUi(ui.nexuProcessContent);
                        process.getConfig = () => ({dssClientMode: true});
                        process.startNexu();
                    }
                    """);
            assertEquals(false, page.locator("#es-id-nexu-process-modal-stage").evaluate("element => element.scrollHeight > element.clientHeight"));
            com.microsoft.playwright.options.BoundingBox documents = page.locator("#es-id-nexu-process-modal .modal-content").boundingBox();
            assertEquals(initial.width, documents.width, 1.0);
            assertEquals(initial.height, documents.height, 1.0);
            page.evaluate("() => { ui.nexuProcessContent.replaceChildren(); ui.showNexuPreparationError('Test'); }");
            assertThat(page.locator("#es-id-nexu-process-modal-stage .alert-danger")).isVisible();
            com.microsoft.playwright.options.BoundingBox error = page.locator("#es-id-nexu-process-modal .modal-content").boundingBox();
            assertEquals(initial.width, error.width, 1.0);
            assertEquals(initial.height, error.height, 1.0);
            org.jsoup.nodes.Element processContent = org.jsoup.Jsoup.parse(new ClassPathResource(
                    "templates/user/signrequests/includes/modals/nexu-process-content.html").getContentAsString(StandardCharsets.UTF_8))
                    .selectFirst("section");
            processContent.getElementsByTag("th:block").remove();
            page.evaluate("""
                    content => {
                        ui.nexuProcessError.classList.add('d-none');
                        ui.nexuProcessContent.innerHTML = '<div>' + content + '</div>';
                        window.processUi = new NexuProcessUi(ui.nexuProcessContent.querySelector('section'));
                    }
                    """, processContent.outerHtml());
            for (String state : List.of("active", "error", "success")) {
                page.evaluate("state => processUi.setProcessState(state)", state);
                com.microsoft.playwright.options.BoundingBox actions = page.locator("#es-nexu-process-actions").boundingBox();
                com.microsoft.playwright.options.BoundingBox stage = page.locator("#es-id-nexu-process-modal-stage").boundingBox();
                assertEquals(stage.y + stage.height - 24, actions.y + actions.height, 2.0);
                assertEquals("1px", page.locator("#es-nexu-process-surface").evaluate("element => getComputedStyle(element).borderTopWidth"));
                com.microsoft.playwright.options.BoundingBox surface = page.locator("#es-nexu-process-surface").boundingBox();
                assertEquals(true, actions.y >= surface.y + surface.height);
                assertEquals(initial.height, page.locator("#es-id-nexu-process-modal .modal-content").boundingBox().height, 1.0);
            }
            page.locator("#es-id-success").evaluate("element => element.style.height = '1400px'");
            assertEquals(true, page.locator("#es-nexu-process-surface").evaluate("element => element.scrollHeight > element.clientHeight"));
            assertThat(page.locator("#es-nexu-process-actions")).isInViewport();
            assertEquals(true, page.evaluate("() => document.documentElement.scrollWidth <= innerWidth"));
        }
    }

    @Test
    void nexuModalLoadsTheFragmentAndReportsFailureWithoutJquery() {
        List<String> queries = new ArrayList<>();
        page.route("**/nexu-sign/start-fragment?**", route -> {
            queries.add(URI.create(route.request().url()).getQuery());
            route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("<div id='es-test-loaded-nexu'>Ready</div>"));
        });
        page.evaluate("() => { ui.signatureFlowController = {resetLaunchUiState() {}}; window.initializations = 0; NexuProcessUi.initWithin = () => initializations++; }");
        assertEquals(true, page.evaluate("async () => await ui.openNexuProcessModal([42, 43])"));
        assertEquals(List.of("ids=42&ids=43"), queries);
        assertEquals(1, page.evaluate("initializations"));
        assertThat(page.locator("#es-test-loaded-nexu")).hasText("Ready");
        assertThat(page.locator("#es-id-nexu-process-modal-loading")).isHidden();
        assertEquals(false, page.locator("#es-id-nexu-process-modal-stage").evaluate("element => element.classList.contains('es-section')"));
        page.route("**/nexu-sign/start-fragment?**", route -> route.fulfill(new Route.FulfillOptions().setStatus(500)));
        assertEquals(false, page.evaluate("async () => await ui.openNexuProcessModal([42])"));
        assertThat(page.locator("#es-id-nexu-process-modal-error")).hasText("nexu.error.loadInterface");
        assertEquals(false, page.locator("#es-id-nexu-process-modal-stage").evaluate("element => element.classList.contains('es-section')"));
        assertThat(page.locator("#es-id-nexu-process-modal-error > #es-id-nexu-preparation-error-message")).hasClass("alert alert-danger mb-0");
        assertThat(page.locator("#es-id-nexu-preparation-error-message")).hasAttribute("role", "alert");
        assertThat(page.locator("#es-id-nexu-process-modal-error")).isVisible();
        assertEquals(1, page.evaluate("initializations"));
    }

    @Test
    void workspaceNavigationAndContentBindingsAreReleasedOnDestroy() {
        page.evaluate("""
                () => {
                    window.pages = 0; window.locks = 0;
                    Object.assign(workspace, {isPdf: true, currentSignType: 'form',
                        pdfViewer: {prevPage() {pages--;}, nextPage() {pages++;}, addEventListener() {}, scale: 1.5},
                        signPlacementController: {lockSigns() {locks++;}, updateScales() {}},
                        toolbar: {bind() {}}, postitManager: {bind() {}}, commentManager: {bind() {}},
                        refreshToolbarAccessibility() {}, updateAnnotationActionButtonsAvailability() {}, setPdfRenderComplete() {},
                        ensureWorkspaceReady() {}, refreshAfterPageChange() {}, initForm() {}});
                    workspace.initListeners(); workspace.initListeners();
                    workspace.initSignWorkspace(); workspace.initSignWorkspace();
                    document.getElementById('es-id-next').click();
                    document.getElementById('es-id-prev').click();
                    document.getElementById('es-id-end-button').click();
                    document.getElementById('es-id-content').dispatchEvent(new MouseEvent('mousedown'));
                }
                """);
        assertEquals(1, page.evaluate("pages"));
        assertEquals(1, page.evaluate("locks"));
        page.evaluate("workspace.destroy(); document.getElementById('es-id-next').click(); document.getElementById('es-id-content').dispatchEvent(new MouseEvent('mousedown'))");
        assertEquals(1, page.evaluate("pages"));
        assertEquals(1, page.evaluate("locks"));
    }

    @Test
    void pdfFormDisablingPreservesActionButtonsAndFormPostContract() {
        List<String> bodies = new ArrayList<>();
        page.route("**/user/datas/form/7?**", route -> {
            assertEquals("POST", route.request().method());
            assertEquals("formData=%7B%22name%22%3A%22A+%26+B%22%2C%22accepted%22%3Atrue%7D", route.request().postData());
            assertEquals("_csrf=test-token&dataId=9", URI.create(route.request().url()).getQuery());
            assertEquals("XMLHttpRequest", route.request().headerValue("X-Requested-With"));
            bodies.add(route.request().postData());
            route.fulfill(new Route.FulfillOptions().setContentType("application/json").setBody("123"));
        });
        page.evaluate("""
                async () => {
                    workspace.disableForm();
                    Object.assign(workspace, {formId: 7, dataId: 9, nextCommand: 'none',
                        pdfViewer: {dataFields: [{name:'name'}, {name:'accepted'}], savedFields: new Map([['name','A & B'], ['accepted',true]])}});
                    await workspace.pushData(false);
                }
                """);
        assertThat(page.locator("#es-test-pdf-value")).isDisabled();
        assertThat(page.locator("#es-test-pdf-select")).isDisabled();
        assertThat(page.locator("#es-test-pdf-text")).isDisabled();
        assertThat(page.locator("#es-test-pdf-submit")).isEnabled();
        assertThat(page.locator("#es-test-pdf-button")).isEnabled();
        assertThat(page.locator("#dataId")).hasValue("123");
        assertEquals(1, bodies.size());
    }

    @Test
    void pdfDataDraftUsesTheOtpProfileAndQueuesSavesInOrder() {
        List<String> bodies = new ArrayList<>();
        page.route("**/otp/signrequests/42/draft-datas", route -> {
            assertEquals("PUT", route.request().method());
            assertEquals("test-token", route.request().headerValue("X-CSRF-TOKEN"));
            bodies.add(route.request().postData());
            route.fulfill(new Route.FulfillOptions().setStatus(204));
        });
        page.evaluate("""
                async () => {
                    document.body.dataset.esupSignrequestProfilePath = 'otp';
                    Object.assign(workspace, {signable: true, nextCommand: 'none',
                        pdfViewer: {dataFields: [{name:'name'}], savedFields: new Map([['name','first']])}});
                    const first = workspace.pushData(false);
                    workspace.pdfViewer.savedFields.set('name', 'second');
                    await Promise.all([first, workspace.pushData(false)]);
                }
                """);
        assertEquals(List.of("{\"name\":\"first\"}", "{\"name\":\"second\"}"), bodies);
    }

    @Test
    void repeatableStepKeepsValidationFlagsRecipientsAndTheOtpEndpoint() {
        List<String> bodies = new ArrayList<>();
        page.route("**/otp/signrequests/add-repeatable-step/42?**", route -> {
            assertEquals("_csrf=test-token", URI.create(route.request().url()).getQuery());
            assertEquals("POST", route.request().method());
            bodies.add(route.request().postData());
            route.fulfill(new Route.FulfillOptions().setStatus(204));
        });
        page.evaluate("""
                async () => {
                    document.body.insertAdjacentHTML('beforeend', '<select id="es-id-recipients-emails"></select>'
                        + '<button id="es-id-infinite-form-submit">Validate</button>'
                        + '<input id="allSignToComplete" type="checkbox" checked>'
                        + '<input id="multiSign" type="checkbox"><input id="es-id-auto-sign" type="checkbox" checked>'
                        + '<input id="es-id-sign-type-hidden" value="imageStamp">');
                    window.validations = 0; window.launches = 0; window.password = 'initial';
                    document.getElementById('es-id-infinite-form-submit').addEventListener('click', () => validations++);
                    const select = document.getElementById('es-id-recipients-emails');
                    select.slim = {getSelected: () => []};
                    ui.state.isOtp = true;
                    ui.signatureFlowController = {setContextualPassword(value) {password = value;}, launchSign(value) {launches++; window.next = value;}};
                    await ui.insertStep();
                    select.slim.getSelected = () => ['a+b@example.org'];
                    await ui.insertStep('next');
                }
                """);
        assertEquals(1, page.evaluate("validations"));
        assertEquals(1, page.evaluate("launches"));
        assertEquals("", page.evaluate("password"));
        assertEquals("next", page.evaluate("next"));
        assertEquals(1, bodies.size());
        assertEquals(true, page.evaluate("""
                body => {
                    const step = JSON.parse(body);
                    return step.stepNumber === 2 && step.allSignToComplete === true && step.multiSign === false
                        && step.autoSign === true && step.signType === 'imageStamp' && step.repeatable === true
                        && step.recipients.length === 1 && step.recipients[0].email === 'a+b@example.org'
                        && step.recipients[0].forceSms === false;
                }
                """, bodies.getFirst()));
    }

    @Test
    void fullSignUiConstructsAndReplacesItsWorkspaceWithoutJquery() {
        page.route("**/nexu-sign/dss-client-status", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("application/json").setBody("{\"hasRegisteredDssClient\":true,\"hasConnectedDssClient\":true}")));
        page.evaluate("""
                () => {
                    window.createUi = () => new SignUi({signRequestId: 42, currentSignRequestParamses: [],
                        signImages: [], currentSignType: 'imageStamp', signable: true, pdf: false,
                        comments: [], spots: [], fields: [], currentStepNumber: 1, status: 'pending'}, csrf);
                    window.firstUi = createUi(); window.secondUi = createUi();
                }
                """);
        page.waitForFunction("() => secondUi.dssClientStatus?.hasConnectedDssClient === true");
        assertEquals(true, page.evaluate("firstUi.workspace.eventController.signal.aborted"));
        assertEquals(true, page.evaluate("document.body.classList.contains('es-signrequest-ui-ready')"));
        assertEquals(true, page.evaluate("secondUi.workspace.ready"));
        page.evaluate("firstUi.workspace.destroy(); secondUi.workspace.destroy()");
    }

    private String fixture() {
        return """
                <!doctype html><html><head>
                <meta name="_csrf" content="test-token"><meta name="_csrf_header" content="X-CSRF-TOKEN">
                <meta name="_csrf_parameter" content="_csrf">
                <meta name="htmx-config" content='{"includeIndicatorCSS":false,"history":false}'>
                <script src="/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"></script>
                </head><body>
                <div id="es-id-content"></div><div id="es-id-nav-tools"></div>
                <span id="es-id-sign-type-label"></span>
                <label class="es-signature-mode-choice"><input type="radio" name="certType" value="imageStamp" data-mode-available="true"><span class="es-signature-mode-title">Image</span></label>
                <label class="es-signature-mode-choice"><input type="radio" name="certType" value="nexuCert" data-mode-available="false"><span class="es-signature-mode-title">Certificate</span>
                <span id="es-test-nexu-level" class="es-signature-mode-level" hidden>Level</span>
                <span id="es-test-nexu-unavailable" class="es-signature-mode-unavailable">Unavailable</span></label>
                <select id="es-id-seal-certificat"><option value="seal-7">Seal</option></select>
                <div id="nexu_ready_alert" style="display:none">Ready</div><div id="es-id-nexu-missing-alert" style="display:none">Missing</div>
                <div id="es-id-alert-nexu"></div><div id="es-id-select-type-div"></div><div id="es-id-no-options"></div>
                <button id="es-id-signature-panel-submit">Sign</button><button id="es-id-check-validate-sign-button-end">End</button>
                <div id="es-id-refuse-modal"><textarea id="es-id-refuse-comment"></textarea></div>
                <form id="es-id-send-sign-form"><button id="es-test-transfer" type="submit">Transfer</button></form>
                <button id="es-id-prev">Prev</button><button id="es-id-next">Next</button><button id="es-id-end-button">End</button>
                <form id="es-id-sign-form"><input id="es-test-pdf-value"><select id="es-test-pdf-select"><option value="a">A</option></select>
                <textarea id="es-test-pdf-text"></textarea><input id="dataId"><button id="es-test-pdf-submit" type="submit">Submit</button>
                <input id="es-test-pdf-button" type="button" value="Button"></form>
                <div id="es-id-nexu-process-modal" class="modal"><div class="modal-dialog es-dss-client-dialog modal-fullscreen-lg-down"><div class="modal-content"><div id="es-id-nexu-process-modal-stage">
                <div id="es-id-nexu-process-modal-loading"></div><div id="es-id-nexu-process-modal-error" class="d-none"></div>
                <div id="es-id-nexu-process-modal-content" hx-get="/nexu-sign/start-fragment" hx-trigger="es-nexu-open" hx-target="this">
                <div id="es-test-nexu-active" data-nexu-view="active" style="display:flex">Active</div>
                <button id="es-test-nexu-error-action" data-nexu-action-state="error" class="d-none">Retry</button>
                <div class="progress" style="width:200px"><div id="bar"></div></div><div id="es-id-bar-text"></div>
                <div id="es-id-success"></div><div id="es-id-error"><span id="es-id-error-text"></span><span id="es-id-error-description"></span>
                <div id="es-id-collapse-error"><span id="es-id-errorcontent"></span></div></div>
                </div></div></div></div></div>
                </body></html>
                """;
    }
}
