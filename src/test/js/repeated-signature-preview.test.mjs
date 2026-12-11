import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/prototypes/SignRequestParams.js', import.meta.url), 'utf8');
const rendererSource = readFileSync(new URL('../../main/resources/static/js/modules/utils/pdf/PdfRendererController.js', import.meta.url), 'utf8');

test('500-page previews batch layout reads and strip controls once', () => {
    let writes = 0;
    let positionReads = 0;
    let cleanups = 0;
    function clone() {
        return {
            style: {}, attributes: {}, classList: {add() {}},
            setAttribute(name, value) {this.attributes[name] = value;},
            removeAttribute() {},
            querySelectorAll() {cleanups++; return [];},
            cloneNode() {return {...clone(), attributes: {...this.attributes}};}
        };
    }
    const pages = Array.from({length: 500}, (_, i) => ({
        id: `es-id-page_${i + 1}`,
        append(element) {writes++; this.preview = element;}
    }));
    const start = source.indexOf('    #toggleAllPages() {');
    const end = source.indexOf('\n    #toggleWatermark(', start);
    const method = source.slice(start, end).replaceAll('#', '');
    const toggle = vm.runInNewContext('({' + method + '}).toggleAllPages', {
        document: {querySelector: () => null, querySelectorAll: selector => {
            if (selector.startsWith('.cross-ghost_')) return [];
            return pages;
        }},
        getComputedStyle: () => ({getPropertyValue: key => ({top: '120.5', left: '50.5'})[key]}),
        layoutPosition: page => {
            assert.equal(writes, 0, 'layout must not be read after appending a preview');
            positionReads++;
            return {top: (Number(page.id.split('_')[1]) - 1) * 1000, left: 10};
        },
        setStyles: (element, styles) => Object.assign(element.style, styles)
    });
    const placement = {
        id: 7, signPageNumber: 1, allPages: false, cross: clone(),
        getPageRelativeTop: () => 0, getPageRelativeLeft: () => 10
    };
    toggle.call(placement);
    assert.equal(writes, 499);
    assert.equal(positionReads, 499);
    assert.equal(cleanups, 3);
    assert.equal(pages[0].preview, undefined);
    assert.equal(pages[499].preview.style.top, '499120.5px');
    assert.equal(pages[499].preview.style.left, '50.5px');
    assert.equal(pages[499].preview.attributes['data-es-repeat-signature'], '7');
});

test('deferred PDF rendering preserves repeated previews over multiple render cycles', () => {
    const start = rendererSource.indexOf('    clearPageContent(container) {');
    const end = rendererSource.indexOf('\n    async renderTask(', start);
    const clear = vm.runInNewContext('({' + rendererSource.slice(start, end) + '}).clearPageContent');
    const previews = [{id: 1}, {id: 2}];
    const container = {
        children: [...previews, {canvas: true}],
        querySelectorAll(selector) {
            assert.equal(selector, ':scope > [data-es-repeat-signature]');
            return this.children.filter(child => previews.includes(child));
        },
        replaceChildren(...children) {this.children = children;}
    };
    for (let cycle = 0; cycle < 3; cycle++) {
        clear(container);
        assert.deepEqual(container.children, previews);
        container.children.push({canvas: true});
    }
    assert.ok(rendererSource.includes('this.clearPageContent(container);'));
});

function placementMethod(name, nextName) {
    const start = source.indexOf('    ' + name + '(');
    const end = source.indexOf('\n    ' + nextName + '(', start);
    assert.ok(start >= 0 && end > start);
    return vm.runInNewContext('({' + source.slice(start, end).replaceAll('#', '') + '}).' + name, {
        setStyles: (element, styles) => {
            if (element != null) Object.assign(element.style, styles);
        }
    });
}

test('restored placement refreshes previews after applying final coordinates and size', () => {
    const apply = placementMethod('applyCurrentSignRequestParams', 'updateScale');
    const snapshots = [];
    const placement = {
        cross: {style: {top: '0px', left: '0px'}},
        xPos: 40, yPos: 60, signWidth: 200, signHeight: 100, currentScale: 1.5,
        getBrowserZoom: () => 1,
        getPageLayout: () => ({top: 2000, left: 100}),
        updateSpotFontSize() {},
        refreshAllPagesSigns() {snapshots.push({...this.cross.style});}
    };
    apply.call(placement);
    assert.deepEqual(snapshots, [{top: '2090px', left: '160px', width: '300px', height: '150px'}]);
});

test('scale changes refresh previews after final size adjustments', () => {
    const update = placementMethod('updateScale', 'lock');
    const snapshots = [];
    const placement = {
        cross: {style: {}}, canvas: {style: {}},
        xPos: 40, yPos: 60, signWidth: 200, signHeight: 100,
        extraWidth: 0, extraHeight: 0, padMargin: 0,
        light: false, isSign: true, addImage: true, extraOnTop: true,
        getBrowserZoom: () => 1,
        getPageLayout: () => ({top: 4000, left: 200}),
        updateSpotFontSize() {},
        updateSize() {this.cross.style.height = '210px';},
        refreshAllPagesSigns() {snapshots.push({...this.cross.style});}
    };
    update.call(placement, 2);
    assert.equal(snapshots.length, 1);
    assert.equal(snapshots[0].top, '4120px');
    assert.equal(snapshots[0].left, '280px');
    assert.equal(snapshots[0].width, '400px');
    assert.equal(snapshots[0].height, '210px');
    assert.equal(snapshots[0].backgroundSize, '400px');
});

test('revealing a restored placement refreshes previews without inherited hidden visibility', () => {
    const show = placementMethod('showAfterInitialPlacement', '#enableCanvas');
    let visibility;
    show.call({
        cross: {style: {visibility: 'hidden'}},
        refreshAllPagesSigns() {visibility = this.cross.style.visibility;}
    });
    assert.equal(visibility, '');
});
