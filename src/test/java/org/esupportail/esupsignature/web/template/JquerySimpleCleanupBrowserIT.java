package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.Request;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.StringTemplateResolver;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class JquerySimpleCleanupBrowserIT {

    @Test
    void recipientMenuTogglesWithoutPropagatingAndClosesWithoutJquery() throws Exception {
        String source = resource("templates/admin/signrequests/cards/stepscard.html");
        List<Element> controls = Jsoup.parse(source).getElementsByAttribute("th:onclick");
        assertEquals(2, controls.size());
        String buttons = render(controls.get(0).outerHtml() + controls.get(1).outerHtml(),
                Map.of("recipient", Map.of("id", 17), "canResendLink", true));
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            List<String> errors = new ArrayList<>();
            page.onPageError(errors::add);
            Element rendered = Jsoup.parseBodyFragment(buttons).body();
            page.setContent("<div id='es-test-parent'>" + rendered.selectFirst(".btn-sm").outerHtml()
                    + "<div id='menu-17' class='modal'><div class='modal-dialog'><div class='modal-content'>"
                    + rendered.selectFirst(".btn-secondary").outerHtml() + "</div></div></div></div>");
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(resource(
                    "static/vendor/bootstrap/dist/css/bootstrap.min.css")));
            page.evaluate("""
                    () => {
                        window.parentClicks = 0;
                        document.getElementById('es-test-parent').addEventListener('click', () => window.parentClicks++);
                    }
                    """);
            assertThat(page.locator("#menu-17")).isHidden();
            page.locator(".btn-sm").click();
            assertEquals(List.of(), errors, page.locator(".btn-sm").getAttribute("onclick"));
            assertThat(page.locator("#menu-17")).isVisible();
            page.locator(".btn-sm").press("Enter");
            assertThat(page.locator("#menu-17")).isHidden();
            page.locator(".btn-sm").press("Space");
            assertThat(page.locator("#menu-17")).isVisible();
            assertEquals(0, page.evaluate("window.parentClicks"));
            page.locator(".btn-secondary").click();
            assertThat(page.locator("#menu-17")).isHidden();
            assertEquals(1, page.evaluate("window.parentClicks"));
            assertEquals(true, page.evaluate("typeof window.$ === 'undefined' && typeof window.jQuery === 'undefined'"));
            assertEquals(List.of(), errors);
        }
    }

    @ParameterizedTest
    @CsvSource({"document,false", "report,false", "attachment,false", "zip,false",
            "document,true", "report,true", "attachment,true", "zip,true"})
    void targetCheckboxPreservesPutSubmissionAndCancelableSubmitEvent(String kind, boolean cancel) throws Exception {
        Element form = Jsoup.parse(resource("templates/admin/workflows/targets.html"))
                .getElementsByAttribute("th:id").stream()
                .filter(element -> element.attr("th:id").startsWith("'toggle-send-" + kind + "-'"))
                .findFirst().orElseThrow();
        // Same Spring method override and CSRF fields as a rendered protected form.
        form.append("<input type='hidden' name='_csrf' value='token'>");
        Map<String, Object> target = new HashMap<>(Map.of("id", 17, "sendDocument", false,
                "sendReport", false, "sendAttachment", false, "sendZip", false));
        if (kind.equals("zip")) {
            target.put("sendDocument", true);
        }
        String html = render(form.outerHtml(), Map.of("target", target,
                "workflow", Map.of("id", 42), "workflowRole", "admin"));
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            List<String> errors = new ArrayList<>();
            page.onPageError(errors::add);
            String action = "/admin/workflows/toggle-send-" + kind + "/42/17";
            page.route("http://simple.test/fixture", route -> route.fulfill(new Route.FulfillOptions()
                    .setContentType("text/html").setBody(html)));
            List<String> requests = new ArrayList<>();
            page.onRequest(request -> {
                if (request.url().equals("http://simple.test" + action)) requests.add(request.url());
            });
            page.route("http://simple.test" + action, route -> route.fulfill(new Route.FulfillOptions().setStatus(204)));
            page.navigate("http://simple.test/fixture");
            page.evaluate("""
                    cancel => {
                        window.submissions = 0;
                        document.querySelector('form').addEventListener('submit', event => {
                            window.submissions++;
                            if (cancel) event.preventDefault();
                        });
                    }
                    """, cancel);
            if (cancel) {
                page.locator("input[type=checkbox]").check();
                assertEquals(List.of(), requests);
            } else {
                Request request = page.waitForRequest("http://simple.test" + action,
                        () -> page.locator("input[type=checkbox]").check());
                assertEquals("POST", request.method());
                assertEquals("_method=put&_csrf=token", request.postData());
            }
            assertEquals(1, page.evaluate("window.submissions"));
            assertThat(page.locator("input[type=checkbox]")).isChecked();
            assertEquals(true, page.evaluate("typeof window.$ === 'undefined' && typeof window.jQuery === 'undefined'"));
            assertEquals(List.of(), errors);
        }
    }

    private String render(String template, Map<String, Object> variables) {
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(new StringTemplateResolver());
        return engine.process(template, new Context(Locale.FRENCH, variables));
    }

    private String resource(String path) throws Exception {
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
