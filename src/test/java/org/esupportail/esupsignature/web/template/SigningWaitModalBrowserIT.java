package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.render;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SigningWaitModalBrowserIT {

    @ParameterizedTest
    @CsvSource({
            "user/signrequests/includes/modals/show-modals, false",
            "user/signbooks/list, true"
    })
    void progressAndErrorsFitMobile(String template, boolean bulk) throws Exception {
        String modalMarkup = render(template, "#es-id-wait").selectFirst("#es-id-wait").outerHtml();
        String errorTemplate = render("fragments/signatures/flow-templates", "#es-id-sign-error-template")
                .selectFirst("template").outerHtml();
        String breakTemplate = render("fragments/widgets/common", "#es-id-break-template")
                .selectFirst("template").outerHtml();
        String controller = "ui/signrequests/SignatureFlowController.js";
        if (bulk) {
            controller = "ui/signbooks/ListSignBooksUi.js";
        }
        String fixture = resource("static/js/modules/utils/DomGeometry.js").replace("export function", "function")
                + resource("static/js/modules/utils/DomTemplates.js").replace("export function", "function")
                + resource("static/js/modules/" + controller)
                        .replaceAll("(?m)^import .*\\R", "").replace("export class", "class")
                + """
                window.cspViolations = [];
                document.addEventListener('securitypolicyviolation',
                    event => window.cspViolations.push(event.effectiveDirective));
                window.fetch = () => new Promise(resolve => {
                    window.failSigning = () => resolve({ok: false, status: 500, text: async () => 'Erreur de test'});
                });
                """;
        if (bulk) {
            fixture += """
                    window.esupMessage = () => document.getElementById('es-id-signbooks-reports-link').dataset.errorMessage;
                    window.esupDialog = {alert: ({message}) => { window.signingAlert = message.textContent; }};
                    const ui = Object.create(ListSignBooksUi.prototype);
                    Object.assign(ui, {mode: 'user', csrf: {parameterName: '_csrf', token: 'test'},
                        ensureSealCertificateSelection() {}, certTypeInputs: []});
                    window.beginSigning = () => ui.massSign(['42']);
                    window.updateSigning = (type, text) => ui.updateWaitModal({detail: {type, text}});
                    """;
        } else {
            fixture += """
                    const ui = Object.create(SignatureFlowController.prototype);
                    Object.assign(ui, {state: {}, signUi: {signRequestId: 42, csrf: {parameterName: '_csrf', token: 'test'}}});
                    window.beginSigning = () => {
                        bootstrap.Modal.getOrCreateInstance(document.getElementById('es-id-wait')).show();
                        return ui.sendData({});
                    };
                    """;
        }

        Map<String, String> assets = Map.of(
                "/bootstrap.js", resource("static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"),
                "/bootstrap.css", resource("static/vendor/bootstrap/dist/css/bootstrap.min.css"),
                "/overrides.css", resource("static/css/overrides.css"),
                "/fixture.js", fixture);
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(320, 700));
            List<String> errors = new ArrayList<>();
            page.onPageError(errors::add);
            page.route("http://signing.test/**", route -> {
                String path = URI.create(route.request().url()).getPath();
                Route.FulfillOptions response = new Route.FulfillOptions();
                if (path.equals("/")) {
                    response.setContentType("text/html; charset=UTF-8").setHeaders(Map.of(
                            "Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:"))
                            .setBody(("""
                                    <!doctype html><html lang="fr"><head>
                                    <meta name="viewport" content="width=device-width, initial-scale=1">
                                    <link rel="stylesheet" href="/bootstrap.css">
                                    <link rel="stylesheet" href="/overrides.css">
                                    <script src="/bootstrap.js" defer></script>
                                    <script src="/fixture.js" defer></script>
                                    </head><body>
                                    <a id="es-id-signbooks-reports-link" data-error-message="Échec de la signature groupée"></a>
                                    """ + modalMarkup + errorTemplate + breakTemplate + "</body></html>"));
                } else {
                    String contentType = "text/javascript";
                    if (path.endsWith(".css")) {
                        contentType = "text/css";
                    }
                    response.setContentType(contentType).setBody(assets.get(path));
                }
                route.fulfill(response);
            });
            page.navigate("http://signing.test/");
            page.evaluate("""
                    () => {
                        const shown = new Promise(resolve => document.getElementById('es-id-wait').addEventListener('shown.bs.modal', resolve, {once: true}));
                        window.signing = beginSigning();
                        return shown.then(() => {});
                    }
                    """);
            Locator dialog = page.locator("#es-id-wait");
            assertThat(dialog).isVisible();
            assertThat(dialog).hasAccessibleName("Signature du document");
            assertThat(dialog.locator(".modal-header")).hasCount(0);
            assertThat(dialog.locator(".es-dialog-heading .fi-rr-hourglass-end")).hasCount(1);
            assertThat(dialog.locator("#es-id-sign-spinner")).isVisible();
            assertThat(dialog.locator("#es-id-sign-error")).isHidden();
            assertEquals(true, dialog.locator(".modal-content").evaluate("""
                    element => element.getBoundingClientRect().left >= 0
                        && element.getBoundingClientRect().right <= innerWidth
                        && element.scrollWidth <= element.clientWidth
                    """));
            if (bulk) {
                page.evaluate("() => updateSigning('nextError', 'Un document a échoué')");
                assertThat(dialog.locator(".modal-body")).containsText("Un document a échoué");
                page.evaluate("() => updateSigning('end', 'Traitement terminé')");
                assertThat(dialog.locator("#es-id-signbooks-reload")).isVisible();
                assertThat(dialog.locator("#es-id-signbooks-reports")).isVisible();
                RgaaLotOneTestSupport.assertDialogLayout(dialog, true);
            }
            page.evaluate("async () => { failSigning(); await window.signing; }");
            if (bulk) {
                assertThat(dialog).isHidden();
                assertEquals("Échec de la signature groupée", page.evaluate("window.signingAlert"));
            } else {
                assertThat(dialog.locator("#es-id-sign-spinner")).isHidden();
                assertThat(dialog.locator("#es-id-sign-error")).containsText("Erreur de test");
                dialog.locator("#es-id-close-modal").click();
                assertThat(dialog).isHidden();
            }
            assertEquals(List.of(), errors);
            assertEquals(true, page.evaluate("() => window.jQuery === undefined && window.$ === undefined"));
            if (!bulk) {
                assertEquals("undefined", page.evaluate("typeof window.jQuery"));
                assertEquals("undefined", page.evaluate("typeof window.$"));
            }
            assertEquals(List.of(), page.evaluate("window.cspViolations"));
        }
    }

    private String resource(String path) throws Exception {
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(path)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
