package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JqueryBootstrapMigrationBrowserIT {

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
            assertEquals("undefined", page.evaluate("typeof window.jQuery"));
            assertEquals("undefined", page.evaluate("typeof window.$"));
        } finally {
            browser.close();
            playwright.close();
        }
    }

    @Test
    void anonymousSessionsToggleAndDisconnectConfirmationWorkWithoutJquery() {
        open("CurrentSessionsBootstrap", """
                <button id="es-id-toggle-anonymous" aria-pressed="false"><i class="fi-rr-eye-crossed"></i></button>
                <table><tbody id="es-sessions-table-body"><tr class="es-hidden-anonymous-session d-none"><td>Session</td></tr></tbody></table>
                <form id="es-test-disconnect" class="js-confirm-submit" data-confirm-message="Disconnect?">
                    <button>Disconnect</button>
                </form>
                """, "");
        page.locator("#es-id-toggle-anonymous").click();
        assertThat(page.locator("#es-id-toggle-anonymous")).hasAttribute("aria-pressed", "true");
        assertThat(page.locator(".es-hidden-anonymous-session")).not().hasClass("d-none");
        assertThat(page.locator("#es-id-toggle-anonymous i")).hasClass("fi-rr-eye");
        page.locator("#es-id-toggle-anonymous").click();
        assertThat(page.locator(".es-hidden-anonymous-session")).hasClass("es-hidden-anonymous-session d-none");
        assertThat(page.locator("#es-id-toggle-anonymous i")).hasClass("fi-rr-eye-crossed");
        page.onDialog(dialog -> {
            assertEquals("Disconnect?", dialog.message());
            dialog.dismiss();
        });
        assertEquals(false, page.evaluate("document.getElementById('es-test-disconnect').dispatchEvent(new Event('submit', {cancelable: true}))"));
        page.evaluate("window.confirm = () => true");
        assertEquals(true, page.evaluate("document.getElementById('es-test-disconnect').dispatchEvent(new Event('submit', {cancelable: true}))"));
    }

    @Test
    void flagClickStopsRowPropagationAndOtherLabelsStillPropagate() {
        open("DssTlSummaryBootstrap", """
                <table><tbody><tr id="es-test-row"><td><a><span id="es-test-flag" class="small_flag">Flag</span>
                <span id="es-test-label">Label</span></a></td></tr></tbody></table>
                """, "window.rowClicks = 0; document.getElementById('es-test-row').addEventListener('click', () => window.rowClicks++);");
        page.locator("#es-test-flag").click();
        assertEquals(0, page.evaluate("window.rowClicks"));
        page.locator("#es-test-label").click();
        assertEquals(1, page.evaluate("window.rowClicks"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"HomeBootstrap", "NewFragmentBootstrap"})
    void signTypeTogglesSealOptionsAndPreservesLevelRules(String module) {
        open(module, """
                <select id="es-id-wiz-sign-type-1"><option value="visa">Visa</option>
                <option value="pdfSignature">PDF</option><option value="hiddenVisa">Hidden</option></select>
                <div id="es-id-wiz-sign-levels">
                    <select id="es-id-wiz-min-sign-level-1"><option value="simple">Simple</option><option value="advanced">Advanced</option></select>
                    <select id="es-id-wiz-max-sign-level-1"><option value="simple">Simple</option><option value="advanced">Advanced</option></select>
                </div>
                <div id="es-id-wiz-seal-options" style="display: none">Seal</div>
                """, "");
        assertThat(page.locator("#es-id-wiz-seal-options")).isVisible();
        assertThat(page.locator("#es-id-wiz-min-sign-level-1")).hasValue("simple");
        assertThat(page.locator("#es-id-wiz-min-sign-level-1 option[value=advanced]")).isDisabled();
        page.selectOption("#es-id-wiz-sign-type-1", "pdfSignature");
        page.evaluate("window.toggleSignLevel()");
        assertThat(page.locator("#es-id-wiz-seal-options")).isHidden();
        assertThat(page.locator("#es-id-wiz-min-sign-level-1 option[value=advanced]")).isEnabled();
        page.selectOption("#es-id-wiz-sign-type-1", "hiddenVisa");
        page.evaluate("window.toggleSignLevel()");
        assertThat(page.locator("#es-id-wiz-sign-levels")).isHidden();
        page.evaluate("document.getElementById('es-id-wiz-seal-options').remove(); window.toggleSignLevel()");
    }

    @Test
    void nexuBootstrapInitializesOnceAfterDocumentParsing() {
        open("NexuSignatureProcessBootstrap", "<div id='es-test-nexu'></div>", "");
        assertEquals(1, page.evaluate("window.nexuInitializations"));
        assertEquals(true, page.evaluate("window.nexuContainerPresent"));
    }

    @ParameterizedTest
    @CsvSource({"code,true", "empty,true", "error,true", "code,false", "empty,false", "error,false"})
    void otpKeepsRequestContractAndRestoresTheExpectedControls(String outcome, boolean withPhone) {
        AtomicReference<String> payload = new AtomicReference<>();
        page.route("**/otp-access/phone", route -> {
            assertEquals("POST", route.request().method());
            assertEquals("token", route.request().headers().get("x-csrf-token"));
            payload.set(route.request().postData());
            int status = 200;
            String body = "{\"message\":\"Code sent\",\"prefix\":\"042\"}";
            if (outcome.equals("error")) {
                status = 500;
                body = "Unavailable";
            } else if (outcome.equals("empty")) {
                body = "";
            }
            route.fulfill(new Route.FulfillOptions().setStatus(status).setContentType("application/json").setBody(body));
        });
        String phone = "";
        if (withPhone) {
            phone = "<input id=\"es-id-otp-phone\" value=\"0612345678\">";
        }
        open("OtpSigninBootstrap", "<form id=\"es-id-otp-phone-form\">" + phone + """
                    <input name="urlId" value="request-id"><input name="_csrf" value="token">
                    <button id="es-id-otp-send-code">Send</button>
                </form>
                <span id="es-id-otp-prefix" class="invisible">000 -</span><span id="es-id-otp-prefix-help"></span>
                <input id="es-id-otp-password" disabled><button id="es-id-otp-confirm" disabled>Confirm</button>
                """, """
                window.intlTelInput = () => ({getNumber: () => '+33612345678'});
                window.esupDialog = {alert: options => {window.otpAlert = options;}};
                """);
        page.locator("#es-id-otp-send-code").click();
        page.waitForCondition(() -> payload.get() != null);
        assertTrue(payload.get().contains("request-id"));
        java.util.regex.Matcher phoneValue = java.util.regex.Pattern.compile("name=\"phone\"\r\n\r\n([^\r]*)").matcher(payload.get());
        assertTrue(phoneValue.find(), payload.get());
        if (withPhone) {
            assertEquals("+33612345678", phoneValue.group(1));
        } else {
            assertEquals("", phoneValue.group(1));
            assertThat(page.locator("#es-id-otp-phone")).hasCount(0);
        }
        assertTrue(payload.get().contains("token"));
        if (withPhone) {
            assertThat(page.locator("#es-id-otp-phone")).isDisabled();
        }
        assertThat(page.locator("#es-id-otp-send-code")).isDisabled();
        page.waitForFunction("() => Boolean(window.otpAlert)");
        page.evaluate("window.otpAlert.callback()");
        if (outcome.equals("error") || outcome.equals("empty")) {
            assertEquals("error", page.evaluate("window.otpAlert.dialogType"));
            if (withPhone) {
                assertThat(page.locator("#es-id-otp-phone")).isEnabled();
            }
            assertThat(page.locator("#es-id-otp-send-code")).isEnabled();
            assertThat(page.locator("#es-id-otp-password")).isDisabled();
        } else {
            assertEquals("confirm", page.evaluate("window.otpAlert.dialogType"));
            assertThat(page.locator("#es-id-otp-prefix")).hasText("042 -");
            assertThat(page.locator("#es-id-otp-prefix")).isVisible();
            assertThat(page.locator("#es-id-otp-password")).isEnabled();
            assertThat(page.locator("#es-id-otp-confirm")).isEnabled();
            assertThat(page.locator("#es-id-otp-password")).isFocused();
        }
        assertFalse(payload.get().contains("undefined"));
    }

    @Test
    void workflowNameKeepsItsExistingNormalizationWithoutJquery() {
        openModule("modules/ui/workflows/WorkflowManualAdd", """
                <input id="es-id-description"><input id="es-id-title">
                """, "");
        page.evaluate("""
                async () => {
                    const {WorkflowManualAdd} = await import('/js/modules/ui/workflows/WorkflowManualAdd.js');
                    new WorkflowManualAdd();
                }
                """);
        page.locator("#es-id-description").fill("Contrat 2026 / Étape_A");
        assertThat(page.locator("#es-id-title")).hasValue("contrat_2026____tape_a");
        page.locator("#es-id-description").fill("");
        assertThat(page.locator("#es-id-title")).hasValue("");
    }

    @Test
    void stepMenusHandleNestedClicksAndKeepConfirmationAndLevelValidation() {
        openModule("modules/signrequests/SignRequestSteps", """
                <style>#es-test-menu {display:none}</style>
                <button class="js-step-menu-show" data-menu-target="es-test-menu"><span id="es-test-menu-trigger">Menu</span></button>
                <div id="es-test-menu">Actions</div>
                <a href="#accepted" class="js-confirm-submit" data-confirm-message="Confirm?"><span id="es-test-confirm">Confirm</span></a>
                <div class="es-step-sign-levels" data-es-step-number="1">
                    <select id="es-id-update-step-min-level-1"><option value="simple">Simple</option><option value="advanced">Advanced</option></select>
                    <select id="es-id-update-step-max-level-1"><option value="simple">Simple</option><option value="advanced">Advanced</option></select>
                </div>
                """, "window.confirm = () => false;");
        assertThat(page.locator("#es-test-menu")).isHidden();
        page.locator("#es-test-menu-trigger").click();
        assertThat(page.locator("#es-test-menu")).isVisible();
        page.locator("#es-test-confirm").click();
        assertFalse(page.url().endsWith("#accepted"));
        page.evaluate("window.confirm = () => true");
        page.locator("#es-test-confirm").click();
        assertTrue(page.url().endsWith("#accepted"));
        page.selectOption("#es-id-update-step-min-level-1", "advanced");
        assertThat(page.locator("#es-id-update-step-max-level-1")).hasValue("advanced");
        assertThat(page.locator("#es-id-update-step-max-level-1 option[value=simple]")).isDisabled();
    }

    @Test
    void automaticStepRequiresConfirmationAndRestoresRecipientsWhenCancelled() {
        openModule("modules/signrequests/SideSignAddStep", """
                <div id="es-id-add-step"></div><input id="es-id-step-number" value="-1">
                <span id="es-id-add-step-position-label"></span><input id="es-id-auto-sign" type="checkbox">
                <div id="es-id-recipients-div"><select id="es-id-side-recipients-emails"><option value="user">User</option></select></div>
                <div id="es-id-all-sign-to-complete-div">All</div><div id="es-id-sign-type-div">Type</div>
                """, "window.esupMessage = key => key; window.esupDialog = {confirm: options => {window.stepConfirmation = options;}};");
        assertThat(page.locator("#es-id-side-recipients-emails")).hasJSProperty("required", true);
        page.locator("#es-id-auto-sign").check();
        page.evaluate("window.stepConfirmation.callback(false)");
        assertThat(page.locator("#es-id-auto-sign")).not().isChecked();
        assertThat(page.locator("#es-id-recipients-div")).not().hasClass("d-none");
        assertThat(page.locator("#es-id-side-recipients-emails")).hasJSProperty("required", true);
        page.locator("#es-id-auto-sign").check();
        page.evaluate("window.stepConfirmation.callback(true)");
        for (String id : List.of("es-id-recipients-div", "es-id-all-sign-to-complete-div", "es-id-sign-type-div")) {
            assertThat(page.locator("#" + id)).hasClass("d-none");
        }
        assertThat(page.locator("#es-id-side-recipients-emails")).hasJSProperty("required", false);
        page.locator("#es-id-auto-sign").uncheck();
        assertThat(page.locator("#es-id-side-recipients-emails")).hasJSProperty("required", true);
        assertThat(page.locator("#es-id-side-recipients-emails")).hasValue("user");
        page.evaluate("""
                () => document.getElementById('es-id-add-step').dispatchEvent(new CustomEvent('show.bs.modal'))
                """);
        assertThat(page.locator("#es-id-step-number")).hasValue("-1");
    }

    @Test
    void signatureCropRotatesAndClearsUsingRealCroppieWithoutJquery() {
        openModule("modules/ui/users/UserSignatureCrop", """
                <link rel="stylesheet" href="/croppie.css"><script src="/croppie.js"></script>
                <div id="es-id-crop-div"><div id="es-id-vanilla-crop"></div></div>
                <div id="es-id-sign-pad" style="height:60px">Draw</div><label id="es-id-sign-pad-label">Draw</label>
                <button id="es-id-crop-zoomin">+</button><button id="es-id-crop-zoomout">-</button>
                <input id="es-id-vanilla-upload" type="file"><button class="vanilla-rotate" data-deg="90">Rotate</button>
                <button id="es-id-erase">Clear</button><input id="es-id-sign-image-base64">
                """, "");
        page.evaluate("""
                async () => {
                    const {UserSignatureCrop} = await import('/js/modules/ui/users/UserSignatureCrop.js');
                    window.crop = new UserSignatureCrop();
                    window.cropChanges = 0;
                    document.getElementById('es-id-sign-image-base64').addEventListener('change', () => window.cropChanges++);
                    const canvas = document.createElement('canvas');
                    canvas.width = 800;
                    canvas.height = 400;
                    const context = canvas.getContext('2d');
                    context.fillStyle = 'blue';
                    context.fillRect(0, 0, 800, 400);
                    crop.loadImage(canvas.toDataURL());
                }
                """);
        page.waitForFunction("() => document.getElementById('es-id-sign-image-base64').value.startsWith('data:image/png')");
        page.locator(".vanilla-rotate").click();
        assertEquals(8, page.evaluate("crop.vanillaCroppie.get().orientation"));
        page.evaluate("document.querySelector('.vanilla-rotate').dataset.deg = '-90'");
        page.locator(".vanilla-rotate").click();
        assertEquals(1, page.evaluate("crop.vanillaCroppie.get().orientation"));
        page.locator("#es-id-crop-zoomin").click();
        page.locator("#es-id-crop-zoomout").click();
        assertEquals(1, page.evaluate("crop.zoomLevel"));
        page.locator("#es-id-erase").click();
        assertThat(page.locator("#es-id-sign-image-base64")).hasValue("");
        assertThat(page.locator("#es-id-crop-div")).isHidden();
        assertThat(page.locator("#es-id-sign-pad")).isVisible();
        assertThat(page.locator("#es-id-sign-pad-label")).isVisible();
        assertEquals(false, page.evaluate("document.getElementById('es-id-vanilla-crop').classList.contains('good')"));
        assertTrue(((Number) page.evaluate("window.cropChanges")).intValue() >= 2);
    }

    @Test
    void attachmentPreviewOpensAndClosesWithNativeBootstrapWithoutJquery() {
        openModule("modules/signrequests/SignRequestAttachment", """
                <link rel="stylesheet" href="/bootstrap.css"><script src="/bootstrap.js"></script>
                <button id="es-test-preview-trigger" class="js-open-attachment-preview" data-attachment-id="12" data-file-name="document.txt">Preview</button>
                <div id="es-id-esup-attachment-preview-modal" class="modal fade js-attachment-preview-modal" tabindex="-1">
                    <div class="modal-dialog"><div class="modal-content">
                        <span class="es-js-esup-filepond-preview-title"></span>
                        <div class="js-esup-filepond-preview-body"></div>
                        <a class="js-esup-filepond-preview-download">Download</a>
                        <button data-bs-dismiss="modal">Close</button>
                    </div></div>
                </div>
                <template id="es-id-file-preview-fallback-template"><a target="_blank">Open file</a></template>
                """, "");
        page.locator("#es-test-preview-trigger").click();
        assertThat(page.locator("#es-id-esup-attachment-preview-modal")).isVisible();
        assertThat(page.locator(".es-js-esup-filepond-preview-title")).hasText("document.txt");
        assertThat(page.locator(".js-esup-filepond-preview-download")).hasAttribute("href", "/user/signrequests/get-attachment/0/12");
        assertThat(page.locator(".js-esup-filepond-preview-body a")).hasAttribute("href", "/user/signrequests/get-attachment-inline/0/12");
        page.keyboard().press("Escape");
        assertThat(page.locator("#es-id-esup-attachment-preview-modal")).isVisible();
        page.locator("[data-bs-dismiss=modal]").click();
        assertThat(page.locator("#es-id-esup-attachment-preview-modal")).isHidden();
        assertThat(page.locator(".modal-backdrop")).hasCount(0);
    }

    private void open(String module, String content, String setup) {
        openModule("modules/bootstrap/" + module, content, setup);
    }

    private void openModule(String module, String content, String setup) {
        page.route("http://signature.test/**", route -> {
            String path = route.request().url().split("\\?")[0].replace("http://signature.test", "");
            String script;
            if (path.equals("/")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("<html><body>" + content
                        + "<script>" + setup + "</script><script type='module' src='/js/" + module
                        + ".js'></script></body></html>"));
                return;
            } else if (path.endsWith("/HomeUi.js")) {
                script = "export class HomeUi {}";
            } else if (path.endsWith("/Home2Help.js")) {
                script = "export class Home2Help {}";
            } else if (path.endsWith("/NexuProcessUi.js")) {
                script = "export class NexuProcessUi { static initWithin(root) {window.nexuInitializations = (window.nexuInitializations || 0) + 1; window.nexuContainerPresent = Boolean(root.getElementById('es-test-nexu'));} }";
            } else if (path.endsWith("/SelectUser.js")) {
                script = "export default class SelectUser {}";
            } else if (path.equals("/bootstrap.js")) {
                script = resource("static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js");
            } else if (path.equals("/bootstrap.css")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/css").setBody(
                        resource("static/vendor/bootstrap/dist/css/bootstrap.min.css")));
                return;
            } else if (path.startsWith("/vendor/pdfjs-dist/")) {
                script = resource("static/vendor/pdfjs-dist/" + path.substring("/vendor/pdfjs-dist/".length()));
            } else if (path.equals("/croppie.js")) {
                script = resource("static/vendor/croppie/croppie.js");
            } else if (path.equals("/croppie.css")) {
                route.fulfill(new Route.FulfillOptions().setContentType("text/css").setBody(
                        resource("static/vendor/croppie/croppie.css")));
                return;
            } else if (path.equals("/otp-access/phone")) {
                route.fallback();
                return;
            } else {
                script = resource("static" + path);
            }
            route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody(script));
        });
        page.navigate("http://signature.test/");
    }

    private String resource(String path) {
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalArgumentException(path);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
