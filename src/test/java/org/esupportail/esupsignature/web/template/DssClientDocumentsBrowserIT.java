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
    @Test
    void preparationPreservesItsAnimationAcrossPollingResponses() {
        org.springframework.mock.web.MockServletContext servletContext = new org.springframework.mock.web.MockServletContext();
        org.thymeleaf.context.WebContext context = new org.thymeleaf.context.WebContext(
                org.thymeleaf.web.servlet.JakartaServletWebApplication.buildApplication(servletContext).buildExchange(
                        new org.springframework.mock.web.MockHttpServletRequest(servletContext),
                        new org.springframework.mock.web.MockHttpServletResponse()), Locale.FRENCH);
        context.setVariables(Map.of("deviceId", "device", "ids", List.of(1L), "preparationId", "attempt"));
        org.jsoup.nodes.Document document = render("fragments/signatures/dss-client-documents", context, "#es-dss-client-documents");
        assertThat(document.selectFirst("#es-dss-client-preparing").hasAttr("hx-preserve")).isTrue();
        assertThat(document.selectFirst("#es-dss-client-preparing").hasClass("es-nexu-process__view")).isTrue();
        assertThat(document.select("#es-dss-client-preparing .es-spinner")).hasSize(1);
        assertThat(document.selectFirst("#es-dss-client-documents-pending").attr("hx-trigger")).isEqualTo("every 500ms");
    }

    @Test
    void finalizationProtectsNavigationAndSuccessPreservesDashboardFilters() throws Exception {
        String source;
        try (InputStream input = getClass().getClassLoader().getResourceAsStream("static/js/modules/ui/signrequests/NexuProcessUi.js")) {
            source = new String(input.readAllBytes(), StandardCharsets.UTF_8)
                    .replaceAll("(?m)^import .*;\n", "")
                    .replace("export class NexuProcessUi", "window.NexuProcessUi = class NexuProcessUi");
        }
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            page.route("http://signature.test/**", route -> route.fulfill(new Route.FulfillOptions()
                    .setContentType("text/html").setBody("""
                    <div class="modal"><button id="es-test-close" data-bs-dismiss="modal">Close</button>
                    <section id="es-test-root" data-nexu-fullscreen="true" data-nexu-url-profil="user">
                    <input class="nexu-id" value="1"><input class="nexu-id" value="2">
                    <a id="es-nexu-process-cancel" href="/user/signbooks">Return</a>
                    <a id="es-id-return2" href="/user/signbooks">Return after success</a>
                    </section></div>
                    """)));
            page.navigate("http://signature.test/?returnUrl=%2Fuser%2Fsignbooks%3FstatusFilter%3DtoSign%26page%3D2%23results");
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(source));
            page.evaluate("""
                    () => {
                        window.ui = new NexuProcessUi(document.getElementById('es-test-root'));
                        window.attempt = ui.bindDssClientCancellation('device', 'preparation', '/');
                        ui.configureCancelReturn();
                        ui.setFinalizationGuard(true);
                    }
                    """);
            assertThat(page.locator("#es-test-close").isDisabled()).isTrue();
            assertThat(page.locator("#es-nexu-process-cancel").getAttribute("aria-disabled")).isEqualTo("true");
            for (String type : List.of("hide.bs.modal", "beforeunload")) {
                assertThat(page.evaluate("""
                        type => {
                            const event = new Event(type, {cancelable: true});
                            let target = window;
                            if (type === 'hide.bs.modal') target = document.querySelector('.modal');
                            target.dispatchEvent(event);
                            return event.defaultPrevented;
                        }
                        """, type)).isEqualTo(true);
            }
            page.evaluate("""
                    () => {
                        attempt.cleanup();
                        ui.setProcessState = () => {};
                        ui.completeSignature();
                        clearTimeout(ui.returnTimer);
                    }
                    """);
            assertThat(page.locator("#es-test-close").isDisabled()).isFalse();
            assertThat(page.locator("#es-id-return2").getAttribute("href"))
                    .isEqualTo("/user/signbooks?statusFilter=toSign&page=2#results");
        }
    }

    @ParameterizedTest
    @CsvSource({"localhost,false,false", "signature.test,false,false", "signature.test,false,true", "signature.test,true,true"})
    void signingRemovesDocumentsAtResultWithoutAnotherConfirmation(String host, boolean metadataFails, boolean fullScreen) {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            List<String> errors = new ArrayList<>();
            java.util.concurrent.atomic.AtomicInteger signRequests = new java.util.concurrent.atomic.AtomicInteger();
            java.util.concurrent.atomic.AtomicReference<Route> finalization = new java.util.concurrent.atomic.AtomicReference<>();
            java.util.concurrent.atomic.AtomicInteger documentRequests = new java.util.concurrent.atomic.AtomicInteger();
            page.onPageError(errors::add);
            page.route("**/*", route -> {
                String path = java.net.URI.create(route.request().url()).getPath();
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("""
                            <html><body><section id="es-test-root">
                            <input class="dss-client-device" type="radio" checked value="device">
                            <div id="es-dss-client-modes" data-device-id="device">
                            <input id="es-dss-client-inventory-id" value="inventory">
                            <input id="es-dss-client-mode-0" class="dss-client-mode" type="radio" name="localSigningMode" value="mode" checked></div>
                            <div id="es-dss-client-documents" data-error-message="Metadata unavailable"></div><a id="es-id-return2" href="/user/signrequests/1"></a>
                            </section><script type="module" src="/test-start.js"></script></body></html>
                            """));
                } else if (path.equals("/test-start.js")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody("""
                            import {NexuProcessUi} from '/js/modules/ui/signrequests/NexuProcessUi.js';
                            const ui = new NexuProcessUi(document.getElementById('es-test-root'));
                            Object.assign(ui, {
                                getConfig() {return {ids: [1,2,3], rootUrl: '', urlProfil: 'user', fullScreen: %s};},
                                setProcessState(state) {document.body.dataset.state = state;}
                            });
                            ui.startDssClientSignature().then(() => {
                                window.retryAvailable = !ui.dssClientSignatureStarted;
                                window.done = true;
                            });
                            """.formatted(fullScreen)));
                } else if (path.endsWith("/Nexu.js")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody("""
                            export const Nexu = {
                                serverUrl(root, path) {return path;}, csrfHeaders() {return {};},
                                updateProgressBar() {}, error() {window.signingError = true;}
                            };
                            """));
                } else if (path.equals("/nexu-sign/dss-client-sign")) {
                    signRequests.incrementAndGet();
                    assertThat(route.request().postData()).contains("deviceId=device", "ids=1", "ids=2", "ids=3")
                            .contains("modeId=mode", "inventoryId=inventory")
                            .containsPattern("preparationId=[0-9a-f]{32}");
                    finalization.set(route);
                } else if (path.equals("/nexu-sign/dss-client-documents")) {
                    documentRequests.incrementAndGet();
                    assertThat(route.request().url()).contains("preparationId=");
                    if (metadataFails) {
                        route.fulfill(new Route.FulfillOptions().setStatus(500));
                    } else {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                                .setBody("<div id='es-dss-client-documents' data-preparation-id='"
                                        + route.request().url().split("preparationId=")[1].split("&")[0]
                                        + "'><input type='text' readonly value='test-hash'></div>"));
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
            if (!metadataFails) {
                page.waitForCondition(() -> finalization.get() != null);
                assertThat(page.locator("body").getAttribute("data-state")).isEqualTo("active");
                assertThat(page.evaluate("() => window.done === true")).isEqualTo(false);
                finalization.get().fulfill(new Route.FulfillOptions().setContentType("application/json").setBody("{\"status\":\"signed\"}"));
            }
            page.waitForFunction("() => window.done === true", null, new Page.WaitForFunctionOptions().setTimeout(5000));
            if (metadataFails) {
                assertThat(signRequests.get()).isZero();
                assertThat(page.locator("body").getAttribute("data-state")).isEqualTo("error");
                assertThat(page.evaluate("() => window.signingError === true")).isEqualTo(false);
                assertThat(page.evaluate("() => window.retryAvailable")).isEqualTo(true);
            } else {
                assertThat(page.locator("#es-dss-client-documents").count()).isZero();
                assertThat(documentRequests.get()).isEqualTo(1);
                assertThat(page.locator("body").getAttribute("data-state")).isEqualTo("success");
                assertThat(page.locator("#es-id-return2").getAttribute("href")).isEqualTo("/user/signbooks");
                assertThat(page.evaluate("() => window.signingError === true")).isEqualTo(false);
                assertThat(signRequests.get()).isEqualTo(1);
            }
            assertThat(errors).isEmpty();
        }
    }

    @ParameterizedTest
    @CsvSource({"documents_review,0", "certificate_selection,0", "unlocking,0", "ready_to_sign,0", "preparing,0", "signing,0", "signing,1", "finalizing,0", "finalizing,1", "finalizing,2"})
    void workflowDisplaysCurrentPhaseAndDeadlineWithoutWizardSteps(String phase, int completed) throws Exception {
        PreparedDocuments preparedDocuments = mock(PreparedDocuments.class);
        when(preparedDocuments.getDocuments()).thenReturn(List.of(List.of(new DssClientDocumentDto("document.pdf", "a".repeat(64)))));
        when(preparedDocuments.getSignatureCount()).thenReturn(1);
        when(preparedDocuments.getFileCount()).thenReturn(1);
        org.springframework.mock.web.MockServletContext servletContext = new org.springframework.mock.web.MockServletContext();
        org.thymeleaf.context.WebContext context = new org.thymeleaf.context.WebContext(
                org.thymeleaf.web.servlet.JakartaServletWebApplication.buildApplication(servletContext).buildExchange(
                        new org.springframework.mock.web.MockHttpServletRequest(servletContext),
                        new org.springframework.mock.web.MockHttpServletResponse()), Locale.FRENCH);
        context.setVariables(Map.of("preparedDocuments", preparedDocuments, "deviceId", "device", "ids", List.of(1L),
                "preparationId", "attempt", "completedSignatureCount", completed, "workflow", Map.of("phase", phase,
                        "deadlineEpochMs", 123456789L, "remainingSeconds", 247L)));
        context.setVariable("finalizedDocuments", completed);
        context.setVariable("totalDocuments", 2);
        context.setVariable("finalizationPercent", completed * 50);
        String html = render("fragments/signatures/dss-client-documents", context,
                "#es-dss-client-documents").selectFirst("#es-dss-client-documents").outerHtml();
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(1400, 900));
            page.route("http://comparison.test/vendor/**", route -> {
                String path = java.net.URI.create(route.request().url()).getPath();
                try (InputStream input = getClass().getClassLoader().getResourceAsStream("static" + path)) {
                    String contentType = "font/woff2";
                    if (path.endsWith(".css")) {
                        contentType = "text/css";
                    }
                    route.fulfill(new Route.FulfillOptions().setContentType(contentType).setBodyBytes(input.readAllBytes()));
                } catch (Exception exception) {
                    throw new IllegalStateException(path, exception);
                }
            });
            page.setContent("<base href='http://comparison.test/'>"
                    + "<link rel='stylesheet' href='/vendor/@flaticon/flaticon-uicons/css/regular/rounded.css'>"
                    + "<div id='es-id-nexu-process-modal' class='modal d-block'><div class='modal-dialog modal-xl es-dss-client-dialog es-dss-client-dialog-local'>"
                    + "<div class='modal-content'><div class='modal-body d-flex flex-column'><section class='es-nexu-process mw-100'>"
                    + html + "</section></div></div></div></div>");
            for (String resource : List.of("static/vendor/bootstrap/dist/css/bootstrap.min.css", "static/css/style.css", "static/css/overrides.css")) {
                try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
                    page.addStyleTag(new Page.AddStyleTagOptions().setContent(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
                }
            }
            String instructionKey = "dssclient.presentation.continue";
            if ("preparing".equals(phase) || "finalizing".equals(phase)) {
                instructionKey = "dssclient.workflow.instruction." + phase;
            }
            assertThat(page.locator("#es-dss-client-documents-title").innerText()).isEqualTo(
                    RgaaLotOneTestSupport.translatedMessage(instructionKey));
            assertThat(page.locator("#es-dss-client-status #es-dss-client-documents-title").count()).isEqualTo(1);
            assertThat(page.locator("#es-dss-client-workflow i.fi-rr-key").count()).isEqualTo(1);
            assertThat(page.locator("#es-dss-client-workflow i.fi-rr-key").getAttribute("aria-hidden")).isEqualTo("true");
            assertThat(page.locator("#es-dss-client-documents-title").evaluate("element => element.tagName")).isEqualTo("P");
            assertThat(page.locator("#es-dss-client-signature-progress").count()).isZero();
            assertThat(page.locator("#es-dss-client-countdown").innerText()).contains("04:07");
            assertThat(page.locator("#es-dss-client-countdown").getAttribute("data-deadline-epoch-ms")).isEqualTo("123456789");
            assertThat(page.locator("#es-dss-client-documents-pending").count()).isZero();
            assertThat(page.locator("#es-dss-client-status").getAttribute("hx-trigger")).isEqualTo("every 1s");
            assertThat(page.locator("#es-dss-client-status").getAttribute("hx-target")).isEqualTo("this");
            assertThat(page.locator("#es-dss-client-status").getAttribute("hx-get")).contains("statusOnly=true");
            assertThat(page.locator("#es-dss-client-document-list").getAttribute("hx-preserve")).isNotNull();
            assertThat(page.locator("#es-dss-client-document-list").getAttribute("tabindex")).isEqualTo("0");
            if ("preparing".equals(phase)) {
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-status .es-spinner")).isVisible();
                assertThat(page.locator("#es-dss-client-workflow-spinner").getAttribute("hx-preserve")).isNotNull();
                assertThat(page.locator("#es-dss-client-status .es-spinner").getAttribute("aria-hidden")).isEqualTo("true");
            } else {
                assertThat(page.locator("#es-dss-client-status .es-spinner").count()).isZero();
            }
            assertThat(page.locator("#es-dss-client-steps").count()).isZero();
            assertThat(page.locator("#es-dss-client-status .badge").count()).isEqualTo(1);
            assertThat(page.locator("#es-dss-client-main #es-dss-client-status").count()).isZero();
            assertThat(page.locator("#es-dss-client-workflow #es-dss-client-countdown").count()).isEqualTo(1);
            assertThat(page.locator("#es-dss-client-workflow").getAttribute("hx-preserve")).isNotNull();
            if ("finalizing".equals(phase)) {
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-finalization")).isVisible();
                assertThat(page.locator("#es-dss-client-finalization-bar").getAttribute("aria-valuenow")).isEqualTo(Integer.toString(completed * 50));
                assertThat(page.locator("#es-dss-client-finalization-bar").evaluate("element => parseFloat(element.style.width)"))
                        .isEqualTo(Math.min(completed * 50, 90));
                assertThat(page.locator("#es-dss-client-finalization-label").innerText()).isEqualTo("Documents finalisés : " + completed + " / 2");
                assertThat(page.locator("#es-dss-client-spinner").count()).isZero();
            } else {
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-finalization")).not().isVisible();
                page.locator("#es-dss-client-status").evaluate("element => element.dataset.phase = 'finalizing'");
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-finalization")).isVisible();
                page.locator("#es-dss-client-status").evaluate("(element, phase) => element.dataset.phase = phase", phase);
            }
            assertThat(page.content()).doesNotContain("Gardez la fenêtre Esup-DSS-Client ouverte");
            for (int width : List.of(1280, 1920)) {
                page.setViewportSize(width, 1000);
                com.microsoft.playwright.options.BoundingBox documents = page.locator("#es-dss-client-main").boundingBox();
                com.microsoft.playwright.options.BoundingBox workflow = page.locator("#es-dss-client-workflow").boundingBox();
                assertThat(documents.y).isGreaterThanOrEqualTo(workflow.y + workflow.height);
                assertThat(workflow.x).isCloseTo(documents.x, org.assertj.core.data.Offset.offset(1.0));
                assertThat(workflow.width).isCloseTo(documents.width, org.assertj.core.data.Offset.offset(1.0));
                assertThat(page.locator(".modal-dialog").boundingBox().width).isLessThanOrEqualTo(832);
                assertThat(page.locator(".modal-dialog").boundingBox().x).isLessThan(40);
                assertThat(page.evaluate("() => document.documentElement.scrollWidth <= innerWidth")).isEqualTo(true);
            }
            page.evaluate("() => document.fonts.ready");
            if ("certificate_selection".equals(phase)) {
                page.screenshot(new Page.ScreenshotOptions().setPath(java.nio.file.Path.of("target/playwright-artifacts/dss-client-comparison-desktop.png")));
            }
            page.setViewportSize(375, 812);
            assertThat(page.locator("#es-dss-client-document-list").boundingBox().y)
                    .isGreaterThan(page.locator("#es-dss-client-workflow").boundingBox().y);
            assertThat(page.evaluate("() => document.documentElement.scrollWidth <= innerWidth")).isEqualTo(true);
            if ("certificate_selection".equals(phase)) {
                page.screenshot(new Page.ScreenshotOptions().setPath(java.nio.file.Path.of("target/playwright-artifacts/dss-client-comparison-mobile.png")));
            }
            page.locator("#es-dss-client-document-list > ol").evaluate("""
                    list => {
                        for (let index = 0; index < 20; index++) {
                            list.append(list.firstElementChild.cloneNode(true));
                        }
                    }
                    """);
            assertThat(page.locator("#es-dss-client-document-list").evaluate("element => element.scrollHeight > element.clientHeight")).isEqualTo(true);
            page.locator("#es-dss-client-document-list").focus();
            page.keyboard().press("End");
            page.waitForFunction("() => document.getElementById('es-dss-client-document-list').scrollTop > 0");
            verifyFullPageLayout(page);

        }
    }

    private void verifyFullPageLayout(Page page) throws Exception {
        try (InputStream input = getClass().getClassLoader().getResourceAsStream("static/css/layout.css")) {
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
        }
        page.evaluate("""
                () => {
                    const process = document.querySelector('.es-nexu-process');
                    const main = document.createElement('main');
                    main.innerHTML = `<div id="es-id-content" class="es-page-layout es-layout-viewport es-main-content d-flex">
                        <div id="es-id-main-panel" class="flex-grow-1 d-flex">
                        <div id="es-nexu-page-panel" class="d-flex flex-grow-1 p-2 p-lg-3"><div></div></div></div></div>`;
                    main.querySelector('#es-nexu-page-panel > div').append(process);
                    document.querySelector('.modal').remove();
                    document.body.id = 'es-id-page';
                    document.body.className = 'd-flex flex-column';
                    document.body.style.setProperty('--es-navbar-height', '50px');
                    document.body.append(main);
                    const surface = document.createElement('div');
                    surface.id = 'es-nexu-process-surface';
                    surface.className = 'es-nexu-process__surface d-none';
                    surface.innerHTML = '<div class="es-nexu-process__view">Result</div>';
                    process.append(surface);
                    const actions = document.createElement('div');
                    actions.className = 'es-nexu-process__actions';
                    actions.innerHTML = '<button class="btn btn-primary">Continue</button>';
                    process.append(actions);
                }
                """);
        for (int width : List.of(375, 1280, 1920)) {
            page.setViewportSize(width, 812);
            page.locator("#es-dss-client-documents").evaluate("element => element.classList.remove('d-none')");
            page.locator("#es-nexu-process-surface").evaluate("element => element.classList.add('d-none')");
            assertThat(page.evaluate("() => document.documentElement.scrollHeight <= innerHeight")).isEqualTo(true);
            assertThat(page.evaluate("() => document.documentElement.scrollWidth <= innerWidth")).isEqualTo(true);
            double actionsY = page.locator(".es-nexu-process__actions").boundingBox().y;
            com.microsoft.playwright.options.BoundingBox frame = page.locator(".es-nexu-process").boundingBox();
            com.microsoft.playwright.options.BoundingBox panel = page.locator("#es-nexu-page-panel > div").boundingBox();
            assertThat(frame.width).isCloseTo(panel.width, org.assertj.core.data.Offset.offset(1.0));
            com.microsoft.playwright.options.BoundingBox comparison = page.locator("#es-dss-client-comparison").boundingBox();
            assertThat(comparison.x).isCloseTo(frame.x, org.assertj.core.data.Offset.offset(1.0));
            double expectedComparisonWidth = frame.width;
            if (width >= 992) {
                expectedComparisonWidth = frame.width / 2;
            }
            assertThat(comparison.width).isCloseTo(expectedComparisonWidth, org.assertj.core.data.Offset.offset(1.0));
            for (String phase : List.of("documents_review", "certificate_selection", "preparing", "signing", "finalizing")) {
                page.locator("#es-dss-client-status").evaluate("(element, phase) => element.dataset.phase = phase", phase);
                page.locator("#es-dss-client-documents-title").evaluate("(element, text) => element.textContent = text",
                        RgaaLotOneTestSupport.translatedMessage("dssclient.workflow.instruction." + phase));
                com.microsoft.playwright.options.BoundingBox current = page.locator(".es-nexu-process").boundingBox();
                assertThat(current.x).isCloseTo(frame.x, org.assertj.core.data.Offset.offset(1.0));
                assertThat(current.y).isCloseTo(frame.y, org.assertj.core.data.Offset.offset(1.0));
                assertThat(current.width).isCloseTo(frame.width, org.assertj.core.data.Offset.offset(1.0));
                assertThat(current.height).isCloseTo(frame.height, org.assertj.core.data.Offset.offset(1.0));
                assertThat(page.locator(".es-nexu-process__actions").boundingBox().y)
                        .isCloseTo(actionsY, org.assertj.core.data.Offset.offset(1.0));
            }
            page.locator("#es-dss-client-documents").evaluate("element => element.classList.add('d-none')");
            page.locator("#es-nexu-process-surface").evaluate("element => element.classList.remove('d-none')");
            assertThat(page.locator(".es-nexu-process__actions").boundingBox().y)
                    .isCloseTo(actionsY, org.assertj.core.data.Offset.offset(1.0));
            assertThat(page.evaluate("() => document.documentElement.scrollHeight <= innerHeight")).isEqualTo(true);
            com.microsoft.playwright.options.BoundingBox result = page.locator(".es-nexu-process").boundingBox();
            assertThat(result.x).isCloseTo(frame.x, org.assertj.core.data.Offset.offset(1.0));
            assertThat(result.width).isCloseTo(frame.width, org.assertj.core.data.Offset.offset(1.0));
        }
    }

    @Test
    void statusPollingUpdatesFinalizationInsidePreservedPanel() throws Exception {
        PreparedDocuments preparedDocuments = mock(PreparedDocuments.class);
        when(preparedDocuments.getDocuments()).thenReturn(List.of(List.of(new DssClientDocumentDto("document.pdf", "a".repeat(64)))));
        when(preparedDocuments.getSignatureCount()).thenReturn(1);
        when(preparedDocuments.getFileCount()).thenReturn(3);
        org.springframework.mock.web.MockServletContext servletContext = new org.springframework.mock.web.MockServletContext();
        org.thymeleaf.context.WebContext context = new org.thymeleaf.context.WebContext(
                org.thymeleaf.web.servlet.JakartaServletWebApplication.buildApplication(servletContext).buildExchange(
                        new org.springframework.mock.web.MockHttpServletRequest(servletContext),
                        new org.springframework.mock.web.MockHttpServletResponse()), Locale.FRENCH);
        context.setVariables(Map.of("preparedDocuments", preparedDocuments, "deviceId", "device", "ids", List.of(1L),
                "preparationId", "attempt", "completedSignatureCount", 1, "workflow", Map.of("phase", "documents_review", "deadlineEpochMs", 0L),
                "finalizedDocuments", 0, "totalDocuments", 3, "finalizationPercent", 0));
        String initial = render("fragments/signatures/dss-client-documents", context,
                "#es-dss-client-documents").selectFirst("#es-dss-client-documents").outerHtml();
        context.setVariable("workflow", Map.of("phase", "certificate_selection", "deadlineEpochMs", 0L));
        context.setVariable("statusOnly", true);
        String certificateStatus = render("fragments/signatures/dss-client-documents", context,
                "#es-dss-client-status").selectFirst("#es-dss-client-status").outerHtml();
        context.setVariable("workflow", Map.of("phase", "finalizing", "deadlineEpochMs", 0L));
        context.setVariable("finalizationSwapOob", "true");
        String finalizing = render("fragments/signatures/dss-client-documents", context,
                "#es-dss-client-status").selectFirst("#es-dss-client-status").outerHtml();
        context.setVariable("finalizedDocuments", 2);
        context.setVariable("finalizationPercent", 66);
        String status = render("fragments/signatures/dss-client-documents", context,
                "#es-dss-client-status").selectFirst("#es-dss-client-status").outerHtml();
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage();
            List<String> errors = new ArrayList<>();
            page.onPageError(errors::add);
            page.route("**/*", route -> {
                String path = java.net.URI.create(route.request().url()).getPath();
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("<html><body><div id='es-dss-client-documents'></div>"
                            + "<script type='module' src='/bootstrap.js'></script></body></html>"));
                } else if (path.equals("/bootstrap.js")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript")
                            .setBody("import {htmx} from '/js/modules/utils/Htmx.js';"
                                    + "import {NexuProcessUi} from '/js/modules/ui/signrequests/NexuProcessUi.js';"
                                    + "window.testHtmx = htmx; window.processUi = new NexuProcessUi(document.body);"
                                    + "window.stopProgress = processUi.startFinalizationProgress();"));
                } else if (path.equals("/nexu-sign/dss-client-documents")) {
                    String body = initial;
                    if (route.request().url().contains("statusOnly=true")) {
                        body = status;
                        if (route.request().url().contains("completed=0")) {
                            body = finalizing;
                        }
                        if (route.request().url().contains("phase=certificate_selection")) {
                            body = certificateStatus;
                        }
                    }
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(body));
                } else {
                    String resource = "static" + path;
                    if (path.startsWith("/vendor/")) {
                        resource = PlaywrightTestSupport.vendorResource(path);
                    }
                    try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/javascript")
                                .setBody(new String(input.readAllBytes(), StandardCharsets.UTF_8).replaceAll("\\?version=[^\"']+", "")));
                    } catch (Exception exception) {
                        throw new IllegalStateException(exception);
                    }
                }
            });
            page.navigate("http://localhost/");
            page.waitForFunction("() => window.testHtmx != null");
            for (String resource : List.of("static/vendor/bootstrap/dist/css/bootstrap.min.css", "static/css/style.css", "static/css/overrides.css")) {
                try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
                    page.addStyleTag(new Page.AddStyleTagOptions().setContent(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
                }
            }
            page.evaluate("async () => await testHtmx.ajax('GET', '/nexu-sign/dss-client-documents', {target: '#es-dss-client-documents', swap: 'outerHTML'})");
            assertThat(page.locator("#es-dss-client-workflow #es-dss-client-finalization").count()).isEqualTo(1);
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-finalization-bar")).hasAttribute("aria-valuenow", "0");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-finalization")).not().isVisible();
            assertThat(page.locator("#es-dss-client-finalization").getAttribute("hx-swap-oob")).isNull();
            page.evaluate("window.preservedWorkflow = document.getElementById('es-dss-client-workflow')");
            page.evaluate("window.preservedDocumentList = document.getElementById('es-dss-client-document-list')");
            page.evaluate("async () => await testHtmx.ajax('GET', '/nexu-sign/dss-client-documents?statusOnly=true&phase=certificate_selection', {target: '#es-dss-client-status', swap: 'outerHTML'})");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-documents-title"))
                    .hasText("Poursuivez le contrôle des documents et la saisie du PIN dans Esup-DSS-Client.");
            assertThat(page.locator("#es-dss-client-status").innerText()).doesNotContain("Choisissez l’un des moyens de signature");
            assertThat(page.evaluate("() => window.preservedDocumentList === document.getElementById('es-dss-client-document-list')")).isEqualTo(true);
            page.evaluate("async () => await testHtmx.ajax('GET', '/nexu-sign/dss-client-documents?statusOnly=true&completed=0', {target: '#es-dss-client-status', swap: 'outerHTML'})");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-workflow #es-dss-client-finalization")).isVisible();
            assertThat(Integer.parseInt(page.locator("#es-dss-client-finalization-bar").getAttribute("aria-valuenow")))
                    .isBetween(0, 99);
            page.waitForFunction("() => parseFloat(document.getElementById('es-dss-client-finalization-bar').style.width) > 3.1");
            assertThat((Double) page.locator("#es-dss-client-finalization-bar").evaluate("element => parseFloat(element.style.width)"))
                    .isLessThan(95);
            page.evaluate("async () => await testHtmx.ajax('GET', '/nexu-sign/dss-client-documents?statusOnly=true', {target: '#es-dss-client-status', swap: 'outerHTML'})");
            page.waitForFunction("() => Number(document.getElementById('es-dss-client-finalization-bar').getAttribute('aria-valuenow')) >= 66");
            assertThat(Integer.parseInt(page.locator("#es-dss-client-finalization-bar").getAttribute("aria-valuenow")))
                    .isLessThan(100);
            assertThat(page.locator("#es-dss-client-finalization-label").innerText()).isEqualTo("Documents finalisés : 2 / 3");
            page.waitForFunction("() => parseFloat(document.getElementById('es-dss-client-finalization-bar').style.width) >= 66");
            page.evaluate("() => document.getElementById('es-dss-client-finalization').dataset.finalizationPercent = '0'");
            page.waitForFunction("() => parseFloat(document.getElementById('es-dss-client-finalization-bar').style.width) >= 66");
            page.evaluate("() => document.getElementById('es-dss-client-finalization').dataset.finalizationPercent = '100'");
            page.waitForFunction("() => parseFloat(document.getElementById('es-dss-client-finalization-bar').style.width) > 90");
            assertThat((Double) page.locator("#es-dss-client-finalization-bar").evaluate("element => parseFloat(element.style.width)"))
                    .isLessThanOrEqualTo(99);
            page.evaluate("() => stopProgress()");
            assertThat(page.evaluate("""
                    () => {
                        const originalRequest = window.requestAnimationFrame;
                        const originalCancel = window.cancelAnimationFrame;
                        let nextFrame;
                        window.requestAnimationFrame = callback => { nextFrame = callback; return 1; };
                        window.cancelAnimationFrame = () => {};
                        try {
                            const stop = processUi.startFinalizationProgress();
                            const bar = document.getElementById('es-dss-client-finalization-bar');
                            nextFrame(0);
                            const initial = parseFloat(bar.style.width);
                            nextFrame(60000);
                            const afterOneMinute = parseFloat(bar.style.width);
                            nextFrame(600000);
                            const afterTenMinutes = parseFloat(bar.style.width);
                            stop();
                            return initial === 90 && afterOneMinute > initial
                                && afterTenMinutes > afterOneMinute && afterTenMinutes <= 99;
                        } finally {
                            window.requestAnimationFrame = originalRequest;
                            window.cancelAnimationFrame = originalCancel;
                        }
                    }
                    """)).isEqualTo(true);
            assertThat(page.locator("#es-dss-client-finalization").count()).isEqualTo(1);
            assertThat(page.evaluate("() => preservedWorkflow === document.getElementById('es-dss-client-workflow')")).isEqualTo(true);
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-workflow #es-dss-client-finalization")).isVisible();
            assertThat(page.evaluate("() => preservedDocumentList === document.getElementById('es-dss-client-document-list')")).isEqualTo(true);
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
                            .setBody("import {htmx} from '/js/modules/utils/Htmx.js'; window.testHtmx = htmx; htmx.process(document.body);"));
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
            Locator input = page.locator("#es-dss-document-0-0");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(input).hasValue(hash.replaceAll("(.{4})(?!$)", "$1 "));
            assertThat(input.getAttribute("title")).isEqualTo(hash);
            assertThat(page.locator("#es-dss-client-documents").innerText()).contains("2 signature(s), 3 fichier(s)");
            assertThat(page.locator("#es-dss-client-document-list .fw-semibold").first().innerText()).contains("<img");
            assertThat(page.locator("#es-dss-client-document-list label").allTextContents())
                    .containsExactly("Empreinte avant signature", "Empreinte avant signature", "Empreinte avant signature");
            assertThat(page.locator("label[for='es-dss-document-0-0']").count()).isEqualTo(1);
            assertThat(page.locator("#es-dss-client-documents img").count()).isZero();
            assertThat(page.locator("#es-dss-client-documents [hx-trigger]").count()).isZero();
            assertThat(input.getAttribute("type")).isEqualTo("text");
            assertThat(input.getAttribute("readonly")).isNotNull();
            input.focus();
            input.press("ControlOrMeta+A");
            input.press("ControlOrMeta+C");
            assertThat(page.evaluate("() => navigator.clipboard.readText()")).isEqualTo(hash.replaceAll("(.{4})(?!$)", "$1 "));
            page.evaluate("window.reviewedInput = document.getElementById('es-dss-document-0-0')");
            page.evaluate("async () => await testHtmx.ajax('GET', '/documents', {target: '#es-dss-client-documents', swap: 'outerHTML'})");
            assertThat(page.evaluate("() => reviewedInput === document.getElementById('es-dss-document-0-0')")).isEqualTo(true);
            assertThat(page.evaluate("() => reviewedInput.selectionEnd - reviewedInput.selectionStart")).isEqualTo(79);
            assertThat(errors).isEmpty();
        }
    }
}
