package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.AriaRole;
import org.esupportail.esupsignature.entity.Message;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.translatedMessage;

class NewsMessagesBrowserIT {

    @ParameterizedTest
    @ValueSource(ints = {320, 1440})
    void newsUsesNativeModalsInSequenceAndOnlyTheReadButtonMarksTheMessageAsRead(int width) throws Exception {
        Message first = new Message();
        first.setId(42L);
        first.setTitle("Maintenance <planifiée>");
        first.setText("<p>Premier message</p>");
        Message second = new Message();
        second.setId(43L);
        second.setTitle("Autre message");
        second.setText("<p>Second message</p>");
        Context context = new Context(Locale.FRENCH, Map.of("messageNews", List.of(first, second),
                "versionApp", "2.0.0-SNAPSHOT"));
        String notifications = render("fragments/widgets/message", context, "message").body().html();
        String globalUi = resource("static/js/modules/ui/GlobalUi.js")
                .replaceAll("(?m)^import .*\\R", "").replace("export class", "class");
        Map<String, String> assets = Map.of(
                "/bootstrap.js", resource("static/vendor/bootstrap/dist/js/bootstrap.bundle.min.js"),
                "/bootstrap.css", resource("static/vendor/bootstrap/dist/css/bootstrap.min.css"),
                "/overrides.css", resource("static/css/overrides.css"),
                "/fixture.js", globalUi + """
                        window.esupMessage = key => key;
                        const ui = Object.create(GlobalUi.prototype);
                        document.querySelectorAll('button[id^="markAsReadButton_"]')
                            .forEach(button => ui.listenMarkAsReadButton(button));
                        """);
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(width, 800));
            List<String> errors = new ArrayList<>();
            List<String> readRequests = new ArrayList<>();
            page.onPageError(errors::add);
            page.route("http://news.test/**", route -> {
                String path = URI.create(route.request().url()).getPath();
                Route.FulfillOptions response = new Route.FulfillOptions();
                try {
                    if (path.equals("/")) {
                        response.setContentType("text/html; charset=utf-8").setBody("""
                                <!doctype html><html lang="fr"><head>
                                <meta name="viewport" content="width=device-width,initial-scale=1">
                                <meta name="_csrf_header" content="X-CSRF-TOKEN"><meta name="_csrf" content="test">
                                <link rel="stylesheet" href="/bootstrap.css"><link rel="stylesheet" href="/overrides.css">
                                <script src="/bootstrap.js" defer></script>
                                <script src="/js/modules/ui/ModalUi.js" defer></script><script src="/fixture.js" defer></script>
                                </head><body>
                                """ + notifications + "</body></html>");
                    } else if (path.startsWith("/user/users/mark-as-read/")) {
                        readRequests.add(route.request().method() + " " + path);
                        response.setStatus(204);
                    } else {
                        String body = assets.get(path);
                        if (body == null) {
                            body = resource("static" + path);
                        }
                        response.setContentType("text/javascript");
                        if (path.endsWith(".css")) {
                            response.setContentType("text/css");
                        }
                        response.setBody(body);
                    }
                    route.fulfill(response);
                } catch (Exception exception) {
                    throw new IllegalStateException(exception);
                }
            });
            page.navigate("http://news.test/");
            assertEquals("undefined", page.evaluate("typeof window.$"));
            assertEquals("undefined", page.evaluate("typeof window.jQuery"));
            Locator dialog = page.getByRole(AriaRole.DIALOG);
            assertThat(dialog).hasCount(1);
            assertThat(dialog).hasAccessibleName("Maintenance <planifiée>");
            assertThat(dialog.locator("p")).hasText("Premier message");
            assertThat(dialog.locator("p")).hasCSS("text-align", "left");
            assertThat(dialog.locator(".bootbox-title")).hasCSS("text-align", "center");
            RgaaLotOneTestSupport.assertDialogLayout(dialog, true, 800);
            if (width > 1000) {
                assertEquals(true, dialog.locator(".modal-content")
                        .evaluate("content => content.getBoundingClientRect().width > 448"));
            }
            assertThat(dialog.locator(".fi-rr-info")).hasCount(1);
            assertThat(dialog.locator(".modal-header")).hasCount(0);
            assertThat(dialog.locator("#markAsReadButton_42")).isFocused();
            assertThat(dialog.locator("#markAsReadButton_42")).hasText(translatedMessage("message.markAsRead"));
            assertThat(page.locator("#es-id-news-message-43")).isHidden();
            page.waitForRequest(request -> request.url().endsWith("/mark-as-read/42"),
                    () -> page.locator("#markAsReadButton_42 span").click());
            assertThat(dialog).hasAccessibleName("Autre message");
            assertThat(dialog.locator("p")).hasCSS("text-align", "left");
            assertThat(dialog).hasCount(1);
            dialog.locator("button[id$='-close']").click();
            assertThat(dialog).hasCount(0);
            assertThat(page.locator(".modal-backdrop")).hasCount(0);
            assertThat(page.locator("[data-es-news-message]")).hasCount(0);
            assertEquals(List.of("POST /user/users/mark-as-read/42"), readRequests);
            assertEquals(List.of(), errors);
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
