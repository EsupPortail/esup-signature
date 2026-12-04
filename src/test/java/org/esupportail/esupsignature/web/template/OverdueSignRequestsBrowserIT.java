package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.Test;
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

class OverdueSignRequestsBrowserIT {

    @Test
    void overdueWarningFitsMobileAndCanBeMarkedAsRead() throws Exception {
        String longTitle = "DemandeAvecUnTitreLongSansEspace".repeat(5);
        Context context = new Context(Locale.FRENCH, Map.of(
                "oldSignRequests", List.of(Map.of("id", 42, "title", longTitle), Map.of("id", 43, "title", "Autre demande")),
                "globalProperties", Map.of("nbDaysBeforeWarning", 30, "nbDaysBeforeDeleting", 15)));
        String modalMarkup = render("user/home/index", context, "#es-id-old-sign-requests")
                .selectFirst("#es-id-old-sign-requests").outerHtml();
        String fixture = resource("static/js/modules/ui/HomeUi.js")
                .replaceAll("(?m)^import .*\\R", "").replace("export class", "class") + """
                window.cspViolations = [];
                document.addEventListener('securitypolicyviolation',
                    event => window.cspViolations.push(event.effectiveDirective));
                const ui = Object.create(HomeUi.prototype);
                ui.initWarningModals();
                """;
        Map<String, String> assets = Map.of(
                "/bootstrap.js", resource("static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"),
                "/bootstrap.css", resource("static/vendor/bootstrap/dist/css/bootstrap.min.css"),
                "/overrides.css", resource("static/css/overrides.css"),
                "/fixture.js", fixture);
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(320, 700));
            List<String> errors = new ArrayList<>();
            List<String> reads = new ArrayList<>();
            page.onPageError(errors::add);
            page.route("http://overdue.test/**", route -> {
                String path = URI.create(route.request().url()).getPath();
                Route.FulfillOptions response = new Route.FulfillOptions();
                switch (path) {
                    case "/" -> response.setContentType("text/html; charset=UTF-8").setHeaders(Map.of(
                            "Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:"))
                            .setBody("""
                                    <!doctype html><html lang="fr"><head>
                                    <meta name="viewport" content="width=device-width, initial-scale=1">
                                    <meta name="_csrf" content="test-token">
                                    <meta name="_csrf_header" content="X-CSRF-TOKEN">
                                    <link rel="stylesheet" href="/bootstrap.css">
                                    <link rel="stylesheet" href="/overrides.css">
                                    <script src="/bootstrap.js" defer></script>
                                    <script src="/fixture.js" defer></script>
                                    </head><body>
                                    """ + modalMarkup + "</body></html>");
                    case "/ws-secure/ui/warnings/read" -> {
                        reads.add(route.request().method());
                        assertEquals("test-token", route.request().headers().get("x-csrf-token"));
                        response.setStatus(204);
                    }
                    case "/user/signrequests/43" -> response.setContentType("text/html").setBody("<p>Demande 43</p>");
                    default -> {
                        String contentType = "text/javascript";
                        if (path.endsWith(".css")) {
                            contentType = "text/css";
                        }
                        response.setContentType(contentType).setBody(assets.get(path));
                    }
                }
                route.fulfill(response);
            });
            page.navigate("http://overdue.test/");
            assertEquals("undefined", page.evaluate("typeof window.jQuery"));
            assertEquals("undefined", page.evaluate("typeof window.$"));
            Locator dialog = page.locator("#es-id-old-sign-requests");
            assertThat(dialog).hasAccessibleName("Demandes en retard");
            assertThat(dialog.locator(".modal-header")).hasCount(0);
            assertThat(dialog.locator(".es-dialog-heading .fi-rr-exclamation")).hasCount(1);
            assertThat(dialog.getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName(longTitle)))
                    .hasAttribute("href", "/user/signrequests/42");
            assertEquals(true, dialog.locator(".modal-body").evaluate("""
                    body => {
                        const rect = body.getBoundingClientRect();
                        return rect.width > 0 && rect.left >= 0 && rect.right <= innerWidth
                            && body.scrollWidth <= body.clientWidth;
                    }
                    """));
            assertEquals(List.of(), page.evaluate("window.cspViolations"));
            dialog.getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("Autre demande")).click();
            assertThat(page).hasURL("http://overdue.test/user/signrequests/43");
            assertEquals(List.of(), reads);

            page.navigate("http://overdue.test/");
            dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Fermer")).click();
            assertThat(dialog).isHidden();
            assertEquals(List.of(), reads);

            page.navigate("http://overdue.test/");
            page.waitForResponse("**/ws-secure/ui/warnings/read",
                    () -> dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Marquer comme lu")).click());
            assertThat(dialog).isHidden();
            assertEquals(List.of("POST"), reads);
            assertEquals(List.of(), page.evaluate("window.cspViolations"));
            assertEquals(List.of(), errors);
        }
    }

    private String resource(String path) throws Exception {
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(path)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
