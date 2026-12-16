import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/modules/utils/pdf/PdfRendererController.js', import.meta.url), 'utf8');

for (const renderScale of [2, 3.2]) {
    for (const displayScale of [1, renderScale]) {
        test(`page and annotations share the viewport at render ${renderScale}, display ${displayScale}`, async () => {
            const element = () => ({
                style: {setProperty(name, value) {this[name] = value;}},
                dataset: {}, setAttribute() {}
            });
            const canvas = element();
            const pageDiv = element();
            const annotationLayer = element();
            const container = element();
            container.querySelectorAll = () => [];
            container.replaceChildren = () => {};
            container.querySelector = selector => ({
                canvas, '.page': pageDiv, '.annotationLayer': annotationLayer
            })[selector];
            let pageViewViewport;
            const page = {
                getViewport({scale}) {return {width: 595 * scale, height: 842 * scale, scale, userUnit: 1};},
                async getAnnotations() {return [];}
            };
            const context = vm.createContext({
                document: {
                    getElementById: () => container,
                    documentElement: {hasAttribute: () => false}
                },
                placementInteractions: {drop() {}},
                pdfjsLib: {PixelsPerInch: {PDF_TO_CSS_UNITS: 96 / 72}, AnnotationMode: {ENABLE_FORMS: 2}},
                pdfjsViewer: {PDFPageView: class {
                    constructor(options) {this.options = options; this.div = pageDiv;}
                    setPdfPage(pdfPage) {
                        pageViewViewport = pdfPage.getViewport({scale: this.options.scale * 96 / 72});
                        this.viewport = pageViewViewport;
                    }
                    async draw() {
                        assert.ok(Math.abs(pageDiv.style['--scale-factor'] - renderScale) < 1e-10);
                        assert.equal(pageDiv.style['--user-unit'], 1);
                        assert.equal(pageDiv.style['--total-scale-factor'], 'calc(var(--scale-factor) * var(--user-unit))');
                    }
                }}
            });
            vm.runInContext(source.replace('export class ', 'class ')
                + '\nglobalThis.PdfRendererController = PdfRendererController;', context);
            const viewer = {
                renderScale, scale: displayScale, renderCycleId: 1, pages: [],
                getPageRotation: () => 0,
                layerController: {
                    disposeLocalAnnotationInteractions() {},
                    async applyLinkAnnotationsVisibilityForPage() {}
                },
                formManager: {restoreValues() {}, annotationLinkTargetBlank() {}},
                highlighter: {updatePageBackdrop() {}}
            };
            const renderer = new context.PdfRendererController(viewer);
            renderer.postRender = async () => {};
            renderer.updateHorizontalOverflowState = () => {};
            assert.equal(await renderer.renderTask(page, 1, Promise.resolve(null)), 'ok');
            const expected = page.getViewport({scale: renderScale});
            assert.ok(Math.abs(pageViewViewport.scale - expected.scale) < 1e-10);
            assert.equal(canvas.style.width, `${Math.floor(pageViewViewport.width)}px`);
            assert.equal(canvas.style.height, `${Math.floor(pageViewViewport.height)}px`);
            assert.equal(annotationLayer.style.width, canvas.style.width);
            assert.equal(annotationLayer.style.height, canvas.style.height);
            assert.ok(Math.abs(annotationLayer.style['--total-scale-factor'] - pageViewViewport.scale) < 1e-10);
            assert.equal(container.style.width, `${Math.floor(Math.floor(expected.width) * displayScale / renderScale)}px`);
            assert.equal(container.style.height, `${Math.floor(Math.floor(expected.height) * displayScale / renderScale)}px`);
        });
    }
}

const context = vm.createContext({});
vm.runInContext(source.replace('export class ', 'class ')
    + '\nglobalThis.PdfRendererController = PdfRendererController;', context);

test('render resolution follows high zooms while retaining the configured minimum', () => {
    const viewer = {maxRenderScale: 2, scale: 3.2};
    const renderer = new context.PdfRendererController(viewer);
    assert.equal(renderer.getTargetRenderScale(), 3.2);
    viewer.scale = 1;
    assert.equal(renderer.getTargetRenderScale(), 2);
    viewer.maxRenderScale = undefined;
    assert.equal(renderer.getTargetRenderScale(), 2.5);
});

const viewerSource = readFileSync(new URL('../../main/resources/static/js/modules/utils/PdfViewer.js', import.meta.url), 'utf8');
vm.runInContext(viewerSource.replace(/^import .*;$/gm, '').replace('export class ', 'class ')
    + '\nglobalThis.PdfViewer = PdfViewer;', Object.assign(context, {EventFactory: class {}}));

test('PDF loading provides the standard fonts distributed with PDF.js', async () => {
    let options;
    const pdf = {};
    context.window = {};
    context.pdfjsLib = {
        GlobalWorkerOptions: {},
        getDocument(configuration) {
            options = configuration;
            return {promise: Promise.resolve(pdf)};
        }
    };
    const viewer = Object.assign(Object.create(context.PdfViewer.prototype), {
        url: '/test.pdf', progressController: {startProgress() {}},
        rendererController: {async startRender(document) {assert.equal(document, pdf);}},
        failRender(error) {throw error;}
    });
    assert.equal(await viewer.loadDocument(), pdf);
    assert.equal(options.standardFontDataUrl, '/vendor/pdfjs-dist/standard_fonts/');
    assert.ok(readFileSync('node_modules/pdfjs-dist/standard_fonts/FoxitDingbats.pfb').length > 0);
});

test('zoom beyond the rendered resolution requests rendering instead of stretching the bitmap', () => {
    const viewer = Object.assign(Object.create(context.PdfViewer.prototype), {
        pdfDoc: {}, scale: 3.2, renderedScale: 2
    });
    assert.equal(viewer.applyScaleWithoutRerender(), false);
});

test('zooming out reuses the sharper render', () => {
    const calls = [];
    const viewer = Object.assign(Object.create(context.PdfViewer.prototype), {
        pdfDoc: {}, scale: 1.5, renderedScale: 3.2, numPages: 0,
        refreshTools: () => calls.push('tools'),
        navigationController: {restoreScrolling: () => calls.push('scroll')},
        rendererController: {updateHorizontalOverflowState: () => calls.push('overflow')}
    });
    assert.equal(viewer.applyScaleWithoutRerender(), true);
    assert.deepEqual(calls, ['tools', 'scroll', 'overflow']);
});

test('a higher resolution render saves current field values before replacing pages', async () => {
    const calls = [];
    context.document = {getElementById: () => ({textContent: ''})};
    const viewer = {
        pdfDoc: {numPages: 1, async getOptionalContentConfig() {return null;}},
        activeRenders: 0, renderQueue: [], renderCycleId: 1,
        scale: 3.2, maxRenderScale: 2, pdfDiv: {style: {}},
        renderedPageNums: new Set([1]), renderingPageNums: new Set(),
        queuedPageNums: new Set(), textLayerPageNums: new Set(), pageViewports: new Map(),
        formManager: {async promiseSaveValues() {calls.push('save');}},
        fireEvent() {}, disableScrollBtn() {}, refreshTools() {},
        progressController: {resetProgress() {}, startProgress() {}}
    };
    const renderer = new context.PdfRendererController(viewer);
    renderer.clearInitialRenderTransform = () => {};
    renderer.preparePagePlaceholders = async () => {calls.push('replace');};
    renderer.queueVisiblePages = () => {};
    renderer.processRenderQueue = () => {};
    await renderer.startRender();
    assert.deepEqual(calls, ['save', 'replace']);
    assert.equal(viewer.renderScale, 3.2);
});

test('failed value capture leaves the existing pages available for a later render', async () => {
    const error = new Error('Value capture failed');
    const viewer = {
        pdfDoc: {}, activeRenders: 0, renderQueue: [], renderedPageNums: new Set([1]),
        formManager: {async promiseSaveValues() {throw error;}}
    };
    const renderer = new context.PdfRendererController(viewer);
    await assert.rejects(renderer.startRender(), error);
    assert.equal(viewer.isRendering, false);
    assert.equal(viewer.renderedPageNums.has(1), true);
});

test('maximum zoom fits the widest page including rotation, padding and signature panel', () => {
    context.document = {getElementById: () => ({})};
    context.window = {getComputedStyle: () => ({paddingLeft: '16px', paddingRight: '16px'})};
    const viewer = Object.assign(Object.create(context.PdfViewer.prototype), {
        pages: [
            {getViewport: () => ({width: 595})},
            {getViewport({scale, rotation}) {
                assert.equal(scale, 1);
                assert.equal(rotation, 90);
                return {width: 842};
            }}
        ],
        getPageRotation: () => 90,
        getAvailableWorkspaceWidth: () => 1000
    });
    assert.equal(viewer.getMaxZoomLimit(), 1.1);
    viewer.getAvailableWorkspaceWidth = () => 700;
    assert.equal(viewer.getMaxZoomLimit(), 0.7);
    viewer.scale = 0.6;
    viewer.navigationController = {getScrollTop: () => 0};
    viewer.fireEvent = () => {};
    viewer.zoomIn();
    assert.equal(viewer.scale, 0.7);
    viewer.zoomIn();
    assert.equal(viewer.scale, 0.7);
});

test('maximum zoom has a safe initial value before pages are loaded', () => {
    const viewer = Object.assign(Object.create(context.PdfViewer.prototype), {pages: []});
    assert.equal(viewer.getMaxZoomLimit(), 1.2);
});


test('workspace width already excludes the signature panel reserved by CSS', () => {
    context.document = {getElementById(id) {
        if (id === 'es-id-workspace-pdf') {
            return {clientWidth: 1000};
        }
        if (id === 'es-id-signature-panel-host') {
            throw new Error('The panel must not be subtracted from the PDF workspace');
        }
        return null;
    }};
    context.window = {getComputedStyle: () => ({paddingLeft: '16px', paddingRight: '16px'})};
    const viewer = Object.assign(Object.create(context.PdfViewer.prototype), {
        pages: [{getViewport: () => ({width: 1000})}],
        getPageRotation: () => 0
    });
    assert.equal(viewer.getAvailableWorkspaceWidth(), 1000);
    assert.equal(viewer.getMaxZoomLimit(), 0.9);
});
