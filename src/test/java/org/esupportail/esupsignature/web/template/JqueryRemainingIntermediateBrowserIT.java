package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.InputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JqueryRemainingIntermediateBrowserIT {
    private Playwright playwright;
    private Browser browser;
    private Page page;
    private final List<String> errors = new ArrayList<>();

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

    @Test
    void notificationsKeepTimersEscapedDetailsBackdropAndDelegatedDismissal() {
        open("""
                <div id="es-id-snackbar" data-es-delay="100" aria-hidden="true"></div><div id="toast-backdrop">Backdrop</div>
                <div id="toast-custom" class="es-toast" data-es-backdrop="true"><div id="message-custom"></div><progress></progress>
                <button data-es-dismiss="notification"><span id="es-test-dismiss">Close</span></button></div>
                <template id="es-id-notification-details-template"><details><pre></pre></details></template>
                """);
        page.evaluate("""
                async () => {
                    const {default: NotificationCenter} = await import('/js/modules/ui/NotificationCenter.js');
                    window.center = new NotificationCenter();
                    window.sameCenter = center === new NotificationCenter();
                    center.launch({type: 'custom', text: '<img src=x onerror=alert(1)>', delay: 0});
                }
                """);
        assertEquals(true, page.evaluate("window.sameCenter"));
        assertThat(page.locator("#message-custom pre")).hasText("<img src=x onerror=alert(1)>");
        assertThat(page.locator("#message-custom img")).hasCount(0);
        page.locator("#toast-backdrop").click();
        assertThat(page.locator("#toast-custom")).hasAttribute("aria-hidden", "true");
        page.evaluate("center.launch({type:'custom',text:'Details',delay:0})");
        page.locator("#es-test-dismiss").click();
        assertThat(page.locator("#toast-custom")).hasAttribute("aria-hidden", "true");
        page.evaluate("document.dispatchEvent(new CustomEvent('esup:notify', {detail:{type:'success',text:'Saved'}}))");
        assertThat(page.locator("#es-id-snackbar")).hasText("Saved");
        page.waitForFunction("() => document.getElementById('es-id-snackbar').getAttribute('aria-hidden') === 'true'");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void fieldUpdatesKeepTheirJsonContractAndRestoreTheSaveButton(boolean fail) {
        List<String> bodies = new ArrayList<>();
        open("""
                <button id="es-id-save-button">Save</button><div id="es-id-snackbar"></div>
                <form id="17" name="field-update-17"><input name="description" value="Description"><input name="fieldType" value="text">
                <input type="checkbox" name="required" checked><input type="checkbox" name="prefill">
                <input name="valueServiceName" value="ldap"><input name="valueType" value="person"><input name="valueReturn" value="mail;free">
                <select name="workflowStepsIds" multiple><option value="3" selected>3</option><option value="8" selected>8</option></select></form>
                """);
        page.route("**/user/forms/42/fields/update-all", route -> {
            assertEquals("PUT", route.request().method());
            assertEquals("token", route.request().headers().get("x-csrf-token"));
            bodies.add(route.request().postData());
            int status = 200;
            if (fail) status = 500;
            route.fulfill(new Route.FulfillOptions().setStatus(status).setBody(""));
        });
        page.evaluate("""
                async () => {
                    const {FormFieldsUi} = await import('/js/modules/ui/forms/FormFieldsUi.js');
                    window.ui = new FormFieldsUi('user',42,{}, {saveSuccess:'Saved',saveError:'Error'});
                    await ui.saveFields();
                }
                """);
        assertEquals(1, bodies.size());
        assertEquals(Map.of("id", 17, "description", "Description", "fieldType", "text", "required", true,
                "valueServiceName", "ldap", "valueType", "person", "valueReturn", "mail;free", "workflowStepsIds", List.of(3,8)),
                page.evaluate("""
                        value => {const field=JSON.parse(value)[0]; const {id,description,fieldType,required,valueServiceName,valueType,valueReturn,workflowStepsIds}=field;
                        return {id,description,fieldType,required,valueServiceName,valueType,valueReturn,workflowStepsIds};}
                        """, bodies.get(0)));
        assertThat(page.locator("#es-id-save-button")).not().hasClass("disabled");
        assertEquals(null, page.locator("#es-id-save-button").getAttribute("aria-disabled"));
        String message = "Saved";
        if (fail) message = "Error";
        assertThat(page.locator("#es-id-snackbar")).hasText(message);
    }

    @Test
    void formSignOrderKeepsItsFlatArrayAndUrlEncodedBody() {
        List<String> bodies = new ArrayList<>();
        open("""
                <button id="saveButton">Save</button><div id="es-id-snackbar"></div>
                <select id="srp_12"><option value="3" selected>3</option></select>
                <select id="srp_15" disabled><option value="9" selected>9</option></select><select id="srp_18"></select>
                """);
        page.route("**/user/forms/update-signs-order/42?**", route -> {
            assertEquals("POST", route.request().method());
            assertTrue(route.request().url().endsWith("?_csrf=token"));
            bodies.add(route.request().postData());
            route.fulfill(new Route.FulfillOptions().setStatus(200).setBody(""));
        });
        page.evaluate("""
                async () => {
                    const {default: FormSignsUi} = await import('/js/modules/ui/forms/FormSignsUi.js');
                    new FormSignsUi('user',42,{parameterName:'_csrf',token:'token'});
                }
                """);
        page.waitForNavigation(() -> page.locator("#saveButton").click());
        assertEquals(1, bodies.size());
        assertEquals("srpMap=[\"12\",\"3\",\"15\",\"9\",\"18\",null]",
                java.net.URLDecoder.decode(bodies.get(0), StandardCharsets.UTF_8));
    }

    @Test
    void toolbarStateAndDestructionUseNativeListeners() {
        open("""
                <div id="es-id-nav-tools"><button id="es-id-add-comment-button">Comment</button>
                <button id="es-id-add-spot-button">Spot</button></div>
                <div id="es-id-comments-tools"></div><div id="es-id-insert-btn-div"><button id="es-test-insert">Insert</button></div>
                <button id="es-id-auto-rotate">Rotate</button>
                """);
        page.evaluate("""
                async () => {
                    const {SignToolbar} = await import('/js/modules/ui/signrequests/SignToolbar.js');
                    window.comments = 0;
                    window.toolbar = new SignToolbar({onAddComment: () => comments++});
                    toolbar.bind(); toolbar.bind();
                }
                """);
        page.locator("#es-id-add-comment-button").click();
        assertEquals(1, page.evaluate("comments"));
        page.evaluate("toolbar.setAnnotationActionActive('spot')");
        assertThat(page.locator("#es-id-add-comment-button")).isDisabled();
        assertThat(page.locator("#es-id-add-spot-button")).hasAttribute("aria-pressed", "true");
        page.evaluate("toolbar.setInsertActionsDisabled(true)");
        assertThat(page.locator("#es-test-insert")).isDisabled();
        assertThat(page.locator("#es-id-auto-rotate")).isDisabled();
        page.evaluate("toolbar.setAnnotationActionButtonsDisabled(false,false); toolbar.destroy()");
        page.locator("#es-id-add-comment-button").click();
        assertEquals(1, page.evaluate("comments"));
    }

    @Test
    void unsubscribeRequiresConfirmationBeforeSubmitting() {
        open("<form id='es-id-unsubscribe-form' data-confirm-title='Stop following' data-confirm-message='Access will be lost'><button id='es-id-unsubscribe'>Unsubscribe</button></form>");
        page.evaluate("""
                async () => {
                    window.esupDialog = {confirm: options => window.unsubscribeDialog = options};
                    window.submissions = 0;
                    await import('/js/modules/signrequests/SignRequestModals.js');
                    document.getElementById('es-id-unsubscribe-form').addEventListener('submit', event => {
                        if (!event.defaultPrevented) window.submissions++;
                        event.preventDefault();
                    });
                }
                """);
        page.locator("#es-id-unsubscribe").click();
        assertEquals(0, page.evaluate("submissions"));
        assertEquals("Access will be lost", page.evaluate("unsubscribeDialog.message"));
        page.evaluate("unsubscribeDialog.callback(false)");
        assertEquals(0, page.evaluate("submissions"));
        page.locator("#es-id-unsubscribe").click();
        page.evaluate("unsubscribeDialog.callback(true)");
        assertEquals(1, page.evaluate("submissions"));
        page.evaluate("document.getElementById('es-id-unsubscribe-form').requestSubmit()");
        assertEquals(1, page.evaluate("submissions"));
        page.evaluate("unsubscribeDialog.callback(true)");
        assertEquals(2, page.evaluate("submissions"));
    }

    @Test
    void unsubscribeRemainsAvailableWhenAnnotationsAreDisabled() {
        open("<div id='es-id-comments-tools'></div><form><button id='es-id-unsubscribe'>Unsubscribe</button></form>");
        page.evaluate("""
                async () => {
                    const {SignToolbar} = await import('/js/modules/ui/signrequests/SignToolbar.js');
                    new SignToolbar().setAnnotationActionButtonsDisabled(true, true);
                }
                """);
        assertThat(page.locator("#es-id-comments-tools")).hasAttribute("aria-disabled", "true");
        assertThat(page.locator("#es-id-unsubscribe")).isEnabled();
    }

    @Test
    void nexuDeviceChoicesAndRootDiscoveryWorkWithoutJquery() {
        open("""
                <div id="es-test-nexu" class="js-nexu-process"><input class="nexu-id" value="12"><input class="nexu-id" value="15">
                <div id="es-id-dss-client-panel"><span id="es-id-dss-client-panel-title"></span>
                <span id="es-id-dss-client-panel-description"></span><div id="es-id-dss-client-connected-list"></div>
                <span id="es-id-dss-client-not-connected">Unavailable</span><button id="es-id-dss-client-sign-button">Sign</button></div>
                <div id="es-id-alert-nexu"></div><div data-nexu-view="choose-client">Choose</div>
                <template id="es-id-dss-client-device-template"><label><input type="radio" class="dss-client-device" name="device"><strong></strong><span data-device-host></span></label></template></div>
                """);
        page.evaluate("""
                async () => {
                    const {NexuProcessUi} = await import('/js/modules/ui/signrequests/NexuProcessUi.js');
                    window.process = new NexuProcessUi(document.getElementById('es-test-nexu'));
                    window.roots = NexuProcessUi.collectRootElements([process.rootElement]).length;
                    process.applyDssClientStatus({hasConnectedDssClient:true,hasRegisteredDssClient:true, devices:[]});
                }
                """);
        assertEquals(1, page.evaluate("roots"));
        assertEquals(List.of(12,15), page.evaluate("process.getIds()"));
        assertThat(page.locator("#es-id-dss-client-sign-button")).isDisabled();
        page.evaluate("process.applyDssClientStatus({hasConnectedDssClient:true,hasRegisteredDssClient:true,devices:[{connected:true,deviceId:'a',displayName:'A'},{connected:true,deviceId:'b',displayName:'B'}]})");
        assertThat(page.locator(".dss-client-device")).hasCount(2);
        assertThat(page.locator(".dss-client-device").first()).isChecked();
        assertThat(page.locator("#es-id-dss-client-connected-list")).isVisible();
    }

    @Test
    void pdfProgressKeepsAccessibilityAndErrorStateWithNativeContainer() {
        open("""
                <div id="es-id-pdf"></div><div id="es-id-pdf-progress-bar"><div class="progress-bar"></div></div>
                <span id="es-id-pdf-progress-label"></span><span id="es-id-pdf-loading-status" data-loading="Loading" data-complete="Complete" data-error="Error"></span>
                """);
        page.evaluate("""
                async () => {
                    const {PdfProgressController} = await import('/js/modules/utils/pdf/PdfProgressController.js');
                    window.progress = new PdfProgressController({pdfDiv:document.getElementById('es-id-pdf')});
                    progress.startProgress();
                }
                """);
        assertThat(page.locator("#es-id-pdf")).hasAttribute("aria-busy", "true");
        assertThat(page.locator("#es-id-pdf-progress-label")).hasText("Loading");
        page.evaluate("progress.failProgress()");
        assertThat(page.locator(".progress-bar")).hasClass("progress-bar bg-danger");
        assertThat(page.locator("#es-id-pdf")).hasAttribute("aria-busy", "false");
        assertThat(page.locator("#es-id-pdf-loading-status")).hasText("Error");
        page.evaluate("progress.stopProgress()");
        assertThat(page.locator("#es-id-pdf-progress-label")).hasText("Complete");
    }

    @Test
    void sharedRecipientsKeepTargetRestrictionsAndValidationWithoutJquery() {
        open("""
                <select id="es-id-select-target"><option value="all">All</option><option value="workflow">Workflow</option><option value="form">Form</option></select>
                <div id="es-id-select-workflow-div" class="d-none"><select id="es-id-select-workflow"><option data="[sign,view]">Workflow</option></select></div>
                <div id="es-id-select-form-div" class="d-none"><select id="es-id-select-form"><option data="[view]">Form</option></select></div>
                <div id="es-id-sign-mod" class="d-none">Mode</div>
                <form id="es-id-share-form" data-type-required-message="Choose a type">
                    <div class="form-check required"><input type="checkbox" id="check-sign"><input type="checkbox" id="check-view"></div>
                    <button id="es-id-submit-share" type="button">Save</button><button id="es-id-send-share" type="submit">Submit</button>
                </form>
                """);
        page.evaluate("""
                async () => {
                    window.alerts = []; window.shareSubmissions = 0;
                    window.esupDialog = {alert: options => alerts.push(options.message)};
                    document.getElementById('es-id-share-form').addEventListener('submit', event => {event.preventDefault(); shareSubmissions++;});
                    const {default: ShareUi} = await import('/js/modules/ui/users/ShareUi.js');
                    window.share = new ShareUi();
                }
                """);
        page.locator("#es-id-submit-share").click();
        assertEquals(List.of("Choose a type"), page.evaluate("alerts"));
        page.locator("#check-sign").check();
        assertThat(page.locator("#es-id-sign-mod")).isVisible();
        page.selectOption("#es-id-select-target", "form");
        page.dispatchEvent("#es-id-select-form", "change");
        assertThat(page.locator("#check-sign")).isDisabled();
        assertThat(page.locator("#check-view")).isEnabled();
        page.selectOption("#es-id-select-target", "all");
        assertThat(page.locator("#check-sign")).isEnabled();
        page.locator("#es-id-submit-share").click();
        assertEquals(1, page.evaluate("shareSubmissions"));
    }

    @Test
    void recipientSelectorUsesNativeElementsWithTheExistingSlimSelect() {
        open("""
                <script src="/vendor/slim-select/dist/slimselect.js"></script>
                <span id="es-id-select-user-messages" data-placeholder-multiple="Users" data-placeholder-single="User"
                      data-add-external="Add" data-no-results="None" data-searching="Search" data-search-placeholder="Email" data-remove-user="Remove"></span>
                <select id="es-test-users" multiple data-es-check-list="false"><option value="alice@example.org">Alice</option><option value="bob@example.org">Bob</option></select>
                <template id="es-id-icon-generic-template"><i></i></template>
                <template id="es-id-select-user-option-template"><span><span class="es-select-user-avatar"></span><span data-user-name></span><span class="badge">External</span><small></small></span></template>
                <template id="es-id-icon-trash-template"><i>Remove</i></template>
                """);
        page.evaluate("""
                async () => {
                    const {default: SelectUser} = await import('/js/modules/utils/SelectUser.js');
                    window.users = new SelectUser('es-test-users',null,null,null);
                    users.slimSelect.setSelected(['alice@example.org','bob@example.org']);
                }
                """);
        assertEquals(List.of("alice@example.org", "bob@example.org"), page.evaluate("users.getSelected()"));
        assertEquals(true, page.evaluate("users.selectField instanceof HTMLSelectElement"));
        page.evaluate("users.slimSelect.setSelected(['bob@example.org'])");
        assertEquals(List.of("bob@example.org"), page.evaluate("users.getSelected()"));
    }

    @Test
    void manualFormNamesKeepTheirNormalizationAndClonedInputsAreCleared() {
        open("""
                <input id="es-id-title"><input id="name"><input id="es-id-title-manual"><input id="es-id-name-manual">
                <div id="es-id-repeating-input-fields"><div class="es-entry"><input value="Existing"><button id="es-id-btn-add-field" class="btn-add-field btn-success">Add</button></div></div>
                <template id="es-id-icon-minus-template"><span>Minus</span></template>
                """);
        page.evaluate("""
                async () => {
                    const {FormManualAdd} = await import('/js/modules/ui/forms/FormManualAdd.js');
                    new FormManualAdd();
                }
                """);
        page.locator("#es-id-title").fill("Form A / 2026");
        assertThat(page.locator("#name")).hasValue("form_a___2026");
        page.locator("#es-id-title-manual").fill("Nom_à-12!");
        page.dispatchEvent("#es-id-title-manual", "change");
        assertThat(page.locator("#es-id-name-manual")).hasValue("Nom12");
        page.locator("#es-id-btn-add-field").click();
        assertThat(page.locator(".es-entry")).hasCount(2);
        assertThat(page.locator(".es-entry").last().locator("input")).hasValue("");
        assertThat(page.locator(".es-entry").first().locator("button")).hasClass("btn-remove btn-danger");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void printingPreservesThePopupUrlAndHandlesBlockedPopups(boolean blocked) {
        open("<button id='es-id-print-last-file-button' data-print-url='/document.pdf'>Print</button>");
        page.evaluate("""
                async blocked => {
                    window.printCalls = 0;
                    window.open = (...args) => {
                        window.printArguments = args;
                        if (blocked) return null;
                        return {print: () => printCalls++};
                    };
                    await import('/js/modules/signrequests/SignRequestPrint.js');
                }
                """, blocked);
        page.locator("#es-id-print-last-file-button").click();
        assertEquals(List.of("/document.pdf", "", ""), page.evaluate("printArguments"));
        if (!blocked) page.waitForFunction("() => printCalls === 1");
        if (blocked) assertEquals(0, page.evaluate("printCalls"));
    }

    @Test
    void signedFileReuseKeepsTheDownloadedFileNameAndAdapterCommands() {
        open("""
                <div id="es-id-wiz-fast-sign-div"></div><input id="es-test-file" type="file"><input id="es-id-title">
                <button id="es-test-reuse" class="js-reuse-last-signed-file" data-document-id="44" data-filename="fallback.pdf">
                <span class="js-reuse-last-signed-spinner d-none"></span><span class="js-reuse-last-signed-icon">Reuse</span></button>
                """);
        page.route("**/js/modules/ui/WizUi.js*", route -> route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody("""
                export class WizUi {
                    constructor(id, element) {
                        window.wizardNativeElement = element instanceof Element;
                        this.input = [document.getElementById('es-test-file')];
                        window.fileCommands = [];
                        this.fileInput = {adapter:{command(name,...args) {
                            fileCommands.push(name);
                            if (name === 'readFiles') window.reusedFile = {name:args[0][0].name,type:args[0][0].type};
                        }}};
                    }
                    fastStartSign(callback) {return callback(this);}
                    requestModalFocus() {window.reusedFileFocused = true;}
                }
                """)));
        page.route("**/ws-secure/global/get-file/44", route -> route.fulfill(new Route.FulfillOptions()
                .setContentType("application/pdf").setHeaders(Map.of("Content-Disposition", "attachment; filename*=UTF-8''signature%20sign%C3%A9e.pdf")).setBody("file")));
        page.evaluate("import('/js/modules/signrequests/SignRequestReuseSignedDocument.js')");
        page.locator("#es-test-reuse").click();
        page.waitForFunction("() => window.reusedFileFocused === true");
        assertEquals(true, page.evaluate("wizardNativeElement"));
        assertEquals(List.of("clear", "clearFileStack", "readFiles"), page.evaluate("fileCommands"));
        assertEquals(Map.of("name", "signature signée.pdf", "type", "application/pdf"), page.evaluate("reusedFile"));
        assertThat(page.locator("#es-id-title")).hasValue("signature signée");
        assertThat(page.locator("#es-test-reuse")).isEnabled();
    }

    @Test
    void refusalSourceSwitchKeepsRequiredUploadAndNativeInputBoundary() {
        open("""
                <div id="es-id-clone-modal" class="modal show">
                <input id="es-id-doc-source-existing" type="radio" name="documentSource" checked>
                <input id="es-test-source-upload" type="radio" name="documentSource">
                <div id="es-id-existing-block">Existing</div><div id="es-id-upload-block"><input id="es-id-multipart-files1" type="file"></div>
                </div>
                """);
        page.route("**/js/modules/utils/FilesInput.js*", route -> route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody("""
                export default class FilesInput {
                    constructor(input) {window.uploadInputIsNative = input instanceof HTMLInputElement;}
                }
                """)));
        page.evaluate("import('/js/modules/signrequests/SignRequestRefusalModal.js')");
        assertEquals(true, page.evaluate("() => window.uploadInputIsNative === undefined"));
        assertThat(page.locator("#es-id-upload-block")).isHidden();
        assertEquals(false, page.locator("#es-id-multipart-files1").evaluate("element => element.required"));
        page.locator("#es-test-source-upload").check();
        assertEquals(true, page.evaluate("() => window.uploadInputIsNative"));
        assertThat(page.locator("#es-id-existing-block")).isHidden();
        assertThat(page.locator("#es-id-upload-block")).isVisible();
        assertEquals(true, page.locator("#es-id-multipart-files1").evaluate("element => element.required"));
    }

    @Test
    void datePickerUsesNativeChangeEventsWithoutTheJqueryProvider() {
        open("""
                <script src="/vendor/@popperjs/core/dist/umd/popper.js"></script>
                <script src="/vendor/@eonasdan/tempus-dominus/dist/js/tempus-dominus.js"></script>
                <input id="es-test-date">
                """);
        page.evaluate("""
                () => {
                    window.dateChanges = 0;
                    const input = document.getElementById('es-test-date');
                    input.addEventListener('change.td', () => dateChanges++);
                    window.picker = new tempusDominus.TempusDominus(input, {localization:{format:'yyyy-MM-dd'}});
                    picker.dates.setValue(tempusDominus.DateTime.convert(new Date(2026,10,29)));
                }
                """);
        assertThat(page.locator("#es-test-date")).hasValue("2026-11-29");
        assertEquals(1, page.evaluate("dateChanges"));
        page.evaluate("picker.dispose()");
    }

    @Test
    void wizardStepPayloadAcceptsNativeSourcesAndExcludesDisabledTargetOptions() {
        open("""
                <div id="es-test-wizard"><input id="es-id-title" value="Title">
                <select id="es-id-target-emails-select" multiple disabled>
                    <option value="included@example.org" selected>Included</option>
                    <option value="disabled@example.org" selected disabled>Disabled</option>
                    <optgroup disabled label="Disabled"><option value="group@example.org" selected>Group</option></optgroup>
                </select>
                <form id="es-test-step" data-es-wiz-slot="1"><textarea id="es-id-wiz-comment-1">Comment</textarea></form></div>
                """);
        page.evaluate("""
                async () => {
                    const {WizUi} = await import('/js/modules/ui/WizUi.js');
                    const wizard = Object.create(WizUi.prototype);
                    wizard.div = document.getElementById('es-test-wizard');
                    window.steps = wizard.buildSteps(document.querySelectorAll('#es-test-step'));
                }
                """);
        assertEquals(1, page.evaluate("steps.length"));
        assertEquals("Title", page.evaluate("steps[0].title"));
        assertEquals("Comment", page.evaluate("steps[0].comment"));
        assertEquals(1, page.evaluate("steps[0].stepNumber"));
        assertEquals(List.of("included@example.org"), page.evaluate("steps[0].targetEmails"));
    }

    private void open(String content) {
        page.route("http://remaining.test/**", route -> {
            String path = URI.create(route.request().url()).getPath();
            if (path.equals("/")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("""
                        <html><head><meta name="_csrf" content="token"><meta name="_csrf_header" content="X-CSRF-TOKEN">
                        <script>window.esupMessage=key=>key;</script></head><body>
                        """ + content + "</body></html>"));
                return;
            }
            String name = "static" + path;
            if (path.startsWith("/vendor/")) name = PlaywrightTestSupport.vendorResource(path);
            try (InputStream input = getClass().getClassLoader().getResourceAsStream(name)) {
                if (input == null) throw new IllegalArgumentException(name);
                route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
            } catch (IOException exception) {
                throw new IllegalStateException(exception);
            }
        });
        page.navigate("http://remaining.test/");
    }
}
