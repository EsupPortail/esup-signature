package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.thymeleaf.context.Context;

import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.render;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;

class EmptyTrashBrowserIT {

    @ParameterizedTest
    @CsvSource({"320, es-id-empty-trash-mobile", "1440, es-id-trash-launch-button"})
    void emptyTrashRequiresModalConfirmation(int width, String triggerId) throws Exception {
        Context context = new Context(Locale.FRENCH, Map.of("statusFilter", "deleted"));
        String forms = render("user/signbooks/list", context, ".es-empty-trash-form").body().html();
        Map<String, String> assets = Map.of(
                "/bootstrap.js", resource("static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"),
                "/bootstrap.css", resource("static/vendor/bootstrap/dist/css/bootstrap.min.css"),
                "/modal-ui.js", resource("static/js/modules/ui/ModalUi.js"),
                "/js/modules/bootstrap/SignBooksListBootstrap.js", resource("static/js/modules/bootstrap/SignBooksListBootstrap.js"),
                "/js/modules/ui/signbooks/ListSignBooksUi.js", "export class ListSignBooksUi {}",
                "/messages.js", """
                        window.esupMessage = key => ({
                            'common.action.cancel': 'Annuler',
                            'common.action.close': 'Fermer',
                            'common.action.confirm': 'Confirmer',
                            'common.action.delete': 'Supprimer'
                        })[key];
                        """);
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(width, 700));
            List<String> errors = new ArrayList<>();
            List<String> submissions = new ArrayList<>();
            page.onPageError(errors::add);
            page.route("http://trash.test/**", route -> {
                String path = URI.create(route.request().url()).getPath();
                Route.FulfillOptions response = new Route.FulfillOptions();
                if (path.equals("/")) {
                    response.setContentType("text/html; charset=UTF-8").setHeaders(Map.of(
                            "Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self'; "
                                    + "img-src 'self' data:; form-action 'self'"))
                            .setBody("""
                                    <!doctype html><html lang="fr"><head>
                                    <meta name="viewport" content="width=device-width, initial-scale=1">
                                    <link rel="stylesheet" href="/bootstrap.css">
                                    <script src="/bootstrap.js" defer></script>
                                    <script src="/messages.js" defer></script>
                                    <script src="/modal-ui.js" defer></script>
                                    <script type="module" src="/js/modules/bootstrap/SignBooksListBootstrap.js"></script>
                                    </head><body>
                                    """ + forms + "</body></html>");
                } else if (path.equals("/user/signbooks/empty-trash")) {
                    submissions.add(route.request().method() + " " + route.request().postData());
                    response.setStatus(204);
                } else {
                    String contentType = "text/javascript";
                    if (path.endsWith(".css")) {
                        contentType = "text/css";
                    }
                    response.setContentType(contentType).setBody(assets.get(path));
                }
                route.fulfill(response);
            });

            page.navigate("http://trash.test/");
            assertEquals("undefined", page.evaluate("typeof window.$"));
            assertEquals("undefined", page.evaluate("typeof window.jQuery"));
            Locator trigger = page.locator("#" + triggerId);
            trigger.click();
            Locator dialog = page.locator(".bootbox");
            assertThat(dialog).hasAccessibleName(translatedMessage("signButtons.emptyTrash"));
            assertThat(dialog).containsText("Voulez-vous vraiment vider la corbeille ?");
            dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(translatedMessage("common.action.cancel"))).click();
            assertThat(dialog).hasCount(0);
            assertTrue(submissions.isEmpty());

            trigger.click();
            page.waitForResponse("**/user/signbooks/empty-trash", () -> {
                Locator confirm = dialog.locator(".bootbox-accept.btn-danger");
                assertThat(confirm).hasText(translatedMessage("signButtons.emptyTrash"));
                confirm.click();
            });
            assertEquals(List.of("POST _method=delete"), submissions);
            assertEquals(List.of(), errors);
        }
    }

    private String resource(String path) throws Exception {
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(path)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
