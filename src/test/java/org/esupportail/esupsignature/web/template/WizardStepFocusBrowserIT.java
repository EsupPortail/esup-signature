package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

class WizardStepFocusBrowserIT {
    @ParameterizedTest
    @ValueSource(ints = {320, 1440})
    void nextPreviousAndValidationMoveFocusIntoViewWithoutChangingBootstrapFocusTrap(int width) throws Exception {
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(width, 600));
            page.route("http://wizard.test/**", route -> route.fulfill(new Route.FulfillOptions()
                    .setContentType("text/html").setBody("""
                            <div class="modal-header"><h2 id="es-test-next-heading" class="modal-title">Nouvelle étape</h2></div>
                            <div class="modal-body"><input id="es-test-next-input"><div style="height:1200px"></div></div>
                            <div class="modal-footer"><button id="es-test-finish">Fin</button></div>
                            """)));
            page.navigate("http://wizard.test/");
            page.setContent("""
                    <button id="es-test-outside">Outside</button>
                    <div id="es-test-modal" class="modal fade" tabindex="-1">
                    <div class="modal-dialog modal-dialog-centered modal-dialog-scrollable"><div class="modal-content" id="es-test-root">
                    <div class="modal-header"><h2 class="modal-title">Assistant</h2></div>
                    <div class="modal-body"><div style="height:240px">Début du contenu</div><div id="es-id-wiz-fast-sign-progress" class="es-wizard-progress"><div id="es-id-fast-sign-progress-1" class="active"></div><div id="es-id-fast-sign-progress-2"></div><div id="es-id-fast-sign-progress-3"></div></div>
                    <form id="es-id-update-fast-sign">
                    <div id="es-id-fast-sign-step-1" role="group" aria-label="Première étape">
                    <input id="es-test-title" required><div style="height:1200px"></div></div>
                    <div id="es-id-fast-sign-step-2" role="group" aria-label="Deuxième étape" class="d-none">
                    <input id="es-test-second"><div style="height:1200px"></div></div></form></div>
                    <div class="modal-footer"><button id="es-id-fast-sign-previous">Précédent</button>
                    <button id="es-id-fast-sign-next">Suivant</button><button id="es-id-send-draft-button">Brouillon</button>
                    <button id="es-id-send-pending-button">Envoyer</button></div></div></div></div>
                    """);
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource(
                    "static/vendor/bootstrap/dist/css/bootstrap.min.css")));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource(
                    "static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js")));
            String wizard = resource("static/js/modules/ui/WizUi.js").replaceAll("(?m)^import .*\\R", "")
                    .replace("export class", "class");
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(wizard + """
                    window.ui = Object.create(WizUi.prototype);
                    ui.div = document.querySelector('#es-test-root'); ui.modal = document.querySelector('#es-test-modal');
                    ui.fileInput = {adapter: {command: () => 1, setControlsDisabled: () => {}}};
                    ui.recipientsEmailsSelect = {slimSelect:{getSelected: () => ['signer@example.org']}};
                    ui.initFastSignSteps();
                    bootstrap.Modal.getOrCreateInstance(document.getElementById('es-test-modal')).show();
                    """));
            assertThat(page.locator("#es-test-modal")).isFocused();
            page.locator("#es-id-fast-sign-next").click();
            assertThat(page.locator("#es-test-title")).isFocused();
            assertThat(page.locator("#es-test-title")).isInViewport();
            page.locator("#es-test-title").fill("Titre");
            page.locator("#es-id-fast-sign-next").click();
            assertThat(page.locator("#es-id-fast-sign-step-2")).isFocused();
            assertThat(page.locator("#es-id-fast-sign-progress-2")).hasAttribute("aria-current", "step");
            page.evaluate("ui.disableButtons()");
            assertThat(page.locator("#es-id-fast-sign-progress-3")).hasAttribute("aria-current", "step");
            page.evaluate("ui.enableButtons()");
            assertThat(page.locator("#es-id-fast-sign-progress-2")).hasAttribute("aria-current", "step");
            assertEquals(true, page.locator(".modal-body").evaluate("body => body.scrollTop === 0"));
            page.locator("#es-id-fast-sign-previous").click();
            assertThat(page.locator("#es-id-fast-sign-step-1")).isFocused();
            assertEquals(true, page.locator(".modal-body").evaluate("body => body.scrollTop === 0"));
            page.evaluate("""
                    () => {
                        const heading = document.querySelector('.modal-title');
                        ui.requestModalFocus({stepStart:true});
                    }
                    """);
            assertThat(page.locator(".modal-title")).isFocused();
            page.evaluate("""
                    () => {
                        document.getElementById('es-test-title').setAttribute('aria-invalid', 'true');
                        ui.requestModalFocus({stepStart:true});
                    }
                    """);
            assertThat(page.locator("#es-test-title")).isFocused();
            page.locator("#es-test-outside").evaluate("element => element.focus()");
            assertEquals(true, page.locator("#es-test-modal").evaluate("modal => modal.contains(document.activeElement)"));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource(
                    "static/vendor/htmx.org/dist/htmx.js")));
            page.evaluate("""
                    () => {
                        const root = document.getElementById('es-test-root');
                        root.esWizard = ui;
                        ui.workflowSignNextStepDisplay = () => {};
                        const next = document.getElementById('es-id-fast-sign-next');
                        next.classList.remove('d-none');
                        next.setAttribute('hx-get', '/next');
                        next.setAttribute('hx-target', '#es-test-root');
                        next.setAttribute('hx-swap', "innerHTML scroll:top scrollTarget:'find .modal-body'");
                        htmx.process(next);
                        document.querySelector('.modal-body').scrollTop = 1000;
                    }
                    """);
            page.locator("#es-id-fast-sign-next").click();
            assertThat(page.locator("#es-test-next-heading")).isFocused();
            assertEquals(true, page.locator(".modal-body").evaluate("body => body.scrollTop === 0"));
            assertThat(page.locator("#es-test-next-input")).isInViewport();
        }
    }

    private String resource(String path) throws Exception {
        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(path)) {
            if (inputStream == null) throw new IllegalStateException(path);
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
