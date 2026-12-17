package org.esupportail.esupsignature.web.template;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.microsoft.playwright.*;
import org.esupportail.esupsignature.playwright.PlaywrightTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.esupportail.esupsignature.web.template.RgaaLotOneTestSupport.render;

class DssClientModesBrowserIT {
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"1400,1", "390,1", "1400,2", "390,2"})
    void explicitSelectionAndLocalAdditionUseHtmxAndNeverAutostartSigning(int width, int deviceCount) throws Exception {
        String cancelledModes = modes("COMPATIBLE", "dssclient.modes.add.error");
        AtomicInteger discoveries = new AtomicInteger();
        AtomicReference<Route> addition = new AtomicReference<>();
        AtomicReference<Route> management = new AtomicReference<>();
        List<String> cancellations = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        try (Playwright playwright = Playwright.create(); Browser browser = playwright.chromium().launch()) {
            Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(width, 900));
            page.onPageError(errors::add);
            page.route("**/*", route -> {
                String path = java.net.URI.create(route.request().url()).getPath();
                if (path.equals("/")) {
                    try {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(
                                "<html><head><meta charset='UTF-8'></head><body data-esup-user-id='test-user'>" + signatureModal() + "<script type='module' src='/test.js'></script></body></html>"));
                    } catch (Exception exception) {
                        throw new IllegalStateException(exception);
                    }
                } else if (path.equals("/nexu-sign/start")) {
                    try {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(standalonePage()));
                    } catch (Exception exception) {
                        throw new IllegalStateException(exception);
                    }
                } else if (path.equals("/test.js")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/javascript").setBody("""
                            import {NexuProcessUi} from '/js/modules/ui/signrequests/NexuProcessUi.js';
                            const ui = new NexuProcessUi(document.querySelector('.js-nexu-process'));
                            window.processUi = ui;
                            window.starts = 0;

                            ui.startDssClientSignature = () => {window.starts++;};
                            ui.init();
                            """));
                } else if (path.equals("/nexu-sign/dss-client-status")) {
                    List<Map<String, Object>> devices = new ArrayList<>();
                    for (int index = 0; index < deviceCount; index++) {
                        String deviceId = "device";
                        if (index > 0) deviceId += index;
                        devices.add(Map.of("deviceId", deviceId, "connected", true, "displayName", "Poste"));
                    }
                    try {
                        route.fulfill(new Route.FulfillOptions().setContentType("application/json").setBody(
                                new ObjectMapper().writeValueAsString(Map.of("hasConnectedDssClient", true, "devices", devices))));
                    } catch (Exception exception) {
                        throw new IllegalStateException(exception);
                    }
                } else if (path.equals("/nexu-sign/dss-client-modes")) {
                    discoveries.incrementAndGet();
                    String deviceId = org.springframework.web.util.UriComponentsBuilder.fromUriString(route.request().url())
                            .build().getQueryParams().getFirst("deviceId");
                    try {
                        route.fulfill(new Route.FulfillOptions().setContentType("text/html")
                                .setBody(modes("COMPATIBLE", null, deviceId)));
                    } catch (Exception exception) {
                        throw new IllegalStateException(exception);
                    }
                } else if (path.equals("/nexu-sign/dss-client-keystores-manage")) {
                    management.set(route);
                } else if (path.equals("/nexu-sign/dss-client-pkcs12-add")) {
                    assertThat(route.request().postData()).contains("deviceId=device", "addCorrelationId=11111111-1111-1111-1111-111111111111");
                    addition.set(route);
                } else if (path.equals("/nexu-sign/dss-client-pkcs12-cancel")) {
                    cancellations.add(route.request().postData());
                    route.fulfill(new Route.FulfillOptions().setStatus(204));
                    addition.get().fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(cancelledModes));
                } else {
                    String resource = "static" + path;
                    if (path.startsWith("/vendor/")) resource = PlaywrightTestSupport.vendorResource(path);
                    try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
                        byte[] bytes = input.readAllBytes();
                        String contentType = "text/javascript";
                        if (path.endsWith(".css")) {
                            contentType = "text/css";
                        } else if (path.endsWith(".woff2")) {
                            contentType = "font/woff2";
                        }
                        if (path.endsWith(".js")) {
                            bytes = new String(bytes, StandardCharsets.UTF_8).replaceAll("\\?version=[^\"']+", "").getBytes(StandardCharsets.UTF_8);
                        }
                        route.fulfill(new Route.FulfillOptions().setContentType(contentType).setBodyBytes(bytes));
                    } catch (Exception exception) {
                        throw new IllegalStateException(exception);
                    }
                }
            });
            page.navigate("http://localhost/");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-mode-0")).isVisible();
            for (String resource : List.of("static/vendor/bootstrap/dist/css/bootstrap.min.css", "static/css/colors.css", "static/css/style.css", "static/css/overrides.css")) {
                try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
                    page.addStyleTag(new Page.AddStyleTagOptions().setContent(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
                }
            }
            page.addStyleTag(new Page.AddStyleTagOptions().setUrl("http://localhost/vendor/@flaticon/flaticon-uicons/css/regular/rounded.css"));
            page.evaluate("() => document.fonts.ready");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-dss-client-panel #es-dss-client-mode-0")).isVisible();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-add-cancel")).isHidden();
            assertThat(page.locator("#es-dss-client-add-cancel").isDisabled()).isTrue();
            assertThat(page.locator("#es-id-dss-client-connected-list").isVisible()).isEqualTo(deviceCount > 1);
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-documents")).isHidden();
            com.microsoft.playwright.options.BoundingBox stepper = page.locator("#es-dss-client-stepper").boundingBox();
            com.microsoft.playwright.options.BoundingBox surface = page.locator("#es-nexu-process-surface").boundingBox();
            assertThat(surface.y - stepper.y - stepper.height).as("No unused documents area above mode selection").isLessThanOrEqualTo(25);
            com.microsoft.playwright.options.BoundingBox heading = page.locator("#es-id-dss-client-panel-title").boundingBox();
            assertThat(heading.y - surface.y).as("Mode controls start at the top of the panel").isLessThanOrEqualTo(25);
            com.microsoft.playwright.options.BoundingBox choice = page.locator("#es-dss-client-mode-choice").boundingBox();
            com.microsoft.playwright.options.BoundingBox refresh = page.locator("#es-dss-client-modes-refresh").boundingBox();
            com.microsoft.playwright.options.BoundingBox add = page.locator("#es-dss-client-add-button").boundingBox();
            if (width > 576) {
                assertThat(Math.abs(add.y + add.height / 2 - refresh.y - refresh.height / 2)).isLessThan(2);
                com.microsoft.playwright.options.BoundingBox manage = page.locator("#es-dss-client-manage-button").boundingBox();
                assertThat(Math.abs(add.y + add.height / 2 - manage.y - manage.height / 2)).isLessThan(2);
                assertThat(add.x + add.width).isLessThan(manage.x);
                assertThat(manage.x + manage.width).isLessThan(refresh.x);
            } else {
                assertThat(refresh.y).isGreaterThanOrEqualTo(add.y);
            }
            assertThat(page.locator(".dss-client-mode").evaluateAll("elements => elements.map(element => element.value)"))
                    .isEqualTo(List.of("opensc", "mode", "unavailable"));
            assertThat(page.locator("#es-dss-client-software-modes").boundingBox().y)
                    .isGreaterThan(page.locator("#es-dss-client-hardware-modes").boundingBox().y);
            assertThat(choice.width).isLessThanOrEqualTo(width);
            assertThat(page.locator("#es-id-dss-client-panel").evaluate("element => element.scrollWidth <= element.clientWidth")).isEqualTo(true);
            if (deviceCount == 1) {
                java.nio.file.Path artifacts = java.nio.file.Path.of("target/playwright-artifacts/dss-client-modes");
                java.nio.file.Files.createDirectories(artifacts);
                page.screenshot(new Page.ScreenshotOptions().setPath(artifacts.resolve(width + ".png")).setFullPage(true));
            }
            com.microsoft.playwright.options.BoundingBox actions = page.locator("#es-nexu-process-actions").boundingBox();
            com.microsoft.playwright.options.BoundingBox continueButton = page.locator("#es-id-dss-client-sign-button").boundingBox();
            com.microsoft.playwright.options.BoundingBox backButton = page.locator("#es-nexu-process-actions .btn-secondary").boundingBox();
            double paddingLeft = ((Number) page.locator("#es-nexu-process-actions").evaluate("element => parseFloat(getComputedStyle(element).paddingLeft)")).doubleValue();
            double paddingRight = ((Number) page.locator("#es-nexu-process-actions").evaluate("element => parseFloat(getComputedStyle(element).paddingRight)")).doubleValue();
            if (width > 576) {
                assertThat(continueButton.x + continueButton.width).isCloseTo(actions.x + actions.width - paddingRight, org.assertj.core.data.Offset.offset(1.0));
                assertThat(backButton.x).isLessThan(continueButton.x);
            } else {
                assertThat(continueButton.width).isCloseTo(actions.width - paddingLeft - paddingRight, org.assertj.core.data.Offset.offset(1.0));
                assertThat(continueButton.y).isLessThan(backButton.y);
            }
            assertThat(discoveries.get()).isEqualTo(1);
            assertThat(page.evaluate("window.starts")).isEqualTo(0);
            assertThat(page.locator("#es-dss-client-mode-0").locator("..").textContent()).contains("<script>");
            assertThat(page.locator(".dss-client-mode:checked").count()).isZero();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-dss-client-sign-button")).isDisabled();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-dss-client-panel-description")).isHidden();
            assertThat(page.locator("#es-id-dss-client-panel-title").textContent()).isEqualTo("Choisir le dispositif de signature");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-mode-2")).isDisabled();
            page.locator("#es-dss-client-mode-0").check();
            String previousCorrelation = "";
            for (int click = 0; click < 2; click++) {
                management.set(null);
                page.locator("#es-dss-client-manage-button").click();
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-manage-button")).isDisabled();
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-add-button")).isDisabled();
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-dss-client-sign-button")).isDisabled();
                assertThat(management.get()).isNotNull();
                String body = management.get().request().postData();
                String correlation = body.replaceFirst(".*manageCorrelationId=([^&]+).*", "$1");
                assertThat(correlation).matches("[0-9a-f-]{36}").isNotEqualTo(previousCorrelation);
                previousCorrelation = correlation;
                WebContext manageContext = webContext();
                manageContext.setVariables(Map.of("deviceId", "device", "protocolState", "COMPATIBLE", "manageCorrelationId", java.util.UUID.randomUUID().toString(), "manageMessage", "dssclient.manage.opened"));
                String response = render("fragments/signatures/dss-client-modes", manageContext, "#es-dss-client-manage")
                        .selectFirst("#es-dss-client-manage").outerHtml();
                management.get().fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(response));
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-manage [role=status]"))
                        .hasText("La fenêtre de gestion des certificats a été ouverte sur votre poste.");
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-manage-button")).isEnabled();
                assertThat(discoveries.get()).isEqualTo(1);
            }
            page.locator("#es-dss-client-modes-refresh").click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-manage-button")).isEnabled();
            assertThat(discoveries.get()).isEqualTo(2);
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-dss-client-sign-button")).isEnabled();
            page.locator("#es-dss-client-modes-refresh").click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-mode-0")).isChecked();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-dss-client-sign-button")).isEnabled();
            page.locator("#es-dss-client-mode-1").check();
            assertThat(page.locator(".dss-client-mode:checked").count()).isEqualTo(1);
            assertThat(page.locator("#es-dss-client-mode-0").isChecked()).isFalse();
            page.locator("#es-dss-client-mode-0").check();
            page.locator("#es-id-dss-client-sign-button").click();
            assertThat(page.evaluate("window.starts")).isEqualTo(1);
            page.locator("#es-dss-client-add-button").click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-add-button")).isDisabled();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-add-cancel")).isVisible();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-manage-button")).isDisabled();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-dss-client-sign-button")).isDisabled();
            page.locator("#es-dss-client-add-cancel").click();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-add-button")).isEnabled();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-add-cancel")).isHidden();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-mode-0")).isChecked();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-dss-client-sign-button")).isEnabled();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-add-error")).isVisible();
            com.microsoft.playwright.options.BoundingBox addButton = page.locator("#es-dss-client-add-button").boundingBox();
            assertThat(page.locator("#es-dss-client-add-error").boundingBox().y).isGreaterThanOrEqualTo(addButton.y + addButton.height);
            assertThat(page.locator("#es-dss-client-modes [role=alert]").count()).isEqualTo(1);
            assertThat(cancellations).hasSize(1);
            assertThat(cancellations.getFirst()).contains("deviceId=device", "addCorrelationId=11111111-1111-1111-1111-111111111111");
            assertThat(page.evaluate("window.starts")).isEqualTo(1);
            assertCompactFrameDuringTheWholeSession(page);
            assertTerminalWebResults(page);
            page.reload();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-mode-0")).isChecked();
            assertThat(page.evaluate("window.starts")).isEqualTo(0);
            page.navigate("http://localhost/nexu-sign/start?ids=1");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-mode-0")).isChecked();
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-dss-client-sign-button")).isEnabled();
            assertThat(page.evaluate("window.starts")).isEqualTo(0);
            assertTerminalWebResults(page);
            if (deviceCount > 1) {
                page.locator(".dss-client-device[value='device1']").check();
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-modes")).hasAttribute("data-device-id", "device1");
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-dss-client-sign-button")).isDisabled();
                assertThat(page.locator(".dss-client-mode:checked").count()).isZero();
            }
            for (String savedMode : List.of("unavailable", "removed-mode")) {
                page.evaluate("mode => localStorage.setItem('esup-signature.local-mode.test-user.device', mode)", savedMode);
                page.reload();
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-mode-0")).isVisible();
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-id-dss-client-sign-button")).isDisabled();
                assertThat(page.locator(".dss-client-mode:checked").count()).isZero();
            }
            assertThat(errors).isEmpty();
        }
    }

    private void assertTerminalWebResults(Page page) {
        for (String status : List.of("FAILED", "PARTIALLY_SUCCEEDED", "CANCELLED", "UNKNOWN")) {
            page.evaluate("""
                    status => {
                        processUi.setProcessState('error');
                        processUi.showDssClientResult({signatureStatus: status});
                    }
                    """, status);
            String key = "failed";
            if ("PARTIALLY_SUCCEEDED".equals(status)) {
                key = "partial";
            } else if ("CANCELLED".equals(status)) {
                key = "cancelled";
            } else if ("UNKNOWN".equals(status)) {
                key = "unknown";
            }
            assertThat(page.locator("#es-id-error-text").innerText())
                    .isEqualTo(RgaaLotOneTestSupport.translatedMessage("dssclient.result." + key));
            assertThat(page.locator("#es-id-error-description").innerText())
                    .contains("Vérifiez l’état des documents").doesNotContain("Aucune signature");
            if ("PARTIALLY_SUCCEEDED".equals(status) || "UNKNOWN".equals(status)) {
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-nexu-process-retry")).isHidden();
            } else {
                com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-nexu-process-retry")).isVisible();
            }
        }
        page.evaluate("() => {processUi.setProcessState('choose-client'); processUi.updateDssClientContinue();}");
    }

    private void assertCompactFrameDuringTheWholeSession(Page page) throws Exception {
        com.microsoft.playwright.options.BoundingBox initial = page.locator("#es-id-nexu-process-modal .modal-content").boundingBox();
        page.locator("#es-id-nexu-process-modal").evaluate("element => element.classList.remove('show')");
        assertThat(page.locator("#es-id-nexu-process-modal .modal-dialog")
                .evaluate("element => getComputedStyle(element).transform")).isEqualTo("none");
        assertThat(page.locator("#es-id-nexu-process-modal .modal-dialog")
                .evaluate("element => getComputedStyle(element).transitionDuration")).isEqualTo("0s");
        page.locator("#es-id-nexu-process-modal").evaluate("element => element.classList.add('show')");
        assertThat(page.locator("#es-id-nexu-process-modal .modal-dialog")
                .evaluate("element => getComputedStyle(element).transform")).isEqualTo("none");
        if (page.viewportSize().width >= 992) {
            assertThat(initial.x + initial.width / 2).isCloseTo(page.viewportSize().width / 2.0,
                    org.assertj.core.data.Offset.offset(1.0));
        }
        for (String phase : List.of("documents_review", "unlocking", "certificate_selection", "ready_to_sign", "preparing", "signing", "finalizing")) {
            page.evaluate("""
                    html => {
                        document.getElementById('es-dss-client-documents').outerHTML = html;
                        processUi.setProcessState('active');
                        document.getElementById('es-dss-client-status').dispatchEvent(new CustomEvent('htmx:after:swap', {bubbles: true}));
                    }
                    """, documents(phase));
            if (page.viewportSize().width >= 992) {
                if ("finalizing".equals(phase)) {
                    page.waitForFunction("() => Math.abs(document.querySelector('#es-id-nexu-process-modal .modal-content').getBoundingClientRect().x - " + initial.x + ") < 1");
                } else {
                    page.waitForFunction("() => document.querySelector('#es-id-nexu-process-modal .modal-dialog').getBoundingClientRect().x < 40");
                }
            }
            assertFrameFitsViewport(page, initial);
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-dss-client-manage-button")).isDisabled();
            assertThat(page.locator("#es-dss-client-status").getAttribute("data-phase")).isEqualTo(phase);
            assertThat(page.locator("#es-dss-client-steps").count()).isZero();
            assertThat(page.locator("#es-dss-client-document-list").isVisible()).isTrue();
        }
        page.locator("#es-dss-client-documents").evaluate("element => element.replaceChildren()");
        for (String state : List.of("error", "success", "choose-client", "dss-unavailable")) {
            page.evaluate("() => processUi.setProcessState('active')");
            if (page.viewportSize().width >= 992) {
                page.waitForFunction("() => document.querySelector('#es-id-nexu-process-modal .modal-dialog').getBoundingClientRect().x < 40");
            }
            page.evaluate("state => processUi.setProcessState(state)", state);
            if (page.viewportSize().width >= 992) {
                page.waitForFunction("() => Math.abs(document.querySelector('#es-id-nexu-process-modal .modal-content').getBoundingClientRect().x - " + initial.x + ") < 1");
            }
            assertFrameFitsViewport(page, initial);
        }
        page.emulateMedia(new Page.EmulateMediaOptions().setReducedMotion(com.microsoft.playwright.options.ReducedMotion.REDUCE));
        assertThat(page.locator("#es-id-nexu-process-modal .modal-dialog")
                .evaluate("element => getComputedStyle(element).transitionDuration")).isEqualTo("0s");
    }

    private void assertFrameFitsViewport(Page page, com.microsoft.playwright.options.BoundingBox initial) {
        com.microsoft.playwright.options.BoundingBox current = page.locator("#es-id-nexu-process-modal .modal-content").boundingBox();
        org.assertj.core.data.Offset<Double> tolerance = org.assertj.core.data.Offset.offset(1.0);
        assertThat(current.y).isGreaterThanOrEqualTo(0);
        assertThat(current.width).isCloseTo(initial.width, tolerance);
        assertThat(current.y + current.height).isLessThanOrEqualTo(page.viewportSize().height + 1.0);
        com.microsoft.playwright.options.BoundingBox actions = page.locator("#es-nexu-process-actions").boundingBox();
        assertThat(actions.y + actions.height).isLessThanOrEqualTo(current.y + current.height);
    }

    private String documents(String phase) {
        org.esupportail.esupsignature.dssclient.service.DssClientSignatureService.PreparedDocuments preparedDocuments =
                org.mockito.Mockito.mock(org.esupportail.esupsignature.dssclient.service.DssClientSignatureService.PreparedDocuments.class);
        org.mockito.Mockito.when(preparedDocuments.getDocuments()).thenReturn(List.of(List.of(
                new org.esupportail.esupsignature.dssclient.dto.DssClientDocumentDto("document.pdf", "a".repeat(64)))));
        org.mockito.Mockito.when(preparedDocuments.getSignatureCount()).thenReturn(1);
        org.mockito.Mockito.when(preparedDocuments.getFileCount()).thenReturn(1);
        WebContext context = webContext();
        context.setVariables(Map.of("preparedDocuments", preparedDocuments, "deviceId", "device", "ids", List.of(1L),
                "preparationId", "attempt", "completedSignatureCount", 0,
                "workflow", Map.of("phase", phase, "deadlineEpochMs", 0L),
                "finalizedDocuments", 0, "totalDocuments", 1, "finalizationPercent", 0));
        return render("fragments/signatures/dss-client-documents", context, "#es-dss-client-documents")
                .selectFirst("#es-dss-client-documents").outerHtml();
    }

    @Test
    void incompatibleClientDisplaysAnExplicitErrorWithoutModeOrAdditionControls() throws Exception {
        org.jsoup.nodes.Document document = org.jsoup.Jsoup.parse(modes("INCOMPATIBLE"));
        assertThat(document.select(".dss-client-mode, #es-dss-client-add-form")).isEmpty();
        assertThat(document.selectFirst("#es-dss-client-manage-button").hasAttr("disabled")).isTrue();
        assertThat(document.selectFirst("[role=alert]").text()).contains("local-signing-v1");
    }

    private WebContext webContext() {
        MockServletContext servletContext = new MockServletContext();
        return new WebContext(JakartaServletWebApplication.buildApplication(servletContext).buildExchange(
                new MockHttpServletRequest(servletContext), new MockHttpServletResponse()), Locale.FRENCH);
    }

    private String standalonePage() throws Exception {
        org.jsoup.nodes.Element body;
        try (InputStream input = getClass().getClassLoader().getResourceAsStream("templates/user/signrequests/nexu-signature-process.html")) {
            body = org.jsoup.Jsoup.parse(new String(input.readAllBytes(), StandardCharsets.UTF_8)).body().empty();
        }
        org.thymeleaf.spring6.SpringTemplateEngine engine = new org.thymeleaf.spring6.SpringTemplateEngine();
        engine.setTemplateResolver(new org.thymeleaf.templateresolver.StringTemplateResolver());
        org.thymeleaf.context.Context context = new org.thymeleaf.context.Context(Locale.FRENCH);
        context.setVariable("user", Map.of("id", "test-user"));
        org.jsoup.nodes.Document document = org.jsoup.Jsoup.parse(engine.process(body.outerHtml(), context));
        document.head().appendElement("meta").attr("charset", "UTF-8");
        for (String resource : List.of("/vendor/bootstrap/dist/css/bootstrap.min.css", "/css/colors.css", "/css/style.css", "/css/overrides.css")) {
            document.head().appendElement("link").attr("rel", "stylesheet").attr("href", resource);
        }
        org.jsoup.nodes.Document modal = org.jsoup.Jsoup.parse(signatureModal());
        document.body().appendChild(modal.selectFirst("#es-id-dss-client-device-template"));
        document.body().appendElement("div").attr("id", "es-nexu-page-panel")
                .appendChild(modal.selectFirst(".js-nexu-process"));
        document.body().appendElement("script").attr("type", "module").attr("src", "/test.js");
        return document.outerHtml();
    }

    private String signatureModal() {
        WebContext context = webContext();
        context.setVariables(Map.of("ids", List.of(1L), "urlProfil", "user", "rootUrl", "http://localhost",
                "hasRegisteredDssClient", true, "dssClientDevices", List.of(), "legacyNexuEnabled", false));
        org.jsoup.nodes.Document process = render("user/signrequests/includes/modals/nexu-process-content", context,
                ".js-nexu-process", "#es-id-dss-client-device-template");
        // Preserve whitespace in the unused documents container: :empty must not control its visibility.
        process.selectFirst("#es-dss-client-documents").text(" ");
        String content = process.selectFirst("#es-id-dss-client-device-template").outerHtml()
                + process.selectFirst(".js-nexu-process").outerHtml();
        org.jsoup.nodes.Element modal = render("user/signrequests/includes/modals/show-modals", context, "#es-id-nexu-process-modal")
                .selectFirst("#es-id-nexu-process-modal");
        modal.addClass("show d-block");
        modal.removeAttr("aria-hidden");
        modal.selectFirst("#es-id-nexu-process-modal-loading").addClass("d-none");
        modal.selectFirst("#es-id-nexu-process-modal-content").html(content);
        return modal.outerHtml();
    }

    private String modes(String protocolState) throws Exception {
        return modes(protocolState, null);
    }

    private String modes(String protocolState, String modesError) throws Exception {
        return modes(protocolState, modesError, "device");
    }

    private String modes(String protocolState, String modesError, String deviceId) throws Exception {
        WebContext context = webContext();
        context.setVariable("modesError", modesError);
        context.setVariables(Map.of("deviceId", deviceId, "protocolState", protocolState,
                "addCorrelationId", "11111111-1111-1111-1111-111111111111"));
        if ("COMPATIBLE".equals(protocolState)) {
            context.setVariable("inventory", new ObjectMapper().readTree("""
                    {"inventoryId":"inventory","canAddPkcs12":true,"modes":[
                    {"modeId":"mode","kind":"PKCS12","displayName":"P12 <script>","availability":"AVAILABLE"},
                    {"modeId":"opensc","kind":"OPENSC","displayName":"OpenSC","availability":"REQUIRES_INTERACTION"},
                    {"modeId":"unavailable","kind":"PKCS12","displayName":"Indisponible","availability":"UNAVAILABLE"}]}
                    """));
        }
        return render("fragments/signatures/dss-client-modes", context, "#es-dss-client-modes")
                .selectFirst("#es-dss-client-modes").outerHtml();
    }
}
