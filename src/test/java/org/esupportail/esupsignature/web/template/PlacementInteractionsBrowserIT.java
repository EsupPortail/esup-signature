package org.esupportail.esupsignature.web.template;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.BoundingBox;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlacementInteractionsBrowserIT {
    @Test
    void fractionalDropDefersHandleUpdatesOutsideResizeNotifications() throws Exception {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             Page page = browser.newPage(new Browser.NewPageOptions().setViewportSize(1536, 695).setDeviceScaleFactor(1.25))) {
            List<String> errors = new ArrayList<>();
            page.onPageError(errors::add);
            page.setContent("""
                <div id="es-test-document" style="position:relative;width:654px;height:1000px">
                    <div id="es-test-placement" class="es-cross es-watermark-width drop-sign"
                        style="position:absolute;left:40px;top:50px;width:123.75px;height:61.875px"></div>
                </div>
                """);
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(Files.readString(Path.of("target/classes/static/css/style.css"))));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent("""
                window.resizeErrors = [];
                window.resizeCallbackWrites = 0;
                window.resizeDeliveries = 0;
                window.addEventListener('error', event => { window.resizeErrors.push(event.message); });
                const NativeResizeObserver = window.ResizeObserver;
                window.ResizeObserver = class extends NativeResizeObserver {
                    constructor(callback) {
                        super((entries, observer) => {
                            const mutations = new MutationObserver(() => {});
                            mutations.observe(document.getElementById('es-test-placement'),
                                {subtree: true, attributes: true, childList: true});
                            try {
                                callback(entries, observer);
                                window.resizeDeliveries++;
                                window.resizeCallbackWrites += mutations.takeRecords().length;
                            } finally {
                                mutations.disconnect();
                            }
                        });
                    }
                };
                """));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(new ClassPathResource("static/vendor/konva/konva.min.js").getContentAsString(StandardCharsets.UTF_8)));
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(Files.readString(Path.of("target/classes/static/js/modules/utils/PlacementInteractions.js"))));
            page.evaluate("placementInteractions.resize(document.getElementById('es-test-placement'), {handles: 'e, s, se'})");
            page.waitForFunction("window.resizeDeliveries >= 1");
            page.evaluate("document.getElementById('es-test-placement').classList.add('es-cross-dropped')");
            page.waitForTimeout(150);
            page.evaluate("""
                () => {
                    const placement = document.getElementById('es-test-placement');
                    placement.style.width = '159.5px';
                    placement.style.height = '79.75px';
                }
                """);
            page.waitForFunction("window.resizeDeliveries >= 2");
            page.waitForFunction("""
                () => {
                    const stage = Konva.stages.find(stage => stage.container().parentElement.id === 'es-test-placement');
                    return stage.width() === 181.5 && stage.height() === 101.75;
                }
                """);
            assertEquals(1.25, ((Number) page.evaluate("devicePixelRatio")).doubleValue());
            assertEquals(0, ((Number) page.evaluate("window.resizeCallbackWrites")).intValue());
            assertEquals(List.of(), page.evaluate("window.resizeErrors"));
            page.evaluate("""
                async () => {
                    const placement = document.getElementById('es-test-placement');
                    placement.classList.add('es-resize-locked');
                    await Promise.resolve();
                    placementInteractions.resize(placement, 'destroy');
                }
                """);
            page.waitForTimeout(100);
            assertEquals(0, page.locator("#es-test-placement .es-placement-transformer").count());
            assertEquals(List.of(), errors);
            assertEquals(List.of(), page.evaluate("window.resizeErrors"));
        }
    }

    @Test
    void konvaPreservesPlacementPayloadDropLockResizeAndCleanup() throws Exception {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             Page page = browser.newPage()) {
            List<String> errors = new ArrayList<>();
            page.onPageError(errors::add);
            page.setContent("""
                    <div id="es-test-document" style="position:relative;width:600px;height:700px">
                      <div id="es-test-page" style="position:absolute;left:200px;top:100px;width:250px;height:400px"></div>
                      <div id="es-test-item" style="position:absolute;left:20px;top:20px;width:100px;height:60px"></div>
                    </div>
                    """);

            for (String asset : List.of("static/vendor/konva/konva.min.js")) {
                page.addScriptTag(new Page.AddScriptTagOptions().setContent(
                        new ClassPathResource(asset).getContentAsString(StandardCharsets.UTF_8)));
            }
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(Files.readString(
                    Path.of("target/classes/static/js/modules/utils/PlacementInteractions.js"))));
            page.addStyleTag(new Page.AddStyleTagOptions().setContent(Files.readString(
                    Path.of("target/classes/static/css/style.css"))));
            page.evaluate("""
                    () => {
                      window.drops = 0;
                      window.stops = 0;
                      placementInteractions.drop(document.getElementById('es-test-page'), {tolerance: 'touch', accept: '#es-test-item',
                        drop(event, ui) { drops++; ui.helper.setAttribute('page', '1'); }});
                      placementInteractions.drag(document.getElementById('es-test-item'), {containment: '#es-test-document', snap: '#es-test-page',
                        snapTolerance: 10, stop(event, ui) { stops++; window.placement = ui.position; }});
                      placementInteractions.resize(document.getElementById('es-test-item'), {handles: 'e, se', minWidth: 80, minHeight: 40,
                        containment: '#es-test-document', stop(event, ui) {
                          window.dimensions = ui.size; window.original = ui.originalSize;
                        }});
                    }
                    """);
            assertEquals(1, page.locator("#es-test-item > .es-placement-transformer").count());
            assertEquals(true, page.evaluate("""
                    () => {
                        const stage = Konva.stages.find(stage => stage.container().classList.contains('es-placement-transformer'));
                        const transformer = stage.findOne('Transformer');
                        const defaults = new Konva.Transformer();
                        const unchanged = ['anchorFill', 'anchorSize'].every(property => transformer[property]() === defaults[property]());
                        defaults.destroy();
                        return unchanged && transformer.borderStrokeWidth() === 2 && transformer.anchorStroke() === '#0d6efd'
                            && transformer.borderStroke() === '#0d6efd' && transformer.anchorCornerRadius() === transformer.anchorSize() / 2;
                    }
                    """));
            BoundingBox item = page.locator("#es-test-item").boundingBox();
            page.mouse().move(item.x + 20, item.y + 20);
            page.mouse().down();
            page.mouse().move(item.x + 195, item.y + 125, new com.microsoft.playwright.Mouse.MoveOptions().setSteps(8));
            page.mouse().up();
            assertEquals(1, ((Number) page.evaluate("drops")).intValue());
            assertEquals("1", page.locator("#es-test-item").getAttribute("page"));
            assertEquals(200, ((Number) page.evaluate("placement.left")).intValue());
            assertEquals(0, page.locator("[id^='es-placement-scene-']").count());

            BoundingBox handle = page.locator("#es-test-item > .es-placement-resizable-e").boundingBox();
            page.mouse().move(handle.x + handle.width / 2, handle.y + handle.height / 2);
            page.mouse().down();
            page.mouse().move(handle.x + handle.width / 2 + 50, handle.y + handle.height / 2,
                    new com.microsoft.playwright.Mouse.MoveOptions().setSteps(5));
            page.mouse().up();
            assertEquals(100, ((Number) page.evaluate("original.width")).intValue());
            assertTrue(((Number) page.evaluate("dimensions.width")).doubleValue() > 140);
            assertEquals(60, ((Number) page.evaluate("dimensions.height")).doubleValue(), 0.01);
            assertEquals(0, page.locator("[id^='es-placement-scene-']").count());

            page.evaluate("placementInteractions.drag(document.getElementById('es-test-item'), 'disable'); placementInteractions.resize(document.getElementById('es-test-item'), 'disable')");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-test-item > .es-placement-transformer")).isVisible();
            assertEquals(4, ((Number) page.evaluate("""
                    () => {
                        const stage = Konva.stages.find(stage => stage.container().classList.contains('es-placement-transformer'));
                        const border = stage.findOne('Transformer').findOne('.back');
                        let radius = 0;
                        border.sceneFunc().call(border, {
                            beginPath() {},
                            roundRect(x, y, width, height, value) { radius = value; },
                            fillStrokeShape() {}
                        }, border);
                        return radius;
                    }
                    """)).intValue());
            item = page.locator("#es-test-item").boundingBox();
            page.mouse().move(item.x + 20, item.y + 20);
            page.mouse().down();
            page.mouse().move(item.x + 60, item.y + 50);
            page.mouse().up();
            assertEquals(1, ((Number) page.evaluate("stops")).intValue());
            page.evaluate("placementInteractions.drag(document.getElementById('es-test-item'), 'destroy'); placementInteractions.resize(document.getElementById('es-test-item'), 'destroy')");
            assertEquals(0, page.locator(".es-placement-resizable-handle").count());
            assertEquals(0, page.locator(".es-placement-transformer").count());
            page.evaluate("""
                    Object.assign(document.getElementById('es-test-item').style, {width: '100px', height: '60px'}); placementInteractions.resize(document.getElementById('es-test-item'), {handles: 'e',
                      aspectRatio: true, minWidth: 80, minHeight: 40,
                      stop(event, ui) { window.dimensions = ui.size; }});
                    """);
            handle = page.locator("#es-test-item > .es-placement-resizable-e").boundingBox();
            page.mouse().move(handle.x + handle.width / 2, handle.y + handle.height / 2);
            page.mouse().down();
            page.mouse().move(handle.x + handle.width / 2 + 50, handle.y + handle.height / 2,
                    new com.microsoft.playwright.Mouse.MoveOptions().setSteps(5));
            page.mouse().up();
            assertEquals(100.0 / 60, ((Number) page.evaluate("dimensions.width / dimensions.height")).doubleValue(), 0.001);
            double expandedWidth = ((Number) page.evaluate("dimensions.width")).doubleValue();
            handle = page.locator("#es-test-item > .es-placement-resizable-e").boundingBox();
            page.mouse().move(handle.x + handle.width / 2, handle.y + handle.height / 2);
            page.mouse().down();
            page.mouse().move(handle.x - 200, handle.y + handle.height / 2);
            page.mouse().up();
            assertEquals(expandedWidth, ((Number) page.evaluate("dimensions.width")).doubleValue(), 0.01);
            assertEquals(0, page.locator("[id^='es-placement-scene-']").count());
            page.evaluate("""
                    () => {
                        const element = document.getElementById('es-test-item');
                        placementInteractions.resize(element, 'destroy'); placementInteractions.drag(element, {stop(event, ui) {
                            window.touchPlacement = ui.position;
                        }});
                        const bounds = element.getBoundingClientRect();
                        const left = parseFloat(element.style.left);
                        const top = parseFloat(element.style.top);
                        const touch = (x, y) => new Touch({identifier: 1, target: element,
                            clientX: bounds.left + 20 + x, clientY: bounds.top + 20 + y});
                        element.dispatchEvent(new TouchEvent('touchstart', {bubbles: true, cancelable: true,
                            touches: [touch(0, 0)], changedTouches: [touch(0, 0)]}));
                        document.dispatchEvent(new TouchEvent('touchmove', {bubbles: true, cancelable: true,
                            touches: [touch(40, 30)], changedTouches: [touch(40, 30)]}));
                        element.dispatchEvent(new TouchEvent('touchend', {bubbles: true,
                            touches: [], changedTouches: [touch(40, 30)]}));
                        window.touchDelta = {left: touchPlacement.left - left, top: touchPlacement.top - top};
                    }
                    """);
            assertEquals(40, ((Number) page.evaluate("touchDelta.left")).doubleValue(), 0.01);
            assertEquals(30, ((Number) page.evaluate("touchDelta.top")).doubleValue(), 0.01);
            assertEquals(0, page.locator("[id^='es-placement-scene-']").count());
            page.evaluate("""
                    () => {
                        Object.assign(document.getElementById('es-test-document').style, {height: '200px', overflow: 'auto'});
                        placementInteractions.drag(document.getElementById('es-test-item'), {scroll: true});
                    }
                    """);
            item = page.locator("#es-test-item").boundingBox();
            BoundingBox document = page.locator("#es-test-document").boundingBox();
            page.mouse().move(item.x + 20, item.y + 20);
            page.mouse().down();
            page.mouse().move(item.x + 25, document.y + document.height - 5,
                    new com.microsoft.playwright.Mouse.MoveOptions().setSteps(3));
            page.mouse().up();
            assertTrue(((Number) page.evaluate("document.getElementById('es-test-document').scrollTop")).doubleValue() > 0);
            assertEquals(0, page.locator("[id^='es-placement-scene-']").count());
            assertEquals("undefined", page.evaluate("typeof window.jQuery"));
            assertEquals("undefined", page.evaluate("typeof window.$"));
            assertEquals(List.of(), errors);
        }
    }
    @Test
    void repeatedDragsTrackEveryPointerMoveInsideScrolledAndScaledContainers() throws Exception {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch();
             Page page = browser.newPage()) {
            for (double scale : new double[]{1, 0.75, 1.5}) {
                page.setContent("""
                        <div id="es-test-scroll" style="position:relative;width:650px;height:500px;overflow:auto;border:4px solid;padding:15px">
                          <div id="es-test-content" style="position:relative;width:1000px;height:1200px;transform-origin:0 0">
                            <div id="es-test-item" style="position:absolute;left:120px;top:240px;width:120px;height:60px;margin:7px;border:2px solid;box-sizing:border-box"></div>
                          </div>
                        </div>
                        """);
                loadInteractions(page);
                page.evaluate("""
                        scale => {
                            const content = document.getElementById('es-test-content');
                            content.style.transform = `scale(${scale})`;
                            if (scale === 1) {
                                content.style.transform = 'none';
                                content.style.position = 'static';
                            }
                            document.getElementById('es-test-scroll').scrollTop = 80;
                            placementInteractions.drag(document.getElementById('es-test-item'), {scroll: false});
                        }
                        """, scale);
                for (int gesture = 0; gesture < 4; gesture++) {
                    BoundingBox start = page.locator("#es-test-item").boundingBox();
                    double horizontal = 36;
                    double vertical = 18;
                    if (gesture % 2 == 1) {
                        horizontal = -24;
                        vertical = -12;
                    }
                    double pointerX = start.x + start.width / 2;
                    double pointerY = start.y + start.height / 2;
                    page.mouse().move(pointerX, pointerY);
                    page.mouse().down();
                    for (int step = 1; step <= 12; step++) {
                        double dx = horizontal * step / 12;
                        double dy = vertical * step / 12;
                        page.mouse().move(pointerX + dx, pointerY + dy);
                        BoundingBox actual = page.locator("#es-test-item").boundingBox();
                        assertEquals(start.x + dx, actual.x, 0.75, "horizontal pointer tracking at scale " + scale);
                        assertEquals(start.y + dy, actual.y, 0.75, "vertical pointer tracking at scale " + scale);
                    }
                    page.mouse().up();
                }
            }
        }
    }

    @Test
    void signatureSizeLimitDoesNotTurnSoutheastResizeIntoDrag() throws Exception {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch();
             Page page = browser.newPage()) {
            page.setContent("""
                    <div id="es-test-content" style="position:relative;width:800px;height:700px;transform:scale(.85);transform-origin:0 0">
                      <div id="es-test-item" style="position:absolute;left:133.3px;top:177.7px;width:120px;height:60px"></div>
                    </div>
                    """);
            loadInteractions(page);
            page.evaluate("""
                    () => {
                        window.dragEvents = 0;
                        placementInteractions.drag(document.getElementById('es-test-item'), {scroll: false, drag() { dragEvents++; }});
                        placementInteractions.resize(document.getElementById('es-test-item'), {handles: 'se', aspectRatio: true, resize(event, ui) {
                            const width = ui.size.width;
                            const height = ui.size.height;
                            ui.size.width = Math.min(180, width);
                            ui.size.height = Math.min(90, height);
                            if (width !== ui.size.width && ui.position.left !== ui.originalPosition.left) {
                                ui.position.left += width - ui.size.width;
                            }
                            if (height !== ui.size.height && ui.position.top !== ui.originalPosition.top) {
                                ui.position.top += height - ui.size.height;
                            }
                        }});
                    }
                    """);
            BoundingBox original = page.locator("#es-test-item").boundingBox();
            for (int gesture = 0; gesture < 3; gesture++) {
                BoundingBox handle = page.locator("#es-test-item > .es-placement-resizable-se").boundingBox();
                double x = handle.x + handle.width / 2;
                double y = handle.y + handle.height / 2;
                page.mouse().move(x, y);
                page.mouse().down();
                for (int step = 1; step <= 20; step++) {
                    page.mouse().move(x + step * 8, y + step * 4);
                    BoundingBox actual = page.locator("#es-test-item").boundingBox();
                    assertEquals(original.x, actual.x, 0.1, "resize must preserve its opposite corner");
                    assertEquals(original.y, actual.y, 0.1, "resize must preserve its opposite corner");
                    assertTrue(actual.width <= 180 * .85 + 0.1);
                    assertTrue(actual.height <= 90 * .85 + 0.1);
                }
                page.mouse().up();
            }
            assertEquals(0, ((Number) page.evaluate("dragEvents")).intValue());
        }
    }

    @Test
    void vectorHandlesFollowTheCompactFrameAndLeaveTheGlyphDraggable() throws Exception {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch();
             Page page = browser.newPage()) {
            page.setContent("""
                    <div id="es-test-item" class="es-cross es-cross-vector-annotation"
                         style="position:absolute;left:200px;top:200px;width:20px;height:20px"></div>
                    """);
            loadInteractions(page);
            page.evaluate("""
                    () => {
                        window.resizes = 0;
                        placementInteractions.drag(document.getElementById('es-test-item'), {scroll: false});
                        placementInteractions.resize(document.getElementById('es-test-item'), {handles: 'n, ne, e, se, s, sw, w, nw',
                            start() { resizes++; }});
                    }
                    """);
            BoundingBox item = page.locator("#es-test-item").boundingBox();
            BoundingBox handle = page.locator("#es-test-item > .es-placement-resizable-e").boundingBox();
            assertEquals(item.x + item.width + 1, handle.x + handle.width / 2, 0.1);
            assertEquals(item.y + item.height / 2, handle.y + handle.height / 2, 0.1);
            BoundingBox corner = page.locator("#es-test-item > .es-placement-resizable-nw").boundingBox();
            assertEquals(item.x - 1, corner.x + corner.width / 2, 0.1);
            assertEquals(item.y - 1, corner.y + corner.height / 2, 0.1);
            page.mouse().move(item.x + item.width / 2, item.y + item.height / 2);
            page.mouse().down();
            page.mouse().move(item.x + item.width / 2 + 30, item.y + item.height / 2 + 20,
                    new com.microsoft.playwright.Mouse.MoveOptions().setSteps(8));
            page.mouse().up();
            BoundingBox moved = page.locator("#es-test-item").boundingBox();
            assertEquals(item.x + 30, moved.x, 0.75);
            assertEquals(item.y + 20, moved.y, 0.75);
            assertEquals(item.width, moved.width, 0.1);
            assertEquals(item.height, moved.height, 0.1);
            assertEquals(0, ((Number) page.evaluate("resizes")).intValue());
            handle = page.locator("#es-test-item > .es-placement-resizable-e").boundingBox();
            double pointerX = handle.x + handle.width / 2;
            double pointerY = handle.y + handle.height / 2;
            page.mouse().move(pointerX, pointerY);
            page.mouse().down();
            page.mouse().move(pointerX + 12, pointerY, new com.microsoft.playwright.Mouse.MoveOptions().setSteps(4));
            page.mouse().up();
            BoundingBox resized = page.locator("#es-test-item").boundingBox();
            assertEquals(moved.x, resized.x, 0.1);
            assertEquals(moved.y, resized.y, 0.1);
            assertEquals(moved.width + 12, resized.width, 0.75);
            assertEquals(1, ((Number) page.evaluate("resizes")).intValue());
        }
    }

    @Test
    void signatureCanFollowThePointerAcrossAOverflowingPdfPage() throws Exception {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch();
             Page page = browser.newPage()) {
            page.setContent("""
                    <div id="es-test-document" style="position:relative;width:300px;height:600px">
                      <div id="es-test-page" style="width:800px;height:600px"></div>
                      <div id="es-test-item" style="position:absolute;left:400px;top:200px;width:100px;height:50px"></div>
                    </div>
                    """);
            loadInteractions(page);
            page.evaluate("placementInteractions.drag(document.getElementById('es-test-item'), {scroll: false, containment: '#es-test-document'})");
            BoundingBox item = page.locator("#es-test-item").boundingBox();
            page.mouse().move(item.x + 30, item.y + 20);
            page.mouse().down();
            for (int motion = 1; motion <= 10; motion++) {
                page.mouse().move(item.x + 30 + motion * 3, item.y + 20 + motion * 2);
                BoundingBox moved = page.locator("#es-test-item").boundingBox();
                assertEquals(item.x + motion * 3, moved.x, 0.75);
                assertEquals(item.y + motion * 2, moved.y, 0.75);
            }
            page.mouse().up();
        }
    }

    @Test
    void paintedHandlesFollowFrameMarginsForSignaturesTextVectorsAndPostits() throws Exception {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch();
             Page page = browser.newPage()) {
            page.setContent("""
                    <div id="es-test-signature" class="es-cross" style="position:absolute;left:120px;top:120px;width:120px;height:60px"></div>
                    <div id="es-test-text" class="es-cross es-cross-text" style="position:absolute;left:400px;top:120px;width:120px;height:60px"></div>
                    <div id="es-test-vector" class="es-cross es-cross-vector-annotation" style="position:absolute;left:120px;top:320px;width:20px;height:20px"></div>
                    <div id="es-test-postit" class="es-postit-global" style="position:absolute;left:400px;top:320px;width:120px;height:80px;border:1px solid"></div>
                    """);
            loadInteractions(page);
            page.evaluate("""
                    ['es-test-signature', 'es-test-text', 'es-test-vector', 'es-test-postit'].forEach(id => {
                        placementInteractions.resize(document.getElementById(id), {handles: 'e'});
                    });
                    """);
            for (String id : List.of("es-test-signature", "es-test-text", "es-test-vector", "es-test-postit")) {
                double distance = ((Number) page.evaluate("""
                        id => {
                            const element = document.getElementById(id);
                            const stage = Konva.stages.find(stage => stage.container().parentElement === element);
                            const anchor = stage.findOne('.middle-right').getClientRect();
                            if (stage.findOne('Transformer').borderDash().join(',') !== '4,4') throw new Error('Missing dashed border');
                            return stage.container().getBoundingClientRect().left + anchor.x - element.getBoundingClientRect().right;
                        }
                        """, id)).doubleValue();
                double expectedDistance = -4.5;
                if (id.equals("es-test-text")) {
                    expectedDistance = -2.5;
                }
                assertEquals(expectedDistance, distance, 0.05, id);
            }
        }
    }

    @Test
    void horizontalResizeIgnoresTheMinimumHeightOfAThinLine() throws Exception {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch();
             Page page = browser.newPage()) {
            page.setContent("""
                    <div id="es-test-item" style="position:absolute;left:200px;top:200px;width:40px;height:5px"></div>
                    """);
            loadInteractions(page);
            page.evaluate("placementInteractions.resize(document.getElementById('es-test-item'), {handles: 'e, w', aspectRatio: false, minWidth: 8, minHeight: 10})");
            BoundingBox item = page.locator("#es-test-item").boundingBox();
            page.locator("#es-test-item > .es-placement-resizable-e").hover();
            BoundingBox handle = page.locator("#es-test-item > .es-placement-resizable-e").boundingBox();
            page.mouse().move(handle.x + handle.width / 2, handle.y + handle.height / 2);
            page.mouse().down();
            page.mouse().move(handle.x + handle.width / 2 + 200, handle.y + handle.height / 2,
                    new com.microsoft.playwright.Mouse.MoveOptions().setSteps(10));
            page.mouse().up();
            BoundingBox expanded = page.locator("#es-test-item").boundingBox();
            assertEquals(item.width + 200, expanded.width, 0.75);
            assertEquals(item.height, expanded.height, 0.1);
            assertEquals(item.x, expanded.x, 0.1);
            page.locator("#es-test-item > .es-placement-resizable-w").hover();
            handle = page.locator("#es-test-item > .es-placement-resizable-w").boundingBox();
            page.mouse().move(handle.x + handle.width / 2, handle.y + handle.height / 2);
            page.mouse().down();
            page.mouse().move(handle.x + handle.width / 2 - 80, handle.y + handle.height / 2,
                    new com.microsoft.playwright.Mouse.MoveOptions().setSteps(8));
            page.mouse().up();
            BoundingBox extended = page.locator("#es-test-item").boundingBox();
            assertEquals(expanded.width + 80, extended.width, 0.75);
            assertEquals(expanded.x + expanded.width, extended.x + extended.width, 0.1);
            assertEquals(item.height, extended.height, 0.1);
        }
    }

    @Test
    void signatureTextAndVectorHaveNoArtificialOutline() throws Exception {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch();
             Page page = browser.newPage()) {
            page.setContent("""
                    <div id="es-test-signature" class="es-cross"></div>
                    <div id="es-test-text" class="es-cross es-cross-text"></div>
                    <div id="es-test-vector" class="es-cross es-cross-vector-annotation"></div>
                    """);
            loadInteractions(page);
            assertEquals(true, page.evaluate("""
                    [...document.querySelectorAll('.es-cross')].every(element =>
                        getComputedStyle(element).outlineStyle === 'none')
                    """));
        }
    }

    @Test
    void lockedFramesKeepDashedBordersWithoutResizeHandlesAtPageEdges() throws Exception {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch();
             Page page = browser.newPage()) {
            page.setContent("""
                    <div id="es-test-page" style="position:relative;width:300px;height:300px">
                      <div id="es-test-item" class="es-cross" style="position:absolute;width:60px;height:40px"></div>
                    </div>
                    """);
            loadInteractions(page);
            for (String type : List.of("", "es-cross-text", "es-cross-vector-annotation")) {
                for (String position : List.of("0,0", "240,0", "0,260", "240,260")) {
                    page.evaluate("""
                            args => {
                                const element = document.getElementById('es-test-item');
                                const [left, top] = args[1].split(',');
                                element.className = 'es-cross es-resize-locked ' + args[0];
                                Object.assign(element.style, {left: left + 'px', top: top + 'px', width: '60px', height: '40px'});
                                window.resizeEvents = 0;
                                placementInteractions.resize(element, {handles: 'e, w', containment: '#es-test-page',
                                    start() { resizeEvents++; }});
                            }
                            """, List.of(type, position));
                    com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-test-item > .es-placement-transformer")).isVisible();
                    assertEquals("1", page.locator("#es-test-item > .es-placement-transformer").evaluate("element => getComputedStyle(element).opacity"));
                    assertEquals("none", page.locator("#es-test-item > .es-placement-transformer").evaluate("element => getComputedStyle(element).filter"));
                    assertEquals(true, page.evaluate("""
                            () => {
                                const element = document.getElementById('es-test-item');
                                const stage = Konva.stages.find(stage => stage.container().parentElement === element);
                                const transformer = stage.findOne('Transformer');
                                const context = stage.getLayers()[0].getContext();
                                const roundRect = context.roundRect;
                                let radius = 0;
                                let frameSurroundsTextBox = true;
                                context.roundRect = function (x, y, width, height, value) {
                                    radius = value;
                                    if (element.classList.contains('es-cross-text')) {
                                        const halfStroke = transformer.borderStrokeWidth() / 2;
                                        const margin = 3;
                                        const frame = transformer.findOne('.back').getAbsolutePosition();
                                        frameSurroundsTextBox = x === -margin && y === -margin
                                            && x + width === element.offsetWidth + margin
                                            && y + height === element.offsetHeight + margin
                                            && frame.x + x - halfStroke >= 0
                                            && frame.y + y - halfStroke >= 0
                                            && frame.x + x + width + halfStroke <= stage.width()
                                            && frame.y + y + height + halfStroke <= stage.height();
                                    }
                                    roundRect.call(this, x, y, width, height, value);
                                };
                                stage.draw();
                                context.roundRect = roundRect;
                                return frameSurroundsTextBox && radius === 4 && !transformer.resizeEnabled() && transformer.borderEnabled()
                                    && transformer.borderStroke() === '#0d6efd' && transformer.borderStrokeWidth() === 3
                                    && transformer.opacity() === 0.5
                                    && transformer.borderDash().join(',') === '4,4'
                                    && !transformer.findOne('.middle-right').isVisible()
                                    && !transformer.findOne('.middle-left').isVisible();
                            }
                            """));
                    assertFramePixels(page, List.of(13, 110, 253, 128));
                    com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-test-item > .es-placement-resizable-e")).not().isVisible();
                    page.evaluate("""
                            () => {
                                const element = document.getElementById('es-test-item');
                                element.querySelector('.es-placement-resizable-e').dispatchEvent(
                                    new MouseEvent('mousedown', {bubbles: true, button: 0}));
                            }
                            """);
                    assertEquals(0, ((Number) page.evaluate("resizeEvents")).intValue());
                    assertEquals(true, page.evaluate("""
                            () => {
                                const item = document.getElementById('es-test-item').getBoundingClientRect();
                                const page = document.getElementById('es-test-page').getBoundingClientRect();
                                return item.left >= page.left && item.top >= page.top
                                    && item.right <= page.right && item.bottom <= page.bottom
                                    && item.width === 60 && item.height === 40;
                            }
                            """));
                    page.evaluate("document.getElementById('es-test-item').classList.remove('es-resize-locked')");
                    assertEquals("none", page.locator("#es-test-item > .es-placement-transformer").evaluate("element => getComputedStyle(element).filter"));
                    page.waitForFunction("""
                            () => Konva.stages.find(stage => stage.container().parentElement?.id === 'es-test-item')
                                .findOne('Transformer').resizeEnabled()
                            """);
                    com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(page.locator("#es-test-item > .es-placement-resizable-e")).isVisible();
                    assertFramePixels(page, List.of(13, 110, 253, 255));
                    assertEquals("1", page.locator("#es-test-item > .es-placement-transformer").evaluate("element => getComputedStyle(element).opacity"));
                }
            }
        }
    }

    private void assertFramePixels(Page page, List<Integer> rgba) {
        assertEquals(true, page.evaluate("""
                rgba => {
                    const stage = Konva.stages.find(stage => stage.container().parentElement?.id === 'es-test-item');
                    const transformer = stage.findOne('Transformer');
                    const layerContext = stage.getLayers()[0].getContext();
                    const roundRect = layerContext.roundRect;
                    let radius = 0;
                    layerContext.roundRect = function (x, y, width, height, value) {
                        radius = value;
                        roundRect.call(this, x, y, width, height, value);
                    };
                    stage.draw();
                    layerContext.roundRect = roundRect;
                    const canvas = stage.getLayers()[0].getCanvas()._canvas;
                    const context = canvas.getContext('2d');
                    const ratio = stage.getLayers()[0].getCanvas().getPixelRatio();
                    const pixels = context.getImageData(0, 0, canvas.width, canvas.height).data;
                    const border = transformer.findOne('.back');
                    const position = border.getAbsolutePosition();
                    const margin = transformer.padding() + 1;
                    const rect = {x: position.x - margin, y: position.y - margin,
                        width: border.width() + margin * 2, height: border.height() + margin * 2};
                    function hasFullStroke(vertical, edge, start, end) {
                        for (let along = Math.ceil(start + 5); along < end - 5; along++) {
                            let thickness = 0;
                            for (let across = Math.floor(edge - 2); across <= edge + 2; across++) {
                                let x = across;
                                let y = along;
                                if (!vertical) { x = along; y = across; }
                                const offset = (Math.floor(y * ratio) * canvas.width + Math.floor(x * ratio)) * 4;
                                if (Math.abs(pixels[offset] - rgba[0]) <= 1 && Math.abs(pixels[offset + 1] - rgba[1]) <= 1
                                        && Math.abs(pixels[offset + 2] - rgba[2]) <= 1 && pixels[offset + 3] === rgba[3]) thickness++;
                            }
                            if (thickness >= 2) return true;
                        }
                        return false;
                    }
                    return radius === 4 && transformer.borderStrokeWidth() === 3
                        && hasFullStroke(true, rect.x + 1, rect.y, rect.y + rect.height)
                        && hasFullStroke(true, rect.x + rect.width - 1, rect.y, rect.y + rect.height)
                        && hasFullStroke(false, rect.y + 1, rect.x, rect.x + rect.width)
                        && hasFullStroke(false, rect.y + rect.height - 1, rect.x, rect.x + rect.width);
                }
                """, rgba));
    }

    @Test
    void hiddenAutoSizedSignatureKeepsFiniteCanvasDimensionsAndRecoversWhenShown() throws Exception {
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch();
             Page page = browser.newPage()) {
            List<String> errors = new ArrayList<>();
            page.onConsoleMessage(message -> {
                if ("error".equals(message.type())) {
                    errors.add(message.text());
                }
            });
            page.setContent("""
                    <div id="es-test-parent" style="display:none;transform:scale(0.5);transform-origin:top left">
                        <div id="es-test-item" style="position:absolute;width:200px;padding:4px;border:1px solid">
                            <div id="es-test-content" style="height:40px"></div>
                        </div>
                    </div>
                    """);
            loadInteractions(page);
            assertEquals("auto", page.evaluate("getComputedStyle(document.getElementById('es-test-item')).height"));
            page.evaluate("placementInteractions.resize(document.getElementById('es-test-item'), {handles: 'e, s, se'})");
            assertTrue((Boolean) page.evaluate("Konva.stages.every(stage => Number.isFinite(stage.width()) && Number.isFinite(stage.height()))"));
            page.evaluate("document.getElementById('es-test-parent').style.display = 'block'");
            page.waitForFunction("""
                    () => {
                        const item = document.getElementById('es-test-item');
                        const shape = Konva.stages[0].findOne('Rect');
                        return shape.width() === item.offsetWidth && shape.height() === item.offsetHeight;
                    }
                    """);
            assertEquals(40, ((Number) page.evaluate("Konva.stages[0].findOne('Rect').height() - 10")).doubleValue(), 0.01);
            assertTrue(errors.isEmpty(), errors.toString());
        }
    }

    private void loadInteractions(Page page) throws Exception {

        for (String asset : List.of("static/vendor/konva/konva.min.js")) {
            page.addScriptTag(new Page.AddScriptTagOptions().setContent(
                    new ClassPathResource(asset).getContentAsString(StandardCharsets.UTF_8)));
        }
        page.addScriptTag(new Page.AddScriptTagOptions().setContent(Files.readString(
                Path.of("target/classes/static/js/modules/utils/PlacementInteractions.js"))));
        page.addStyleTag(new Page.AddStyleTagOptions().setContent(Files.readString(
                Path.of("target/classes/static/css/style.css"))));
    }

}
