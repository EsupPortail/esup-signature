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

class SessionTimeoutBrowserIT {

    @Test
    void expiredSessionStaysVisibleOverConfirmationAndContinuesToLoggedOutFromMobile() throws Exception {
        Context context = new Context(Locale.FRENCH, Map.of("maxInactiveInterval", 900));
        String modalMarkup = render("fragments/layout/footer", context, "#es-id-timeout-modal")
                .selectFirst("#es-id-timeout-modal").outerHtml();
        String fixture = resource("static/js/modules/ui/GlobalUi.js")
                .replaceAll("(?m)^import .*\\R", "").replace("export class", "class") + """
                window.esupMessage = key => key;
                window.cspViolations = [];
                document.addEventListener('securitypolicyviolation',
                    event => window.cspViolations.push(event.effectiveDirective));
                const ui = Object.create(GlobalUi.prototype);
                ui.maxInactiveInterval = 900;
                ui.sessionTimeout();
                window.expireSession = () => ui.triggerSessionTimeout(false);
                """;
        Map<String, String> assets = Map.of(
                "/bootstrap.js", resource("static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"),
                "/bootstrap.css", resource("static/vendor/bootstrap/dist/css/bootstrap.min.css"),
                "/esupDialog.js", resource("static/js/modules/ui/ModalUi.js"),
                "/overrides.css", resource("static/css/overrides.css"),
                "/fixture.js", fixture);
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(320, 700));
            List<String> errors = new ArrayList<>();
            List<String> logoutMethods = new ArrayList<>();
            page.onPageError(errors::add);
            page.route("http://timeout.test/**", route -> {
                String path = URI.create(route.request().url()).getPath();
                Route.FulfillOptions response = new Route.FulfillOptions();
                switch (path) {
                    case "/" -> response.setContentType("text/html; charset=UTF-8").setHeaders(Map.of(
                            "Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:"))
                            .setBody("""
                                    <!doctype html><html lang="fr"><head>
                                    <meta name="viewport" content="width=device-width, initial-scale=1">
                                    <link rel="stylesheet" href="/bootstrap.css">
                                    <link rel="stylesheet" href="/overrides.css">
                                    <script src="/bootstrap.js" defer></script>
                                    <script src="/esupDialog.js" defer></script>
                                    <script src="/fixture.js" defer></script>
                                    </head><body>
                                    """ + modalMarkup + "</body></html>");
                    case "/ws-secure/timeout-logout" -> {
                        logoutMethods.add(route.request().method());
                        response.setStatus(204);
                    }
                    case "/logged-out" -> response.setContentType("text/html").setBody("<p>Session terminée</p>");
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
            page.navigate("http://timeout.test/");
            assertEquals("undefined", page.evaluate("typeof window.$"));
            assertEquals("undefined", page.evaluate("typeof window.jQuery"));
            page.evaluate("() => { esupDialog.alert({message: 'Confirmation', backdrop: false}); }");
            Locator bootboxContent = page.locator(".bootbox .modal-content");
            assertThat(bootboxContent).isVisible();
            assertThat(bootboxContent).hasCSS("box-shadow", "none");
            assertThat(page.locator(".modal-backdrop")).hasCount(0);
            page.evaluate("async () => expireSession()");
            assertEquals(List.of("POST"), logoutMethods);
            Locator dialog = page.locator("#es-id-timeout-modal");
            assertThat(dialog).hasAccessibleName("Session expirée");
            assertThat(dialog).hasAccessibleDescription(java.util.regex.Pattern.compile("15 minutes"));
            assertThat(dialog.locator(".modal-header")).hasCount(0);
            assertThat(dialog.locator("#es-id-timeout-title-header .fi-rr-plug-connection")).hasCount(1);
            Locator timeoutIcon = dialog.locator("#es-id-timeout-title-header .bootbox-title-icon");
            assertThat(timeoutIcon).hasClass(java.util.regex.Pattern.compile("\\bbg-primary-subtle\\b"));
            assertThat(timeoutIcon).hasClass(java.util.regex.Pattern.compile("\\btext-primary-emphasis\\b"));
            assertEquals(true, timeoutIcon.evaluate("""
                    icon => {
                        const bounds = icon.getBoundingClientRect();
                        return bounds.width >= 64 && bounds.height >= 64
                            && Math.abs(bounds.width - bounds.height) < 1;
                    }
                    """));
            assertThat(dialog.locator(".modal-content")).hasCSS("box-shadow", "none");
            assertEquals(true, dialog.locator(".modal-content").evaluate("""
                    content => {
                        const rect = content.getBoundingClientRect();
                        return rect.width > 0 && rect.left >= 0 && rect.right <= innerWidth
                            && content.scrollWidth <= content.clientWidth;
                    }
                    """));
            assertEquals(List.of(), page.evaluate("window.cspViolations"));
            dialog.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Continuer")).click();
            assertThat(page).hasURL("http://timeout.test/logged-out");
            assertEquals(List.of(), errors);
        }
    }

    private String resource(String path) throws Exception {
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(path)) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
