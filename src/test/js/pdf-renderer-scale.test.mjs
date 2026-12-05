import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/modules/utils/pdf/PdfRendererController.js', import.meta.url), 'utf8');

for (const renderScale of [2, 2.5]) {
    for (const displayScale of [1, 2.5]) {
        test(`page and annotations share the viewport at render ${renderScale}, display ${displayScale}`, async () => {
            const element = () => ({
                style: {setProperty(name, value) {this[name] = value;}},
                dataset: {}, setAttribute() {}
            });
            const canvas = element();
            const pageDiv = element();
            const annotationLayer = element();
            const container = element();
            container.querySelector = selector => ({
                canvas, '.page': pageDiv, '.annotationLayer': annotationLayer
            })[selector];
            let pageViewViewport;
            const page = {
                getViewport({scale}) {return {width: 595 * scale, height: 842 * scale, scale};},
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
                    constructor(options) {this.options = options;}
                    setPdfPage(pdfPage) {
                        pageViewViewport = pdfPage.getViewport({scale: this.options.scale * 96 / 72});
                    }
                    async draw() {}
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
            assert.equal(annotationLayer.style['--total-scale-factor'], pageViewViewport.scale);
            assert.equal(container.style.width, `${Math.floor(Math.floor(expected.width) * displayScale / renderScale)}px`);
            assert.equal(container.style.height, `${Math.floor(Math.floor(expected.height) * displayScale / renderScale)}px`);
        });
    }
}
