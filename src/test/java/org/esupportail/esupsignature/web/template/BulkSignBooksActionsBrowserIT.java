package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.render;
import static org.junit.jupiter.api.Assertions.assertEquals;

class BulkSignBooksActionsBrowserIT {

    @ParameterizedTest
    @CsvSource({"delete, server", "restore, server", "delete, network", "restore, network",
            "delete, success", "restore, success"})
    void bulkActionsReloadOnSuccessAndShowADismissibleErrorOnFailure(String action, String outcome) throws Exception {
        String templates = render("fragments/signbooks/client-templates", "#es-id-signbook-delete-confirm-template",
                "#es-id-signbook-delete-progress-template", "#es-id-signbook-restore-progress-template").select("template").outerHtml();
        ResourceBundle bundle = ResourceBundle.getBundle("i18n/messages", Locale.FRENCH,
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_DEFAULT));
        Map<String, String> messages = new LinkedHashMap<>();
        for (String key : List.of("common.action.close", "common.action.cancel", "common.action.confirm",
                "common.action.delete", "dialog.title.error", "dialog.action.restore", "dialog.message.restoreSelection",
                "dialog.message.deleteMultipleFailed", "dialog.message.restoreMultipleFailed")) {
            messages.put(key, bundle.getString(key));
        }
        String scripts = resource("static/js/modules/utils/DomGeometry.js").replace("export function", "function")
                + resource("static/js/modules/utils/DomTemplates.js").replace("export function", "function")
                + resource("static/js/modules/ui/signbooks/ListSignBooksUi.js")
                .replaceAll("(?m)^import .*\\R", "").replace("export class", "class");
        Map<String, String> assets = Map.of(
                "/bootstrap.js", resource("static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"),
                "/bootstrap.css", resource("static/vendor/bootstrap/dist/css/bootstrap.min.css"),
                "/modal.js", resource("static/js/modules/ui/ModalUi.js"),
                "/fixture.js", "window.esupMessages = " + new JsonMapper().writeValueAsString(messages) + ";\n"
                        + "window.esupMessage = key => window.esupMessages[key] || key;\n" + scripts + """
                        const ui = Object.create(ListSignBooksUi.prototype);
                        ui.mode = 'user';
                        ui.csrf = {parameterName: '_csrf', token: 'test-token'};
                        document.getElementById('es-test-delete').onclick = () => ui.deleteMultiple();
                        document.getElementById('es-test-restore').onclick = () => ui.restoreMultiple();
                        """);
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(320, 800));
            List<String> errors = new ArrayList<>();
            List<String> requests = new ArrayList<>();
            page.onPageError(errors::add);
            page.route("http://bulk.test/**", route -> {
                String path = URI.create(route.request().url()).getPath();
                if (path.equals("/user/signbooks/" + action + "-multiple")) {
                    requests.add(path);
                    assertEquals("POST", route.request().method());
                    assertEquals("[\"42\"]", route.request().postData());
                    assertEquals("_csrf=test-token", URI.create(route.request().url()).getQuery());
                    if (outcome.equals("network")) {
                        route.abort();
                    } else {
                        int status = 500;
                        if (outcome.equals("success")) {
                            status = 204;
                        }
                        route.fulfill(new Route.FulfillOptions().setStatus(status));
                    }
                } else if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html; charset=utf-8").setBody("""
                            <!doctype html><html lang="fr"><head>
                            <meta name="viewport" content="width=device-width, initial-scale=1">
                            <link rel="stylesheet" href="/bootstrap.css"><script src="/bootstrap.js" defer></script>
                            <script src="/modal.js" defer></script><script src="/fixture.js" defer></script>
                            </head><body><input id="es-test-selection" type="checkbox" name="ids[]"
                            data-es-signbook-id="42" data-es-signrequest-deleted="true" checked>
                            <button id="es-test-delete">Delete</button><button id="es-test-restore">Restore</button>
                            """ + templates + "</body></html>"));
                } else {
                    String contentType = "text/javascript";
                    if (path.endsWith(".css")) {
                        contentType = "text/css";
                    }
                    route.fulfill(new Route.FulfillOptions().setContentType(contentType).setBody(assets.get(path)));
                }
            });
            page.navigate("http://bulk.test/");
            page.locator("#es-test-" + action).click();
            Locator dialog = page.locator(".bootbox");
            if (outcome.equals("success")) {
                page.waitForNavigation(() -> page.locator(".bootbox-accept").click());
                assertThat(dialog).hasCount(0);
            } else {
                page.locator(".bootbox-accept").click();
                assertThat(page.locator(".bootbox-confirm")).hasCount(0);
                assertThat(page.locator(".bootbox-dialog")).hasCount(0);
                assertThat(dialog).hasAccessibleName(bundle.getString("dialog.title.error"));
                String messageKey = "dialog.message.deleteMultipleFailed";
                if (action.equals("restore")) {
                    messageKey = "dialog.message.restoreMultipleFailed";
                }
                assertThat(dialog).containsText(bundle.getString(messageKey));
                assertThat(dialog.locator(".fi-rr-circle-xmark")).hasCount(1);
                assertThat(dialog.locator(".es-spinner")).hasCount(0);
                if (outcome.equals("network")) {
                    dialog.locator(".bootbox-close-button").click();
                } else {
                    dialog.locator(".bootbox-accept").click();
                }
                assertThat(dialog).hasCount(0);
                assertThat(page.locator(".modal-backdrop")).hasCount(0);
                assertEquals("http://bulk.test/", page.url());
            }
            assertEquals(List.of("/user/signbooks/" + action + "-multiple"), requests);
            assertEquals(List.of(), errors);
            assertEquals(true, page.evaluate("() => window.jQuery === undefined && window.$ === undefined"));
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
