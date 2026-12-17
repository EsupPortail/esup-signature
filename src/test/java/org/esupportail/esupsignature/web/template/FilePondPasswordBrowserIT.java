package org.esupportail.esupsignature.web.template;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.*;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;

class FilePondPasswordBrowserIT {
    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        BrowserType browserType = playwright.chromium();
        if ("firefox".equals(System.getProperty("filepond.test.browser"))) {
            browserType = playwright.firefox();
        }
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
    private int uploads;
    private final List<String> errors = new ArrayList<>();

    @BeforeEach
    void setup() throws Exception {
        page = browser.newPage();
        page.onPageError(errors::add);
        page.route("http://signature.test/**", route -> {
            String path = java.net.URI.create(route.request().url()).getPath();
            try {
                if (path.equals("/upload")) {
                    uploads++;
                    boolean unlocked = route.request().postData().contains("correct-password");
                    String message = uploads == 1 ? "Mot de passe requis" : "Mot de passe incorrect";
                    route.fulfill(new Route.FulfillOptions().setStatus(unlocked ? 200 : 400)
                            .setContentType("application/json")
                            .setBody(unlocked ? "[]" : new ObjectMapper().writeValueAsString(
                                    Map.of("code", "PDF_PASSWORD_REQUIRED", "message", message))));
                } else if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=utf-8").setBody(fixture()));
                } else {
                    String resource = assetResource(path);
                    if (resource == null) {
                        route.fulfill(new Route.FulfillOptions().setStatus(404));
                    } else {
                        route.fulfill(new Route.FulfillOptions().setContentType(path.endsWith(".js") ? "text/javascript" : "text/css")
                                .setBody(resource(resource)));
                    }
                }
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        page.navigate("http://signature.test/");
    }

    @AfterEach
    void cleanup() {
        if (page != null) {
            try {
                assertEquals(true, page.evaluate("typeof window.$ === 'undefined' && typeof window.jQuery === 'undefined'"));
                assertEquals(List.of(), errors);
            } finally {
                page.context().close();
            }
        }
    }

    @Test
    void validationBlocksFileControlsUntilDocumentOrderIsSaved() {
        page.evaluate("""
                async () => {
                    adapter.filesInput.maxSizeBytes = 0;
                    adapter.pond.element.multiple = true;
                    await adapter.pond.addFiles([
                        new File(['a'], 'a.pdf', {type: 'application/pdf'}),
                        new File(['b'], 'b.pdf', {type: 'application/pdf'})
                    ]);
                    adapter.cleanupAbortedUploads = async () => {};
                    adapter.pond.processFiles = () => new Promise(resolve => window.finishUpload = resolve);
                    adapter.synchronizeDocumentOrder = () => new Promise(resolve => window.finishOrder = resolve);
                    window.batchUpload = adapter.upload();
                }
                """);
        page.waitForFunction("() => typeof window.finishUpload === 'function'");
        assertEquals(true, page.locator("file-pond").evaluate("element => element.inert"));
        org.junit.jupiter.api.Assertions.assertThrows(com.microsoft.playwright.TimeoutError.class,
                () -> page.locator("file-pond button[data-browse]").click(new Locator.ClickOptions().setTimeout(500)));
        page.evaluate("() => window.finishUpload([])");
        page.waitForFunction("() => typeof window.finishOrder === 'function'");
        assertEquals(true, page.locator("file-pond").evaluate("element => element.inert"));
        page.evaluate("async () => { window.finishOrder(); await window.batchUpload; }");
        assertEquals(false, page.locator("file-pond").evaluate("element => element.inert"));
        page.locator("file-pond button[data-browse]").click(new Locator.ClickOptions().setTrial(true));
    }

    @Test
    void singleNativeLabelPreservesTheCaptionAndBrowsingByMouseAndKeyboard() throws Exception {
        Locator browserInput = page.locator("file-pond input[type=file]");
        String browserId = browserInput.getAttribute("id");
        assertThat(page.locator("#es-test-file-label")).hasAttribute("for", page.locator("file-pond").getAttribute("id"));
        assertThat(page.locator("file-pond")).hasAttribute("aria-labelledby", "es-test-file-label");
        FileChooser chooser = page.waitForFileChooser(() -> page.locator("file-pond button[data-browse]").click());
        assertEquals(browserId, chooser.element().getAttribute("id"));
        chooser.setFiles(new java.nio.file.Path[0]);
        FileChooser keyboardChooser = page.waitForFileChooser(() -> page.locator("file-pond button[data-browse]").press("Enter"));
        assertEquals(browserId, keyboardChooser.element().getAttribute("id"));
        keyboardChooser.setFiles(new java.nio.file.Path[0]);
        page.addScriptTag(new Page.AddScriptTagOptions().setContent(
                resource("static/vendor/axe-core/axe.min.js")));
        assertEquals(0, page.evaluate("""
                async () => {
                    const results = await axe.run(document, {runOnly: ['form-field-multiple-labels', 'label']});
                    return results.violations.length + results.incomplete.length;
                }
                """));
        assertEquals(List.of(), errors);
    }

    @Test
    void asksForAMaskedPasswordAndAllowsRetryAfterAnIncorrectPassword() {
        page.setViewportSize(320, 700);
        page.click("#es-test-upload");
        Locator dialog = page.locator("#es-id-filepond-pdf-password-es-test-input-dialog");
        assertThat(dialog.locator(".bootbox-body .bootbox-title-icon .fi-rr-lock")).hasCount(1);
        assertThat(dialog.locator(".modal-header")).hasCount(0);
        assertThat(dialog.locator(".modal-footer")).hasCSS("flex-wrap", "wrap");
        assertThat(page.locator("#es-id-filepond-pdf-password-es-test-input")).hasAttribute("type", "password");
        assertThat(page.locator("#es-id-filepond-pdf-password-es-test-input-dialog")).containsText("enregistré sans protection");
        page.fill("#es-id-filepond-pdf-password-es-test-input", "wrong-password");
        page.click("#es-id-filepond-pdf-password-es-test-input-confirm");
        assertThat(page.locator("#es-id-filepond-pdf-password-es-test-input-dialog")).containsText("Mot de passe incorrect");
        page.fill("#es-id-filepond-pdf-password-es-test-input", "correct-password");
        page.click("#es-id-filepond-pdf-password-es-test-input-confirm");
        page.waitForFunction("() => window.uploadResult === 'success'");
        assertEquals(3, uploads);
        assertEquals(List.of(), errors);
    }

    @Test
    void slowDirectUploadShowsStatusBelowFilePond() throws Exception {
        verifySlowUploadStatus(false);
    }

    @Test
    void slowWizardUploadShowsStatusBelowTheModalButtons() throws Exception {
        verifySlowUploadStatus(true);
    }

    private void verifySlowUploadStatus(boolean inModal) throws Exception {
        CountDownLatch releaseResponse = new CountDownLatch(1);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serve(server, "/", "text/html; charset=utf-8", fixture());
        for (String asset : List.of("/bootstrap.js", "/bootstrap.css", "/overrides.css", "/modal-ui.js", "/js/modules/utils/FilePondWidget.js", "/vendor/filepond/filepond.js")) {
            serve(server, asset, asset.endsWith(".js") ? "text/javascript" : "text/css", resource(assetResource(asset)));
        }
        server.createContext("/upload", exchange -> {
            try (exchange) {
                exchange.getRequestBody().transferTo(OutputStream.nullOutputStream());
                if (releaseResponse.await(15, TimeUnit.SECONDS)) {
                    byte[] body = "[]".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        server.start();
        try (Page uploadPage = browser.newPage()) {
            uploadPage.setDefaultNavigationTimeout(60_000);
            uploadPage.onPageError(errors::add);
            String origin = "http://127.0.0.1:" + server.getAddress().getPort();
            uploadPage.navigate(origin + "/?modal=" + inModal);
            assertEquals(List.of(), errors);
            uploadPage.evaluate("() => window.uploadSize = 50 * 1024 * 1024");
            Locator directStatus = uploadPage.locator("file-pond + #es-id-filepond-processing-status-es-test-input");
            Locator status = directStatus;
            if (inModal) {
                assertThat(directStatus).hasCount(0);
                status = uploadPage.locator("#es-test-modal-footer > button + #es-test-modal-processing-status");
                assertThat(status).hasClass(java.util.regex.Pattern.compile("\\bw-100\\b"));
            }
            Locator message = status.locator("span");
            assertThat(status).hasAttribute("role", "status");
            assertThat(message).isHidden();
            double reservedHeight = status.boundingBox().height;
            uploadPage.click("#es-test-upload");
            assertThat(message).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(10000));
            assertThat(message).containsText("Merci de patienter.");
            assertEquals(reservedHeight, status.boundingBox().height);
            releaseResponse.countDown();
            uploadPage.waitForFunction("() => window.uploadResult === 'success'");
            assertThat(message).isHidden();
            assertEquals(reservedHeight, status.boundingBox().height);
            assertEquals(List.of(), errors);
        } finally {
            releaseResponse.countDown();
            server.stop(0);
        }
    }

    private void serve(HttpServer server, String path, String contentType, String content) {
        byte[] body = content.getBytes(StandardCharsets.UTF_8);
        server.createContext(path, exchange -> {
            try (exchange) {
                exchange.getResponseHeaders().set("Content-Type", contentType);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
    }

    private String assetResource(String path) {
        return switch (path) {
            case "/bootstrap.js" -> "static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js";
            case "/overrides.css" -> "static/css/overrides.css";
            case "/bootstrap.css" -> "static/vendor/bootstrap/dist/css/bootstrap.min.css";
            case "/modal-ui.js" -> "static/js/modules/ui/ModalUi.js";
            case "/js/modules/utils/FilePondWidget.js" -> "static/js/modules/utils/FilePondWidget.js";
            case "/vendor/filepond/filepond.js" -> "static/vendor/filepond/filepond.js";
            default -> null;
        };
    }

    @Test
    void cancellationStopsTheUploadWithoutAskingAgain() {
        page.click("#es-test-upload");
        page.click("#es-id-filepond-pdf-password-es-test-input-cancel");
        page.waitForFunction("() => window.uploadResult === 'cancelled'");
        assertEquals(1, uploads);
        assertEquals(List.of(), errors);
    }

    @Test
    void previewUsesLocalizedTemplateAndKeepsUniqueIdsWhenCloned() {
        page.evaluate("() => adapter.getPreviewModal()");
        assertThat(page.locator("#es-id-esup-filepond-preview-modal .modal-title")).hasText(translatedMessage("filepond.preview.title"));
        assertThat(page.locator("#es-id-esup-filepond-preview-modal .js-esup-filepond-preview-close-icon")).hasAttribute("aria-label", "Fermer");
        page.evaluate("""
                () => {
                    document.body.append(cloneTemplate('es-id-signature-slide-template'));
                    document.body.append(cloneTemplate('es-id-signature-slide-template'));
                }
                """);
        assertEquals(true, page.evaluate("() => {const ids = [...document.querySelectorAll('[id]')].map(node => node.id); return ids.length === new Set(ids).size;}"));
        assertEquals(List.of(), errors);
    }

    @Test
    void nativeInputUsesTheFilePondAdapterWithoutACommandFacade() {
        page.navigate("http://signature.test/?native=true");
        page.waitForFunction("() => Boolean(window.nativeFilesInput?.adapter?.pond)");
        assertEquals(true, page.evaluate("nativeFilesInput.input === window.nativeInputElement"));
        assertEquals(0, page.evaluate("nativeFilesInput.adapter.command('getFilesCount')"));
        assertEquals(true, page.evaluate("nativeFilesInput.input.filesInputFilePond === nativeFilesInput"));
        assertEquals(List.of(), errors);
    }

    private String fixture() throws Exception {
        String source = resource("static/js/modules/utils/FilesInput-FilePond.js");
        String adapter = resource("static/js/modules/utils/DomTemplates.js").replace("export function", "function")
                + resource("static/js/modules/utils/EventFactory.js").replace("export class", "class")
                + resource("static/js/prototypes/CsrfToken.js").replace("export class", "class")
                + source.substring(source.indexOf("const DEFAULT_PDF_PREVIEW_SCALE"), source.indexOf("GlobalWorkerOptions.workerSrc"))
                + source.substring(source.indexOf("export default class FilesInputFilePond")).replace("export default class", "class");
        org.thymeleaf.templateresolver.ClassLoaderTemplateResolver resolver = new org.thymeleaf.templateresolver.ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        org.thymeleaf.spring6.SpringTemplateEngine engine = new org.thymeleaf.spring6.SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        org.springframework.context.support.ResourceBundleMessageSource messageSource = new org.springframework.context.support.ResourceBundleMessageSource();
        messageSource.setBasename("i18n/messages");
        messageSource.setDefaultEncoding("UTF-8");
        messageSource.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(messageSource);
        String templates = engine.process("fragments/widgets/client-templates", java.util.Set.of("templates"), new org.thymeleaf.context.Context(Locale.FRENCH));
        ResourceBundle bundle = ResourceBundle.getBundle("i18n.messages", Locale.FRENCH,
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_DEFAULT));
        Map<String, String> messages = new HashMap<>();
        for (String key : List.of("filepond.password.title", "filepond.password.explanation",
                "filepond.password.unlock", "common.action.cancel", "common.action.close", "common.action.confirm")) {
            messages.put(key, bundle.getString(key));
        }
        return """
                <!doctype html><html lang="fr"><head><meta charset="utf-8"><link rel="stylesheet" href="/bootstrap.css"><link rel="stylesheet" href="/overrides.css">
                <script src="/bootstrap.js"></script>
                <script type="module">
                import * as FilePond from '/js/modules/utils/FilePondWidget.js';
                window.FilePond = FilePond;
                </script>
                </head><body><label id="es-test-file-label" for="es-test-input"></label><input id="es-test-input" type="file">
                <button id="es-test-upload">Upload</button><script>
                """ + adapter + "\nwindow.esupMessages = " + new ObjectMapper().writeValueAsString(messages) + ";\n" + """
                window.esupMessage = (key, fallback) => window.esupMessages[key] ?? fallback;
                </script><script src="/modal-ui.js"></script><script>
                document.getElementById('es-test-file-label').textContent = window.esupMessage('filepond.password.title');
                const adapter = new FilePondFilesInputAdapter({input: document.getElementById('es-test-input'),
                    csrf: {headerName: 'X-CSRF-TOKEN', token: 'test'}, changeUploadUrl: () => '/upload',
                    updateFileCountDependentControls: () => {}});
                window.addEventListener('DOMContentLoaded', () => {
                    if (new URLSearchParams(location.search).get('modal') === 'true') {
                        const footer = document.createElement('div');
                        footer.id = 'es-test-modal-footer';
                        footer.className = 'modal-footer';
                        const status = cloneTemplate('es-id-filepond-processing-status-template').firstElementChild;
                        status.id = 'es-test-modal-processing-status';
                        document.getElementById('es-test-input').dataset.esProcessingStatus = status.id;
                        footer.append(document.getElementById('es-test-upload'), status);
                        document.body.append(footer);
                    }
                    adapter.init([]);
                    if (new URLSearchParams(location.search).get('native') === 'true') {
                        const form = document.createElement('form');
                        form.action = '/upload';
                        const input = document.createElement('input');
                        input.type = 'file';
                        input.id = 'es-test-native-input';
                        input.name = 'multipartFiles';
                        form.append(input);
                        document.body.append(form);
                        window.nativeInputElement = input;
                        window.nativeFilesInput = new FilesInputFilePond(input,
                            1000000, {headerName:'X-CSRF-TOKEN',token:'test'}, [], false, null);
                    }
                });
                adapter.rememberActiveUploadDocuments = () => {};
                adapter.rememberAbortedUpload = () => {};
                adapter.handleUploadAbort = () => {};
                document.getElementById('es-test-upload').onclick = () => adapter.processFile('multipartFiles',
                    new File([new Uint8Array(window.uploadSize || 4)], 'locked.pdf', {type: 'application/pdf'}),
                    () => window.uploadResult = 'success', error => window.uploadResult = error,
                    () => {}, () => window.uploadResult = 'cancelled');
                </script>
                """ + templates + "</body></html>";
    }

    private String resource(String path) throws Exception {
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(path)) {
            if (stream == null) throw new IllegalStateException("Missing resource " + path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
