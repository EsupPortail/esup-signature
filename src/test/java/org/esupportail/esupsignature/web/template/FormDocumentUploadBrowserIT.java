package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.FilePayload;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

class FormDocumentUploadBrowserIT {
    private static Playwright playwright;
    private static Browser browser;

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void closeBrowser() {
        browser.close();
        playwright.close();
    }

    @Test
    void uploadIsRequiredAndPreservedAfterServerFailure() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            List<Request> requests = new ArrayList<>();
            List<String> errors = new ArrayList<>();
            page.onPageError(errors::add);
            setup(page, true);
            page.route("**/user/datas/send-form/**", route -> {
                requests.add(route.request());
                route.fulfill(new Route.FulfillOptions().setStatus(400).setBody("PDF invalide"));
            });
            page.locator("#es-id-title").fill("Convention");
            page.locator("#es-id-send-form-button").click();
            assertEquals(false, page.locator("#es-id-form-document").evaluate("el => el.validity.valid"));
            assertTrue(requests.isEmpty());
            page.locator("#es-id-form-document").setInputFiles(new FilePayload("convention.pdf", "application/pdf",
                    "%PDF-document-test".getBytes(StandardCharsets.UTF_8)));
            page.locator("#es-id-send-form-button").click();
            page.waitForFunction("() => window.lastError != null");
            assertEquals(1, requests.size());
            Request request = requests.get(0);
            assertTrue(request.headers().get("content-type").startsWith("multipart/form-data; boundary="));
            String body = new String(request.postDataBuffer(), StandardCharsets.UTF_8);
            assertTrue(body.contains("%PDF-document-test"));
            assertTrue(body.contains("signer@example.org"));
            assertTrue(request.url().contains("title=Convention"));
            assertEquals("PDF invalide", page.evaluate("window.lastError"));
            assertEquals("convention.pdf", page.locator("#es-id-form-document").evaluate("el => el.files[0].name"));
            assertThat(page.locator("#es-id-send-form-button")).isEnabled();
            page.unroute("**/user/datas/send-form/**");
            page.route("**/user/datas/send-form/**", route -> route.fulfill(
                    new Route.FulfillOptions().setContentType("application/json").setBody("9")));
            page.locator("#es-id-send-form-button").click();
            page.waitForURL("**/user/signbooks/9");
            assertTrue(errors.isEmpty(), errors.toString());
        }
    }

    @Test
    void disabledOptionKeepsJsonStartupWithoutFile() throws Exception {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            setup(page, false);
            assertThat(page.locator("#es-id-form-document")).hasCount(0);
            page.route("**/user/datas/send-form/**", route -> route.fulfill(
                    new Route.FulfillOptions().setContentType("application/json").setBody("9")));
            Request request = page.waitForRequest("**/user/datas/send-form/**",
                    () -> page.locator("#es-id-send-form-button").click());
            assertEquals("application/json", request.headers().get("content-type"));
            assertTrue(request.postData().contains("signer@example.org"));
            page.waitForURL("**/user/signbooks/9");
        }
    }

    private void setup(Page page, boolean requireDocumentUpload) throws Exception {
        Document document = Jsoup.parse(Files.readString(Path.of(
                "src/main/resources/templates/user/wizard/wiz-start-form.html")));
        if (!requireDocumentUpload) {
            document.getElementById("es-id-form-document-upload").remove();
        }
        document.getElementById("es-id-send-form-button").attr("data-es-form-id", "7").text("Envoyer");
        page.route("http://signature.test/**", route -> {
            String path = URI.create(route.request().url()).getPath();
            try {
                if (path.equals("/") || path.startsWith("/user/signbooks/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(document.outerHtml()));
                } else {
                    String resource = "static" + path;
                    if (path.startsWith("/vendor/")) {
                        resource = PlaywrightTestSupport.vendorResource(path);
                    }
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript")
                            .setBody(new ClassPathResource(resource).getContentAsString(StandardCharsets.UTF_8)));
                }
            } catch (Exception exception) {
                throw new IllegalStateException(path, exception);
            }
        });
        page.navigate("http://signature.test/");
        assertEquals("undefined", page.evaluate("typeof window.jQuery"));
        assertEquals("undefined", page.evaluate("typeof window.$"));
        page.evaluate("""
                async () => {
                    const {WizUi} = await import('/js/modules/ui/WizUi.js');
                    const {default: NotificationCenter} = await import('/js/modules/ui/NotificationCenter.js?version=@resource.version@');
                    NotificationCenter.showSnackbar = text => { window.lastError = text; };
                    const wizard = Object.create(WizUi.prototype);
                    wizard.csrf = {parameterName: '_csrf', token: 'test-token'};
                    wizard.buildSteps = () => [{targetEmails: ['signer@example.org']}];
                    wizard.disableButtons = () => { document.getElementById('es-id-send-form-button').disabled = true; };
                    wizard.enableButtons = () => { document.getElementById('es-id-send-form-button').disabled = false; };
                    document.getElementById('es-id-send-form-button').addEventListener('click', event => wizard.sendForm(event));
                }
                """.replace("@resource.version@", PlaywrightTestSupport.resourceVersion()));
    }
}
