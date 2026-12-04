package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.*;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RecipientLayersBrowserIT {
    @Test
    void hoveringRecipientsSelectsTheirActionsAndLegacyStepsRemainShared() {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             Page page = browser.newPage()) {
            List<String> errors = new ArrayList<>();
            page.onPageError(error -> {
                errors.add(error);
                page.evaluate("() => window.moduleFailed = true");
            });
            page.route("http://signature.test/**", route -> {
                String path = java.net.URI.create(route.request().url()).getPath();
                if (path.equals("/")) {
                    route.fulfill(new Route.FulfillOptions().setContentType("text/html").setBody(fixture()));
                    return;
                }
                String resource = "static" + path;
                if (path.equals("/bootstrap.css")) {
                    resource = "static/vendor/bootstrap/dist/css/bootstrap.min.css";
                }
                String contentType = "text/javascript";
                if (path.endsWith(".css")) {
                    contentType = "text/css";
                }
                try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource)) {
                    assertNotNull(input, resource);
                    route.fulfill(new Route.FulfillOptions().setContentType(contentType)
                            .setBody(new String(input.readAllBytes(), StandardCharsets.UTF_8)));
                } catch (Exception exception) {
                    throw new IllegalStateException(exception);
                }
            });
            page.navigate("http://signature.test/");
            page.waitForFunction("() => window.ready === true || window.moduleFailed === true");
            assertEquals(List.of(), errors);
            page.locator("#es-outside").hover();
            page.waitForFunction("() => window.highlighted.length === 0");
            String initialBorder = (String) page.locator("#es-alice").evaluate("element => getComputedStyle(element).borderTopColor");
            assertEquals("1px", page.locator("#es-alice").evaluate("element => getComputedStyle(element).borderTopWidth"));
            assertEquals("solid", page.locator("#es-alice").evaluate("element => getComputedStyle(element).borderTopStyle"));
            String initialBackground = (String) page.locator("#es-step-content").evaluate("element => getComputedStyle(element).backgroundColor");
            page.locator("#es-step-heading").hover();
            page.waitForFunction("() => JSON.stringify(window.highlighted) === '[\"alice\",\"bob\"]'");
            assertTrue(page.locator("#es-step-content").getAttribute("class").contains("bg-primary-subtle"));
            assertNotEquals(initialBackground, page.locator("#es-step-content").evaluate("element => getComputedStyle(element).backgroundColor"));
            page.locator("#es-alice").hover();
            page.waitForFunction("() => JSON.stringify(window.highlighted) === '[\"alice\"]'");
            assertTrue(page.locator("#es-alice").getAttribute("class").contains("bg-primary"));
            assertTrue(page.locator("#es-alice").getAttribute("class").contains("bg-opacity-25"));
            assertNotEquals(page.locator("#es-step-content").evaluate("element => getComputedStyle(element).backgroundColor"),
                    page.locator("#es-alice").evaluate("element => getComputedStyle(element).backgroundColor"));
            assertEquals(initialBorder, page.locator("#es-alice").evaluate("element => getComputedStyle(element).borderTopColor"));
            assertEquals("1px", page.locator("#es-alice").evaluate("element => getComputedStyle(element).borderTopWidth"));
            assertTrue(page.locator("#es-step-content").getAttribute("class").contains("bg-primary-subtle"));
            page.locator("#es-bob").hover();
            page.waitForFunction("() => JSON.stringify(window.highlighted) === '[\"bob\"]'");
            assertTrue(page.locator("#es-alice").getAttribute("class").contains("bg-body-tertiary"));
            assertFalse(page.locator("#es-alice").getAttribute("class").contains("bg-opacity-25"));
            assertEquals(initialBorder, page.locator("#es-alice").evaluate("element => getComputedStyle(element).borderTopColor"));
            assertTrue(page.locator("#es-bob").getAttribute("class").contains("bg-primary"));
            page.locator("#es-outside").hover();
            page.waitForFunction("() => window.highlighted.length === 0");
            assertFalse(page.locator("#es-step-content").getAttribute("class").contains("bg-primary-subtle"));
            assertEquals(initialBackground, page.locator("#es-step-content").evaluate("element => getComputedStyle(element).backgroundColor"));
            page.evaluate("() => { window.groups = {legacy: {name: 'layer_12'}}; }");
            page.locator("#es-alice").hover();
            page.waitForFunction("() => JSON.stringify(window.highlighted) === '[\"legacy\"]'");
            page.locator("#es-bob").hover();
            page.waitForFunction("() => JSON.stringify(window.highlighted) === '[\"legacy\"]'");
            assertEquals(160, page.evaluate("""
                    () => {
                        window.testBackdrop();
                        return document.querySelector('.es-layer-backdrop').getAnimations()[0].effect.getTiming().duration;
                    }
                    """));
            page.waitForFunction("() => document.querySelector('.es-layer-backdrop').getAnimations().length === 0");
            assertEquals("1", page.locator(".es-layer-backdrop").evaluate("element => getComputedStyle(element).opacity"));
            assertEquals("0", page.evaluate("""
                    () => {
                        window.backdropHighlighter.clearHighlights();
                        const animation = document.querySelector('.es-layer-backdrop').getAnimations()[0];
                        return animation.effect.getKeyframes().at(-1).opacity;
                    }
                    """));
            page.waitForFunction("() => document.querySelector('.es-layer-backdrop') === null");
            page.emulateMedia(new Page.EmulateMediaOptions().setReducedMotion(com.microsoft.playwright.options.ReducedMotion.REDUCE));
            page.evaluate("() => window.testBackdrop()");
            assertEquals(0, page.locator(".es-layer-backdrop").evaluate("element => element.getAnimations().length"));
            page.evaluate("() => window.backdropHighlighter.clearHighlights()");
            assertEquals(0, page.locator(".es-layer-backdrop").count());
            assertEquals("undefined", page.evaluate("typeof window.jQuery"));
            assertEquals("undefined", page.evaluate("typeof window.$"));
            assertEquals(List.of(), errors);
        }
    }

    private String fixture() {
        String layerQuery;
        try (InputStream input = getClass().getClassLoader().getResourceAsStream("static/js/modules/utils/PdfViewer.js")) {
            assertNotNull(input);
            String source = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("PdfLayerController\\.js([^\"]*)").matcher(source);
            assertTrue(matcher.find());
            layerQuery = matcher.group(1);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        return """
                <!doctype html><html><head><link rel='stylesheet' href='/bootstrap.css'><link rel='stylesheet' href='/css/overrides.css'></head><body>
                <div id='es-step' class='toggle-layer-div' data-layer-id='layer_12' data-step='1'>
                  <div id='es-step-content' class='es-step-vertical-content'><p id='es-step-heading'>Step</p><ul><li id='es-alice' class='es-recipient-layer border bg-body-tertiary' data-layer-id='layer_12' data-step='1' data-recipient-id='1'>Alice</li>
                  <li id='es-bob' class='es-recipient-layer border bg-body-tertiary' data-layer-id='layer_12' data-step='1' data-recipient-id='2'>Bob</li></ul>
                </div></div><button id='es-outside'>Outside</button>
                <div id='es-pdf-page' class='es-pdf-page'><div class='page' style='position:relative;width:400px;height:400px'>
                <div class='annotationLayer'><section data-annotation-id='alice' style='width:80px;height:40px'></section></div></div></div>
                <script type='module'>
                import {PdfViewer} from '/js/modules/utils/PdfViewer.js';
                import {LayerHighlighter} from '/js/modules/utils/pdf/LayerHighlighter.js__LAYER_QUERY__';
                import {PdfLayerController} from '/js/modules/utils/pdf/PdfLayerController.js__LAYER_QUERY__';
                window.highlighted = [];
                window.groups = {
                  alice: {name: 'layer_12_recipients_1_action_aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa'},
                  bob: {name: 'layer_12_recipients_2_action_bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb'}
                };
                const viewer = Object.create(PdfViewer.prototype);
                Object.assign(viewer, {
                  pdfDoc: {},
                  highlighter: {clearHighlights: () => window.highlighted = [],
                    highlightLayer: async id => window.highlighted.push(id)},
                  navigationController: {getWorkspaceElement: () => null},
                  handPanController: {initHandPan() {}}, adjustZoom() {}, observeWorkspaceWidth() {}
                });
                viewer.layerController = new PdfLayerController(viewer);
                // PDF.js exposes its optional content config as an iterable map.
                viewer._optionalContentConfigPromise = Promise.resolve({
                  *[Symbol.iterator]() { yield* Object.entries(window.groups); }
                });
                viewer.initListeners();
                window.backdropHighlighter = new LayerHighlighter({pdfDiv: document.body});
                window.testBackdrop = () => {
                    backdropHighlighter.highlightedAnnotationIds.set('alice', ['alice']);
                    backdropHighlighter.updatePageBackdrop(document.querySelector('#es-pdf-page'));
                };
                window.ready = true;
                </script></body></html>
                """.replace("__LAYER_QUERY__", layerQuery);
    }
}
