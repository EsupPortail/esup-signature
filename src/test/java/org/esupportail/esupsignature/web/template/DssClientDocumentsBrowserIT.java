package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.*;
import org.esupportail.esupsignature.dssclient.dto.DssClientDocumentDto;
import org.esupportail.esupsignature.dssclient.service.DssClientSignatureService.PreparedDocuments;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.thymeleaf.context.Context;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.render;

class DssClientDocumentsBrowserIT {
    @ParameterizedTest
    @CsvSource({"localhost,false", "signature.test,false", "signature.test,true"})
    void signingKeepsMetadataVisibleAtResultWithoutAnotherConfirmation(String host, boolean metadataFails) {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            List<String> errors = new ArrayList<>();
            java.util.concurrent.atomic.AtomicInteger signRequests = new java.util.concurrent.atomic.AtomicInteger();
            page.onPageError(errors::add);
            page.route("**/*", route -> {
                String path = java.net.URI.create(route.request().url()).getPath();
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("""
                            <html><body><section id="es-test-root">
                            <input class="dss-client-device" type="radio" checked value="device">
                            <div id="es-dss-client-documents" data-error-message="Metadata unavailable"></div><a id="es-id-return2" href="/user/signrequests/1"></a>
                            </section><script type="module" src="/test-start.js"></script></body></html>
                            """));
                } else if (path.equals("/test-start.js")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody("""
                            import {NexuProcessUi} from '/js/modules/ui/signrequests/NexuProcessUi.js';
                            const ui = new NexuProcessUi(document.getElementById('es-test-root'));
                            Object.assign(ui, {
                                getConfig() {return {ids: [1,2], rootUrl: '', urlProfil: 'user'};},
                                setProcessState(state) {document.body.dataset.state = state;},
                                startDssClientProgressPolling() {}, stopDssClientProgressPolling() {},
                                completeDssClientProgress() {return Promise.resolve();}
                            });
                            ui.startDssClientSignature().then(() => {
                                window.retryAvailable = !ui.dssClientSignatureStarted;
                                window.done = true;
                            });
                            """));
                } else if (path.endsWith("/Nexu.js")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody("""
                            export const Nexu = {
                                serverUrl(root, path) {return path;}, csrfHeaders() {return {};},
                                updateProgressBar() {}, error() {window.signingError = true;}
                            };
                            """));
                } else if (path.equals("/nexu-sign/dss-client-sign")) {
                    signRequests.incrementAndGet();
                    assertThat(route.request().postData()).contains("deviceId=device", "ids=1", "ids=2")
                            .containsPattern("preparationId=[0-9a-f]{32}");
                    route.fulfill(new Route.FulfillOptions().setContentType("application/json").setBody("{\"status\":\"signed\"}"));
                } else if (path.equals("/nexu-sign/dss-client-documents")) {
                    assertThat(route.request().url()).contains("preparationId=");
                    if (metadataFails) {
                        route.fulfill(new Route.FulfillOptions().setStatus(500));
                    } else {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                                .setBody("<div id='es-dss-client-documents' data-preparation-id='"
                                        + route.request().url().split("preparationId=")[1].split("&")[0]
                                        + "'><textarea readonly>test-hash</textarea></div>"));
                    }
                } else {
                    String resource = "static" + path;
                    if (path.startsWith("/vendor/")) {
                        resource = PlaywrightTestSupport.vendorResource(path);
                    }
                    try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
                        if (input == null) {
                            route.fulfill(new Route.FulfillOptions().setStatus(404));
                        } else {
                            route.fulfill(new Route.FulfillOptions().setContentType("text/javascript")
                                    .setBody(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
                        }
                    } catch (Exception exception) {
                        throw new IllegalStateException(exception);
                    }
                }
            });
            page.navigate("http://" + host + "/");
            page.waitForFunction("() => window.done === true", null, new Page.WaitForFunctionOptions().setTimeout(5000));
            if (metadataFails) {
                assertThat(signRequests.get()).isZero();
                assertThat(page.evaluate("() => window.signingError === true")).isEqualTo(true);
                assertThat(page.evaluate("() => window.retryAvailable")).isEqualTo(true);
            } else {
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(
                        page.locator("#es-dss-client-documents textarea")).hasValue("test-hash");
                assertThat(page.locator("body").getAttribute("data-state")).isEqualTo("success");
                assertThat(page.locator("#es-id-return2").getAttribute("href")).isEqualTo("/user/signbooks");
                assertThat(page.evaluate("() => window.signingError === true")).isEqualTo(false);
                assertThat(signRequests.get()).isEqualTo(1);
            }
            assertThat(errors).isEmpty();
        }
    }

    @Test
    void preparedHashesAreEscapedSelectableAndCopyableAndPollingStops() throws Exception {
        String hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
        PreparedDocuments preparedDocuments = mock(PreparedDocuments.class);
        when(preparedDocuments.getDocuments()).thenReturn(List.of(
                List.of(new DssClientDocumentDto("<img src=x onerror=alert(1)>.pdf", hash),
                        new DssClientDocumentDto("annexe.pdf", hash)),
                List.of(new DssClientDocumentDto("autre.pdf", hash))));
        when(preparedDocuments.getSignatureCount()).thenReturn(2);
        when(preparedDocuments.getFileCount()).thenReturn(3);
        Context context = new Context(Locale.FRENCH);
        context.setVariables(Map.of("preparedDocuments", preparedDocuments));
        String ready = render("fragments/signatures/dss-client-documents", context,
                "#es-dss-client-documents").selectFirst("#es-dss-client-documents").outerHtml();
        String initial = """
                <div id="es-dss-client-documents" hx-get="/documents" hx-trigger="load"
                     hx-target="this" hx-swap="outerHTML"></div>
                """;
        List<String> errors = new ArrayList<>();
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch();
             BrowserContext browserContext = browser.newContext(new Browser.NewContextOptions()
                     .setPermissions(List.of("clipboard-read", "clipboard-write")))) {
            Page page = browserContext.newPage();
            page.onPageError(errors::add);
            page.route("**/*", route -> {
                String path = java.net.URI.create(route.request().url()).getPath();
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                            .setBody("<html><body>" + initial
                                    + "<script type='module' src='/bootstrap.js'></script></body></html>"));
                } else if (path.equals("/bootstrap.js")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript")
                            .setBody("import {htmx} from '/js/modules/utils/Htmx.js'; htmx.process(document.body);"));
                } else if (path.equals("/documents")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(ready));
                } else {
                    String resource = "static" + path;
                    if (path.startsWith("/vendor/")) {
                        resource = PlaywrightTestSupport.vendorResource(path);
                    }
                    try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
                        if (input == null) {
                            route.fulfill(new Route.FulfillOptions().setStatus(404));
                        } else {
                            route.fulfill(new Route.FulfillOptions().setContentType("text/javascript")
                                    .setBody(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
                        }
                    } catch (Exception exception) {
                        throw new IllegalStateException(exception);
                    }
                }
            });
            page.navigate("http://localhost/");
            Locator textarea = page.locator("#es-dss-document-0-0");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(textarea).hasValue(hash);
            assertThat(page.locator("#es-dss-client-documents").innerText()).contains("2 signature(s), 3 fichier(s)");
            assertThat(page.locator("label").first().innerText()).contains("<img");
            assertThat(page.locator("#es-dss-client-documents img").count()).isZero();
            assertThat(page.locator("#es-dss-client-documents [hx-trigger]").count()).isZero();
            textarea.focus();
            textarea.press("ControlOrMeta+A");
            textarea.press("ControlOrMeta+C");
            assertThat(page.evaluate("() => navigator.clipboard.readText()")).isEqualTo(hash);
            assertThat(errors).isEmpty();
        }
    }
}
