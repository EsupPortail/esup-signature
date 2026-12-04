package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ModalUiBrowserIT {

    @Test
    void dialogsPreserveValidationKeyboardAndFocusWithoutJquery() throws Exception {
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            List<String> errors = new ArrayList<>();
            page.onPageError(errors::add);
            page.setContent("<button id='es-test-trigger'>Open</button>");
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource(
                    "static/vendor/bootstrap/dist/css/bootstrap.min.css")));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource(
                    "static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js")));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent("window.esupMessage = key => key;"));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource("static/js/modules/ui/ModalUi.js")));
            assertEquals("undefined", page.evaluate("typeof window.jQuery"));
            assertEquals("undefined", page.evaluate("typeof window.$"));
            page.locator("#es-test-trigger").focus();
            page.evaluate("""
                    () => {
                        window.result = 'pending';
                        esupDialog.confirm({message: 'Confirm', callback: value => {window.result = value;}});
                    }
                    """);
            assertThat(page.locator(".bootbox-accept")).isFocused();
            page.keyboard().press("Escape");
            assertThat(page.locator(".bootbox")).hasCount(0);
            assertEquals(false, page.evaluate("window.result"));
            assertThat(page.locator("#es-test-trigger")).isFocused();
            page.evaluate("""
                    () => esupDialog.prompt({title: 'Password', inputType: 'password', callback: value => {
                        if (value === '') {
                            return false;
                        }
                        window.result = value;
                    }})
                    """);
            assertThat(page.locator("input[type=password]")).isFocused();
            page.keyboard().press("Enter");
            assertThat(page.locator(".bootbox")).isVisible();
            page.locator("input[type=password]").fill("secret");
            page.keyboard().press("Enter");
            assertThat(page.locator(".bootbox")).hasCount(0);
            assertEquals("secret", page.evaluate("window.result"));
            // Closing during the opening transition must still run hidden listeners.
            page.evaluate("""
                    () => {
                        const dialog = esupDialog.alert({message: 'Alert'});
                        dialog.addEventListener('hidden.bs.modal', () => {window.hidden = true;});
                        dialog.dismiss();
                    }
                    """);
            page.waitForFunction("() => window.hidden === true");
            assertThat(page.locator(".modal-backdrop")).hasCount(0);
            assertEquals(List.of(), errors);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 1440})
    void messageAndActionDialogsHaveDistinctResponsiveLayouts(int width) throws Exception {
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(width, 900));
            page.setContent("<html lang='fr'><body></body></html>");
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource(
                    "static/vendor/bootstrap/dist/css/bootstrap.min.css")));
            for (String stylesheet : List.of("style.css", "overrides.css")) {
                page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/" + stylesheet)));
            }
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource(
                    "static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js")));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent("window.esupMessage = key => key;"));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource("static/js/modules/ui/ModalUi.js")));
            for (String kind : List.of("alert", "confirm", "prompt", "dialog")) {
                page.evaluate("""
                        kind => {
                            const options = {title: 'Un titre suffisamment long pour vérifier le retour à la ligne sur mobile',
                            message: 'Contenu du message', callback: () => {}};
                            if (kind === 'dialog') options.dialogType = 'confirm';
                            esupDialog[kind](options);
                        }
                        """, kind);
                assertThat(page.locator(".bootbox")).isVisible();
                boolean message = true;
                if (kind.equals("prompt") || kind.equals("dialog")) {
                    message = false;
                }
                RgaaLotOneTestSupport.assertDialogLayout(page.locator(".bootbox"), message);
                page.locator(".bootbox-close-button").click();
                assertThat(page.locator(".bootbox")).hasCount(0);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"320, 360", "1440, 900"})
    void longContentScrollsInsideBothDialogTypesWithoutHidingTheActions(int width, int height) throws Exception {
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(width, height));
            page.setContent("<html lang='fr'><body></body></html>");
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource(
                    "static/vendor/bootstrap/dist/css/bootstrap.min.css")));
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource("static/css/overrides.css")));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource(
                    "static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js")));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent("window.esupMessage = key => key;"));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(resource("static/js/modules/ui/ModalUi.js")));
            for (String kind : List.of("alert", "prompt")) {
                page.evaluate("""
                        kind => { esupDialog[kind]({title: 'Titre', message: '<p>Contenu très long</p>'.repeat(100)}); }
                        """, kind);
                RgaaLotOneTestSupport.assertDialogLayout(page.locator(".bootbox"), kind.equals("alert"));
                assertEquals(true, page.locator(".modal-body").evaluate("body => body.scrollHeight > body.clientHeight"));
                assertThat(page.locator(".bootbox-accept")).isInViewport();
                page.locator(".bootbox-accept").click();
                assertThat(page.locator(".bootbox")).hasCount(0);
            }
        }
    }

    private String resource(String path) throws Exception {
        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream(path)) {
            if (inputStream == null) {
                throw new IllegalStateException(path);
            }
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
