package org.esupportail.esupsignature.playwright;

import com.microsoft.playwright.BrowserContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Route;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;

class VisibleFocusIT {
    private static Playwright playwright;
    private static Browser browser;

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    static void closeBrowser() {
        try {
            if (browser != null) browser.close();
        } finally {
            if (playwright != null) playwright.close();
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {320, 1920})
    void applicationStylesKeepKeyboardEffectsWithoutAddingOutlineOrRecoloringSelectedRadio(int width) {
        try (BrowserContext browserContext = browser.newContext()) {
            Page page = browserContext.newPage();
            ResourceBundle messages = ResourceBundle.getBundle("i18n.messages", Locale.ROOT);
            page.setViewportSize(width, 900);
            page.route("http://focus.test/**", route -> {
                String path = URI.create(route.request().url()).getPath();
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody("""
                            <!doctype html><html lang="fr"><head>
                            <link rel="stylesheet" href="/bootstrap.css"><link rel="stylesheet" href="/css/app.css">
                            </head><body class="p-4">
                            <button id="es-focus-filter" class="btn btn-sm bg-primary-subtle text-primary" aria-pressed="false">%s</button>
                            <button id="es-focus-tab" class="btn active btn-light" role="tab" aria-selected="true">%s</button>
                            <nav class="es-footer-light-links"><a id="es-focus-footer" class="es-footer-light-link" href="#">%s</a></nav>
                            <nav class="nav nav-tabs"><a id="es-focus-document" class="nav-link" href="#">%s</a></nav>
                            <details id="es-focus-extra-options" class="overflow-hidden"><summary id="es-focus-summary">%s</summary></details>
                            <div id="es-focus-mode" class="es-signature-mode-choice active">
                            <input id="es-focus-radio" type="radio" name="certType" checked><label for="es-focus-radio">%s</label>
                            </div>
                            <div id="es-focus-scroll" tabindex="0" class="overflow-auto border rounded-3" style="height:80px">
                            <div id="es-focus-content" style="height:200px">%s</div></div>
                            </body></html>
                            """.formatted(messages.getString("common.value.all"), messages.getString("common.label.documents"),
                            messages.getString("nav.home"), messages.getString("common.label.documents"),
                            messages.getString("signModal.options"),
                            messages.getString("common.action.sign"), messages.getString("common.label.documents"))));
                    return;
                }
                String resource = "static" + path;
                if (path.equals("/bootstrap.css")) {
                    resource = "static/vendor/bootstrap/dist/css/bootstrap.min.css";
                }
                ClassPathResource file = new ClassPathResource(resource);
                if (!file.exists()) {
                    route.fulfill(new Route.FulfillOptions().setStatus(404));
                    return;
                }
                try {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/css")
                            .setBody(file.getContentAsString(StandardCharsets.UTF_8)));
                } catch (IOException exception) {
                    throw new UncheckedIOException(exception);
                }
            });
            page.navigate("http://focus.test/");
            Object selectedBackground = page.locator("#es-focus-mode").evaluate("element => getComputedStyle(element).backgroundColor");
            for (String id : new String[]{"es-focus-filter", "es-focus-tab", "es-focus-footer", "es-focus-document",
                    "es-focus-summary", "es-focus-radio", "es-focus-scroll"}) {
                page.keyboard().press("Tab");
                assertThat(page.evaluate("() => document.activeElement.id")).isEqualTo(id);
                assertThat(page.locator("#" + id).evaluate("element => getComputedStyle(element).outlineWidth"))
                        .as(id).isEqualTo("0px");
                if (id.equals("es-focus-radio")) {
                    com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-focus-radio")).isChecked();
                    assertThat(page.locator("#es-focus-mode").evaluate("element => getComputedStyle(element).backgroundColor"))
                            .isEqualTo(selectedBackground);
                } else {
                    ObjectNode proof = AccessibilityAuditProbes.focusAppearance(page);
                    assertThat(proof.path("complete").asBoolean()).as(id).isTrue();
                    assertThat(proof.path("suspect").asBoolean()).as(id + ": " + proof).isFalse();
                }
            }
            assertThat(page.locator("#es-focus-filter").getAttribute("aria-pressed")).isEqualTo("false");
            assertThat(page.locator("#es-focus-tab").getAttribute("aria-selected")).isEqualTo("true");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-focus-radio")).isChecked();
            assertThat(page.locator("#es-focus-extra-options").evaluate("element => element.open")).isEqualTo(false);
            assertThat(page.locator("#es-focus-scroll").evaluate("element => getComputedStyle(element).boxShadow"))
                    .asString().contains("inset");
            page.evaluate("""
                    () => {
                        const spacer = document.createElement('div');
                        spacer.id = 'es-focus-spacer';
                        spacer.style.height = '3000px';
                        document.body.prepend(spacer);
                        const footer = document.querySelector('.es-footer-light-links');
                        footer.classList.add('fixed-bottom', 'bg-body', 'p-3');
                        document.body.append(footer);
                        document.getElementById('es-focus-footer').focus({preventScroll: true});
                        window.scrollTo({top: 1800, behavior: 'smooth'});
                    }
                    """);
            ObjectNode footerProof = AccessibilityAuditProbes.focusAppearance(page);
            assertThat(footerProof.path("complete").asBoolean()).isTrue();
            assertThat(footerProof.path("suspect").asBoolean()).as(footerProof.toString()).isFalse();
            double scrollTop = ((Number) page.evaluate("() => window.scrollY")).doubleValue();
            page.evaluate("() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)))");
            assertThat(((Number) page.evaluate("() => window.scrollY")).doubleValue()).isEqualTo(scrollTop);
            page.locator(".es-footer-light-links").evaluate("element => element.animate([{transform:'translateY(-140px)'}, {transform:'translateY(0)'}], {duration:250, fill:'forwards'})");
            ObjectNode movingFooterProof = AccessibilityAuditProbes.focusAppearance(page);
            assertThat(movingFooterProof.path("complete").asBoolean()).isTrue();
            assertThat(movingFooterProof.path("suspect").asBoolean()).as(movingFooterProof.toString()).isFalse();
            page.evaluate("""
                    () => {
                        const pdf = document.createElement('div');
                        pdf.id = 'es-id-pdf';
                        pdf.tabIndex = 0;
                        pdf.style.width = '200px';
                        const pdfPage = document.createElement('div');
                        pdfPage.id = 'es-focus-pdf-page';
                        pdfPage.className = 'page';
                        const canvas = document.createElement('canvas');
                        canvas.width = 200;
                        canvas.height = 200;
                        const context = canvas.getContext('2d');
                        context.fillStyle = 'white';
                        context.fillRect(0, 0, 200, 200);
                        pdfPage.append(canvas);
                        pdf.append(pdfPage);
                        document.body.prepend(pdf);
                    }
                    """);
            page.locator("#es-id-pdf").focus();
            ObjectNode pdfProof = AccessibilityAuditProbes.focusAppearance(page);
            assertThat(pdfProof.path("complete").asBoolean()).isTrue();
            assertThat(pdfProof.path("suspect").asBoolean()).as(pdfProof.toString()).isFalse();
        }
    }
}
