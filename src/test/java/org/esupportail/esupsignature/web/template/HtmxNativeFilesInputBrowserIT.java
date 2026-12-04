package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.*;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

class HtmxNativeFilesInputBrowserIT {
    private static Playwright playwright;
    private static Browser browser;
    private Page page;
    private final List<String> errors = new ArrayList<>();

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
    void openFixture() throws Exception {
        page = browser.newPage();
        page.onPageError(errors::add);
        page.route("http://native.test/**", route -> {
            String path = URI.create(route.request().url()).getPath();
            try {
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(fixture()));
                } else if (path.equals("/bootstrap.js")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody("""
                            import FilesInput from '/js/modules/utils/FilesInput.js';
                            import {htmx} from '/js/modules/utils/Htmx.js';
                            globalThis.esupMessage = key => key;
                            window.htmx = htmx;
                            window.initializeInput = (arrayLike = false, documents = [], readOnly = false) => {
                                const input = document.getElementById('es-test-files');
                                let argument = input;
                                if (arrayLike) argument = [input];
                                window.filesInput = new FilesInput(argument, 1000000,
                                    {headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'token'}, documents, readOnly, 42);
                                window.fileEvents = [];
                                for (const type of ['fileselect', 'fileremoved', 'filebatchselected', 'filebatchuploadsuccess', 'fileuploaderror']) {
                                    input.addEventListener(type, event => fileEvents.push({type, detail: event.detail}));
                                }
                                return true;
                            };
                            window.ready = true;
                            """));
                } else {
                    String name = "static" + path;
                    if (path.startsWith("/vendor/")) name = PlaywrightTestSupport.vendorResource(path);
                    String contentType = "text/javascript";
                    if (path.endsWith(".css")) contentType = "text/css";
                    if (path.endsWith(".woff2") || path.endsWith(".woff") || path.endsWith(".ttf")) {
                        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(name)) {
                            assertNotNull(stream, name);
                            route.fulfill(new Route.FulfillOptions().setContentType("font/woff2").setBodyBytes(stream.readAllBytes()));
                        }
                    } else {
                        route.fulfill(new Route.FulfillOptions().setContentType(contentType).setBody(resource(name)));
                    }
                }
            } catch (Exception e) {
                throw new IllegalStateException(path, e);
            }
        });
        page.navigate("http://native.test/");
        page.waitForFunction("() => window.ready === true");
    }

    @AfterEach
    void closeFixture() {
        try {
            assertEquals(true, page.evaluate("typeof window.$ === 'undefined' && typeof window.jQuery === 'undefined'"));
            assertEquals(List.of(), errors);
        } finally {
            page.context().close();
        }
    }

    @ParameterizedTest
    @CsvSource({"sample.pdf,application/pdf,fi-rr-file-pdf", "document.docx,application/octet-stream,fi-rr-file-word",
            "image.png,image/png,fi-rr-file-image", "archive.zip,application/zip,fi-rr-file-zipper",
            "unknown.xyz,application/octet-stream,fi-rr-file"})
    void fileTypeIconsUseTheExistingApplicationFont(String filename, String type, String iconClass) {
        page.evaluate("""
                async file => {
                    initializeInput();
                    await filesInput.fileInput.addFile(new File(['content'], file.filename, {type:file.type}));
                }
                """, Map.of("filename", filename, "type", type));
        Locator icon = page.locator("file-pond [part=es-file-type-icon]");
        assertThat(icon).hasClass(java.util.regex.Pattern.compile(".*\\b" + iconClass + "\\b.*"));
        assertThat(icon).hasAttribute("aria-hidden", "true");
        page.waitForFunction("""
                () => {
                    const icon = document.querySelector('file-pond').shadowRoot
                        .querySelector('file-pond-entry-list').shadowRoot.querySelector('[part=es-file-type-icon]');
                    return getComputedStyle(icon, '::before').fontFamily.includes('uicons-regular-rounded');
                }
                """);
        assertEquals(true, icon.evaluate("async element => { await document.fonts.ready; return document.fonts.check(getComputedStyle(element, '::before').font); }"));
    }

    @ParameterizedTest
    @ValueSource(ints = {390, 1440})
    void nativeIconControlsKeepLongFilenamesInsideTheItem(int width) {
        page.setViewportSize(width, 900);
        page.evaluate("""
                async () => {
                    initializeInput();
                    await filesInput.fileInput.addFile(new File(['pdf'],
                        'a-very-long-document-name-that-must-not-displace-the-file-actions.pdf',
                        {type:'application/pdf'}));
                }
                """);
        Locator remove = page.locator("file-pond [part~=entry-load-state] button");
        Locator preview = page.locator("file-pond [part~=entry-store-state] button");
        assertThat(remove).hasCount(1);
        assertThat(preview).hasCount(1);
        assertThat(remove.locator("svg")).hasCount(1);
        assertThat(preview.locator("svg")).hasCount(1);
        assertThat(page.locator("file-pond file-pond-frame")).hasCSS("--border", "2px dashed rgba(0, 0, 0, 0.2)");
        assertThat(page.locator("file-pond [part=entry-info-sub]")).hasCSS("font-size", "12px");
        assertEquals(true, page.locator("file-pond [part=entry-info-main]").evaluate("""
                element => {
                    const size = parseFloat(getComputedStyle(element).fontSize);
                    return size >= 14 && size <= 16;
                }
                """));
        assertEquals(true, page.evaluate("""
                () => {
                    const root = filesInput.fileInput.element.shadowRoot.querySelector('file-pond-entry-list').shadowRoot;
                    const name = root.querySelector('[part=entry-info-main]').getBoundingClientRect();
                    const icon = root.querySelector('[part=es-file-type-icon]').getBoundingClientRect();
                    const remove = root.querySelector('[part=entry-load-state]').getBoundingClientRect();
                    const preview = root.querySelector('[part=entry-store-state]').getBoundingClientRect();
                    return remove.right <= icon.left + 1 && icon.right <= name.left + 1
                        && name.right <= preview.left + 1
                        && getComputedStyle(root.querySelector('[part=entry-info-main]')).textAlign !== 'end';
                }
                """));
        remove.click();
        page.waitForFunction("() => filesInput.fileInput.getFiles().length === 0");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void browseAreaShowsPointerAndHoverOnlyWhenEditable(boolean readOnly) {
        page.evaluate("readOnly => initializeInput(false, [], readOnly)", readOnly);
        Locator pond = page.locator("file-pond");
        Locator frame = pond.locator("file-pond-frame");
        String initialBackground = (String) frame.evaluate(
                "element => getComputedStyle(element).getPropertyValue('--background-color').trim()");
        pond.hover(new Locator.HoverOptions().setPosition(5, 5));
        String hoveredBackground = (String) frame.evaluate(
                "element => getComputedStyle(element).getPropertyValue('--background-color').trim()");
        if (readOnly) {
            assertThat(pond).not().hasCSS("cursor", "pointer");
            assertEquals(initialBackground, hoveredBackground);
        } else {
            assertThat(pond).hasCSS("cursor", "pointer");
            assertNotEquals(initialBackground, hoveredBackground);
            assertEquals(page.evaluate("getComputedStyle(document.body).getPropertyValue('--bs-secondary-bg').trim()"),
                    hoveredBackground);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void clickingTheBackgroundOrAFileNameOpensTheChooserOnce(boolean withFile) {
        List<FileChooser> choosers = new ArrayList<>();
        page.onFileChooser(choosers::add);
        page.evaluate("() => initializeInput()");
        if (withFile) {
            page.evaluate("async () => await filesInput.fileInput.addFile(new File(['text'], 'note.txt'))");
        }
        FileChooser chooser = page.waitForFileChooser(() -> {
            if (withFile) {
                Locator name = page.locator("file-pond [part=entry-info-main]");
                name.waitFor();
                com.microsoft.playwright.options.BoundingBox bounds = name.boundingBox();
                page.mouse().click(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2);
            } else {
                page.locator("file-pond").click(new Locator.ClickOptions().setPosition(5, 5));
            }
        });
        assertEquals(1, choosers.size());
        chooser.setFiles(new java.nio.file.Path[0]);
    }

    @Test
    void draggingAFileReordersItWithoutOpeningTheChooser() {
        List<FileChooser> choosers = new ArrayList<>();
        page.onFileChooser(choosers::add);
        page.evaluate("""
                async () => {
                    initializeInput();
                    await filesInput.fileInput.addFiles([
                        new File(['first'], 'first.txt'), new File(['second'], 'second.txt')]);
                }
                """);
        Locator first = page.locator("file-pond [part=entry-info-main]").filter(
                new Locator.FilterOptions().setHasText("first.txt"));
        Locator second = page.locator("file-pond [part=entry-info-main]").filter(
                new Locator.FilterOptions().setHasText("second.txt"));
        second.waitFor();
        page.waitForTimeout(500);
        com.microsoft.playwright.options.BoundingBox start = first.boundingBox();
        com.microsoft.playwright.options.BoundingBox end = second.boundingBox();
        page.mouse().move(start.x + 10, start.y + 10);
        page.mouse().down();
        page.waitForTimeout(200);
        page.mouse().move(end.x + 10, end.y + end.height + 10,
                new Mouse.MoveOptions().setSteps(20));
        page.waitForTimeout(500);
        page.mouse().up();
        page.waitForFunction("() => filesInput.fileInput.getFiles()[0].filename === 'second.txt'");
        assertEquals(List.of(), choosers);
    }

    @Test
    void initializingInsideAHiddenModalWaitsForVisibleBounds() {
        page.evaluate("""
                () => {
                    document.getElementById('es-test-scope').style.display = 'none';
                    initializeInput();
                }
                """);
        page.waitForTimeout(200);
        assertEquals(List.of(), errors);
        page.evaluate("() => document.getElementById('es-test-scope').style.display = ''");
        page.locator("file-pond button[data-browse]").waitFor();
        page.evaluate("async () => await filesInput.fileInput.addFile(new File(['text'], 'note.txt'))");
        assertThat(page.locator("file-pond [part=entry-info-main]")).hasText("note.txt");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void nativeAndArrayLikeInputsKeepFileCountAndZipOptions(boolean arrayLike) {
        page.evaluate("value => initializeInput(value)", arrayLike);
        assertThat(page.locator("#es-test-minimum")).hasClass("d-none");
        assertThat(page.locator("#es-test-exactly-one")).hasClass("d-none");
        assertThat(page.locator("#es-test-unzip-container")).hasClass("d-none");
        page.evaluate("async () => await filesInput.fileInput.addFile(new File(['zip'], 'archive.zip', {type:'application/zip'}))");
        assertThat(page.locator("#es-test-exactly-one")).not().hasClass("d-none");
        assertThat(page.locator("#es-test-unzip")).isChecked();
        assertEquals("/ws-secure/global/add-docs/42?_csrf=token&unzip=true", page.evaluate("filesInput.changeUploadUrl()"));
        page.evaluate("async () => await filesInput.fileInput.addFile(new File(['text'], 'text.txt', {type:'text/plain'}))");
        assertThat(page.locator("#es-test-minimum")).not().hasClass("d-none");
        assertThat(page.locator("#es-test-exactly-one")).hasClass("d-none");
        assertThat(page.locator("#es-test-one-option")).not().isChecked();
        assertEquals(List.of("archive.zip", "text.txt"), page.evaluate("filesInput.getSelectedFiles().map(file => file.name).sort()"));
        page.evaluate("async () => await filesInput.fileInput.removeFiles()");
        assertThat(page.locator("#es-test-minimum")).hasClass("d-none");
        assertThat(page.locator("#es-test-unzip-container")).hasClass("d-none");
        assertThat(page.locator("#es-test-unzip")).not().isChecked();
        assertEquals(true, page.evaluate("fileEvents.some(event => event.type === 'fileselect' && event.detail[0].file.name === 'archive.zip')"));
    }

    @Test
    void uploadKeepsMultipartCsrfDocumentOrderAndNativeSuccessEvent() {
        page.route("**/ws-secure/global/add-docs/42?**", route -> {
            assertEquals("POST", route.request().method());
            assertEquals("token", route.request().headers().get("x-csrf-token"));
            assertTrue(route.request().postData().contains("name=\"multipartFiles\"; filename=\"note.txt\""));
            route.fulfill(new Route.FulfillOptions().setContentType("application/json").setBody("[{\"id\":17,\"fileName\":\"note.txt\"}]"));
        });
        List<String> orders = new ArrayList<>();
        page.route("**/ws-secure/global/reorder-docs/42", route -> {
            assertEquals("POST", route.request().method());
            assertEquals("token", route.request().headers().get("x-csrf-token"));
            assertEquals("application/json", route.request().headers().get("content-type"));
            orders.add(route.request().postData());
            route.fulfill(new Route.FulfillOptions().setBody(""));
        });
        page.evaluate("""
                async () => {
                    initializeInput();
                    await filesInput.fileInput.addFile(new File(['content'], 'note.txt', {type:'text/plain'}));
                    await filesInput.adapter.command('upload');
                }
                """);
        assertEquals(List.of("[17]"), orders);
        assertEquals(1, page.evaluate("fileEvents.filter(event => event.type === 'filebatchuploadsuccess').length"));
        assertEquals(false, page.evaluate("filesInput.adapter.locked"));
    }

    @Test
    void uploadErrorIsReportedWithoutASuccessEventAndAllowsRetry() {
        page.route("**/ws-secure/global/add-docs/42?**", route -> route.fulfill(new Route.FulfillOptions()
                .setStatus(400).setContentType("application/json").setBody("{\"message\":\"Invalid document\"}")));
        page.evaluate("""
                async () => {
                    initializeInput();
                    await filesInput.fileInput.addFile(new File(['content'], 'note.txt', {type:'text/plain'}));
                    await filesInput.adapter.command('upload');
                }
                """);
        assertThat(page.locator(".es-filepond-upload-error")).hasText("Invalid document");
        assertEquals(0, page.evaluate("fileEvents.filter(event => event.type === 'filebatchuploadsuccess').length"));
        assertEquals(true, page.evaluate("fileEvents.some(event => event.type === 'fileuploaderror' && event.detail[0] === 'Invalid document')"));
        assertEquals(false, page.evaluate("filesInput.adapter.locked"));
        page.route("**/ws-secure/global/add-docs/42?**", route -> route.fulfill(new Route.FulfillOptions().setBody("[]")));
        page.evaluate("async () => await filesInput.adapter.command('upload')");
        assertEquals(1, page.evaluate("fileEvents.filter(event => event.type === 'filebatchuploadsuccess').length"));
    }

    @Test
    void cloneFormKeepsNativeMultipartFilesAndCommandClearUnlocksTheInput() {
        page.evaluate("""
                async () => {
                    document.getElementById('es-test-form').action = '/user/signrequests/clone/42';
                    initializeInput();
                    await filesInput.fileInput.addFile(new File(['content'], 'note.txt', {type:'text/plain'}));
                }
                """);
        page.waitForFunction("() => Array.from(new FormData(filesInput.form).getAll('multipartFiles'), file => file.name).includes('note.txt')");
        assertEquals(List.of("note.txt"), page.evaluate("Array.from(new FormData(filesInput.form).getAll('multipartFiles'), file => file.name).filter(Boolean)"));
        assertEquals(1, page.evaluate("filesInput.adapter.command('getFilesCount')"));
        page.evaluate("""
                async () => {
                    filesInput.adapter.command('lock');
                    filesInput.adapter.command('clear');
                    await filesInput.fileInput.removeFiles();
                }
                """);
        assertEquals(false, page.evaluate("filesInput.adapter.locked"));
        assertEquals(0, page.evaluate("filesInput.adapter.command('getFilesCount')"));
    }

    @ParameterizedTest
    @CsvSource({"innerHTML,#es-test-scope", "outerHTML,#es-test-scope", "delete,#es-test-scope", "outerHTML,.es-esup-filepond"})
    void htmxSwapDestroysEachFilePondOnceIncludingWhenTheWidgetIsTheTarget(String style, String target) {
        page.evaluate("""
                ({style, target}) => {
                    initializeInput();
                    window.destroyCalls = 0;
                    const destroy = filesInput.fileInput.destroy;
                    filesInput.fileInput.destroy = () => { destroyCalls++; destroy(); };
                    const trigger = document.getElementById('es-test-swap');
                    trigger.setAttribute('hx-target', target);
                    trigger.setAttribute('hx-swap', style);
                    htmx.process(trigger);
                }
                """, Map.of("style", style, "target", target));
        page.route("**/replacement", route -> route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                .setBody("<div id='es-test-replacement'>Replacement</div><script>window.responseScriptRan = true;</script>")));
        page.locator("#es-test-swap").click();
        page.waitForFunction("() => window.destroyCalls === 1");
        if (!style.equals("delete")) assertThat(page.locator("#es-test-replacement")).isVisible();
        assertEquals(true, page.evaluate("filesInput.abortController.signal.aborted"));
        assertEquals(true, page.evaluate("filesInput.input.filesInputFilePond === undefined"));
        page.evaluate("() => filesInput.destroy()");
        assertEquals(1, page.evaluate("window.destroyCalls"));
        assertEquals(true, page.evaluate("window.responseScriptRan === undefined"));
    }

    @Test
    void appendPreservesWidgetsAndSubsequentReplacementCanInitializeAnotherInput() {
        page.evaluate("""
                () => {
                    initializeInput();
                    window.oldFilesInput = filesInput;
                    document.getElementById('es-test-swap').setAttribute('hx-swap', 'beforeend');
                    htmx.process(document.getElementById('es-test-swap'));
                }
                """);
        page.route("**/replacement", route -> route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                .setBody("<span id='es-test-appended'>Appended</span>")));
        page.locator("#es-test-swap").click();
        assertThat(page.locator("#es-test-appended")).isVisible();
        assertEquals(false, page.evaluate("filesInput.abortController.signal.aborted"));
        page.evaluate("""
                () => {
                    document.getElementById('es-test-swap').setAttribute('hx-swap', 'innerHTML');
                    htmx.process(document.getElementById('es-test-swap'));
                }
                """);
        page.route("**/replacement", route -> route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                .setBody("<form id='es-test-new-form'><input id='es-test-files' name='multipartFiles' type='file'></form>")));
        page.locator("#es-test-swap").click();
        assertThat(page.locator("#es-test-new-form")).isVisible();
        page.evaluate("() => initializeInput()");
        assertEquals(true, page.evaluate("oldFilesInput.abortController.signal.aborted && !filesInput.abortController.signal.aborted"));
        assertThat(page.locator(".es-esup-filepond")).hasCount(1);
    }

    @Test
    void restoringStoredFilesUsesTheAdapterAndNativeBatchEvents() {
        page.evaluate("""
                () => {
                    initializeInput();
                    filesInput.adapter.command('readFiles', [new File(['stored'], 'stored.txt', {type:'text/plain'})]);
                }
                """);
        page.waitForFunction("() => fileEvents.some(event => event.type === 'filebatchselected' && event.detail[0][0].name === 'stored.txt')");
        assertEquals(1, page.evaluate("filesInput.adapter.command('getFilesCount')"));
        assertEquals("stored.txt", page.evaluate("filesInput.adapter.command('getFileList')[0].name"));
        page.evaluate("() => filesInput.adapter.command('clearFileStack')");
        page.waitForFunction("() => filesInput.adapter.command('getFilesCount') === 0");
    }

    @Test
    void wizardRestoresStoredFilesAndStartsUploadThroughTheNativeAdapter() throws Exception {
        String wizard = resource("static/js/modules/ui/WizUi.js").replaceAll("(?m)^import .*\\R", "")
                .replace("export class", "class");
        page.addScriptTag(new Page.AddScriptTagOptions().setContent(wizard + "\nwindow.NativeWizard = WizUi;"));
        page.route("**/ws-secure/global/add-docs/42?**", route -> route.fulfill(new Route.FulfillOptions().setBody("[]")));
        page.evaluate("""
                () => {
                    initializeInput();
                    const wizard = Object.create(NativeWizard.prototype);
                    Object.assign(wizard, {fileInput: filesInput, newSignBookId: 42,
                        files: [new File(['stored'], 'stored.txt', {type:'text/plain'})]});
                    wizard.uploadSignFilesOrSubmit();
                }
                """);
        page.waitForFunction("() => fileEvents.filter(event => event.type === 'filebatchuploadsuccess').length === 1");
        assertEquals(42, page.evaluate("filesInput.signBookId"));
    }

    @Test
    void reorderedInitialAndUploadedDocumentsKeepTheirOrder() {
        page.route("**/ws-secure/global/add-docs/42?**", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("application/json").setBody("[{\"id\":19}]")));
        List<String> orders = new ArrayList<>();
        page.route("**/ws-secure/global/reorder-docs/42", route -> {
            orders.add(route.request().postData());
            route.fulfill(new Route.FulfillOptions().setBody(""));
        });
        page.evaluate("""
                async () => {
                    initializeInput(false, [
                        {id:17, fileName:'first.pdf', size:42, contentType:'application/pdf'},
                        {id:18, fileName:'second.pdf', size:42, contentType:'application/pdf'}]);
                    const file = await filesInput.fileInput.addFile(new File(['text'], 'note.txt'));
                    filesInput.fileInput.element.moveEntry(file.id, 1);
                    filesInput.fileInput.element.moveEntry(filesInput.fileInput.getFiles()[2].id, 0);
                    await filesInput.adapter.command('upload');
                }
                """);
        assertEquals("[18,17,19]", orders.getLast());
        assertEquals(1, page.evaluate("fileEvents.filter(event => event.type === 'filebatchuploadsuccess').length"));
    }

    @Test
    void removingAnInitialDocumentThroughTheWidgetDeletesItOnce() {
        List<FileChooser> choosers = new ArrayList<>();
        page.onFileChooser(choosers::add);
        List<String> removals = new ArrayList<>();
        page.route("**/ws-secure/global/remove-doc/17?**", route -> {
            removals.add(route.request().method());
            route.fulfill(new Route.FulfillOptions().setBody(""));
        });
        page.evaluate("""
                () => initializeInput(false,
                    [{id:17, fileName:'existing.pdf', size:42, contentType:'application/pdf'}])
                """);
        page.locator("file-pond [part~=entry-load-state] button").click();
        page.waitForFunction("() => filesInput.fileInput.getFiles().length === 0");
        assertEquals(List.of("POST"), removals);
        assertEquals(List.of(), choosers);
    }

    @Test
    void readOnlyDocumentsKeepTheirDownloadAndPreviewUrls() {
        List<FileChooser> choosers = new ArrayList<>();
        page.onFileChooser(choosers::add);
        page.evaluate("""
                () => initializeInput(false,
                    [{id:17, fileName:'existing.pdf', size:42, contentType:'application/pdf'}], true)
                """);
        page.waitForFunction("() => filesInput.fileInput.getFiles().length === 1");
        assertEquals(false, page.evaluate("!filesInput.fileInput.element.noBrowse || !filesInput.fileInput.element.noDrop || !filesInput.fileInput.element.readOnly"));
        assertEquals("/ws-secure/global/get-file/17", page.evaluate("filesInput.fileInput.getFile().getMetadata('downloadUrl')"));
        assertEquals("/ws-secure/global/get-file-inline/17", page.evaluate("filesInput.fileInput.getFile().getMetadata('previewUrl')"));
        assertEquals(List.of(), page.evaluate("filesInput.getSelectedFiles()"));
        page.locator("file-pond [part=entry]").click(new Locator.ClickOptions().setPosition(5, 5));
        assertEquals(List.of(), choosers);
        assertThat(page.locator("file-pond [part~=entry-load-state] button")).hasCount(0);
    }

    @ParameterizedTest
    @ValueSource(ints = {204, 403, 200})
    void unsuccessfulOrNonHtmlResponsesPreserveTheWidgets(int status) {
        page.evaluate("() => initializeInput()");
        page.route("**/replacement", route -> {
            assertEquals("text/html", route.request().headers().get("accept"));
            assertEquals("XMLHttpRequest", route.request().headers().get("x-requested-with"));
            assertEquals("token", route.request().headers().get("x-csrf-token"));
            route.fulfill(new Route.FulfillOptions().setStatus(status).setContentType("application/json").setBody("{}"));
        });
        page.locator("#es-test-swap").click();
        page.waitForFunction("() => !document.getElementById('es-test-swap').classList.contains('htmx-request')");
        assertEquals(false, page.evaluate("filesInput.abortController.signal.aborted"));
        assertThat(page.locator(".es-esup-filepond")).hasCount(1);
    }

    @ParameterizedTest
    @CsvSource({"innerHTML,#es-test-scope,1", "outerHTML,#es-test-select,1",
            "delete,#es-test-select,1", "innerHTML,#es-test-select,0"})
    void selectCleanupRespectsWhetherTheSelectItselfIsRemoved(String style, String target, int expected) {
        page.evaluate("""
                ({style, target}) => {
                    const select = document.createElement('select');
                    select.id = 'es-test-select';
                    select.slim = {destroy() {window.selectDestroyCalls++;}};
                    document.getElementById('es-test-scope').append(select);
                    window.selectDestroyCalls = 0;
                    const trigger = document.getElementById('es-test-swap');
                    trigger.setAttribute('hx-target', target);
                    trigger.setAttribute('hx-swap', style);
                    htmx.process(trigger);
                }
                """, Map.of("style", style, "target", target));
        page.route("**/replacement", route -> route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                .setBody("<option value='replacement'>Replacement</option>")));
        page.locator("#es-test-swap").click();
        page.waitForFunction("() => !document.getElementById('es-test-swap').classList.contains('htmx-request')");
        assertEquals(expected, page.evaluate("window.selectDestroyCalls"));
    }

    @Test
    void imagePreviewUsesNativeBootstrapAndReleasesItsObjectUrlOnClose() {
        List<FileChooser> choosers = new ArrayList<>();
        page.onFileChooser(choosers::add);
        page.evaluate("""
                async () => {
                    initializeInput();
                    const image = new File(['<svg xmlns="http://www.w3.org/2000/svg" width="10" height="10"><path d="M0 0L10 10"/></svg>'],
                        'image.svg', {type:'image/svg+xml'});
                    const file = await filesInput.fileInput.addFile(image);
                }
                """);
        page.locator("file-pond [part~=entry-store-state] button").click();
        assertThat(page.locator("#es-id-esup-filepond-preview-modal")).isVisible();
        assertThat(page.locator("#es-id-esup-filepond-preview-modal .js-esup-filepond-preview-body img")).hasCount(1);
        assertEquals(true, page.evaluate("filesInput.adapter.previewObjectUrl.startsWith('blob:')"));
        page.waitForFunction("() => document.getElementById('es-id-esup-filepond-preview-modal').esupFilePondPreviewShown === true");
        page.locator("#es-id-esup-filepond-preview-modal .js-esup-filepond-preview-close").click();
        assertThat(page.locator("#es-id-esup-filepond-preview-modal")).isHidden();
        page.waitForFunction("() => filesInput.adapter.previewObjectUrl === null");
        assertEquals(null, page.evaluate("filesInput.adapter.previewObjectUrl"));
        assertThat(page.locator(".modal-backdrop")).hasCount(0);
        assertEquals(List.of(), choosers);
    }

    private String fixture() throws Exception {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        String templates = engine.process("fragments/widgets/client-templates", Set.of("templates"), new Context(Locale.FRENCH));
        return """
                <!doctype html><html lang="fr"><head><meta charset="utf-8">
                <link rel="stylesheet" href="/vendor/bootstrap/dist/css/bootstrap.min.css">
                <link rel="stylesheet" href="/vendor/@flaticon/flaticon-uicons/css/regular/rounded.css">
                <link rel="stylesheet" href="/css/colors.css">
                <link rel="stylesheet" href="/css/overrides.css">

                <meta name="_csrf" content="token"><meta name="_csrf_header" content="X-CSRF-TOKEN">
                <script src="/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"></script>
                <script type="module" src="/bootstrap.js"></script></head><body>
                <button id="es-test-swap" hx-get="/replacement" hx-target="#es-test-scope">Swap</button>
                <div id="es-test-scope"><form id="es-test-form" action="/upload">
                <label for="es-test-files">Files</label><input id="es-test-files" name="multipartFiles" type="file" multiple>
                <div id="es-test-minimum" data-es-file-count-min="2"><input id="es-test-two-option" type="checkbox" checked></div>
                <div id="es-test-exactly-one" data-es-file-count-equals="1"><input id="es-test-one-option" type="checkbox" checked></div>
                <div id="es-test-unzip-container" data-es-unzip-option-container><input id="es-test-unzip" type="checkbox" data-es-unzip-option></div>
                </form></div>
                """ + templates + "</body></html>";
    }

    private String resource(String path) throws Exception {
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
