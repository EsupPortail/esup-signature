import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';
import {nativeElement, computedStyle} from './helpers/native-element.mjs';
import {layoutSize, setStyles} from '../../main/resources/static/js/modules/utils/DomGeometry.js';

const source = readFileSync(new URL('../../main/resources/static/js/prototypes/SignRequestParams.js', import.meta.url), 'utf8');
const start = source.indexOf('    #refreshToolsPosition() {');
const end = source.indexOf('\n    #computeBgColor()', start);
const method = source.slice(start, end).replaceAll('this.#', 'this.').replace('#refreshToolsPosition', 'refreshToolsPosition');

test('opening and closing extra tools preserves active resizing handles', () => {
    const start = source.indexOf('    #displayMoreTools() {');
    const end = source.indexOf('\n    #deleteAllPagesSigns()', start);
    const method = source.slice(start, end).replace('#displayMoreTools', 'displayMoreTools');
    let resizeCalls = 0;
    const extraTools = nativeElement({style: {removeProperty(name) { delete this[name]; }}});
    const moreTools = nativeElement();
    extraTools.classList.add('d-none');
    const toggle = vm.runInNewContext('({' + method + '}).displayMoreTools', {
        placementInteractions: {resize() { resizeCalls++; }},
        window: {matchMedia: () => ({matches: false})},
        document: {getElementById: id => {
            assert.equal(id, "es-id-display-more-tools_0");
            return moreTools;
        }, querySelector: selector => {
            assert.equal(selector, '#es-id-extra-tools_0');
            return extraTools;
        }}
    });
    const placement = {id: 0};

    toggle.call(placement);
    assert.equal(extraTools.classList.contains('d-none'), false);
    assert.equal(moreTools.getAttribute('aria-expanded'), 'true');
    toggle.call(placement);
    assert.equal(extraTools.classList.contains('d-none'), true);
    assert.equal(moreTools.getAttribute('aria-expanded'), 'false');
    assert.equal(resizeCalls, 0);
});

for (const [top, expectedTop, expectedBottom] of [
    [100, 'auto', 'calc(100% + 8px)'],
    [40, 'auto', 'calc(100% + 8px)'],
    [38, 'auto', 'calc(100% + 8px)'],
    [37, 'calc(100% + 8px)', 'auto']
]) {
    test(`annotation toolbar stays inside the page when annotation top is ${top}px`, t => {
        const previous = globalThis.getComputedStyle;
        globalThis.getComputedStyle = computedStyle;
        t.after(() => {
            if (previous === undefined) delete globalThis.getComputedStyle;
            else globalThis.getComputedStyle = previous;
        });
        const tools = nativeElement({style: {height: '30px'}});
        const cross = {getBoundingClientRect: () => ({top})};
        const refresh = vm.runInNewContext('({' + method + '}).refreshToolsPosition', {
            SPECIAL_SIGN_IMAGE_NUMBERS: {SPOT: -99},
            layoutSize, setStyles,
            document: {querySelector: () => ({getBoundingClientRect: () => ({top: 0})})}
        });
        refresh.call({
            signImages: 0, tools, cross,
            syncPrefillView: () => {}, refreshPageAttributeFromRect: () => {}
        });
        assert.equal(tools.style.top, expectedTop);
        assert.equal(tools.style.bottom, expectedBottom);
        assert.equal(tools.style.zIndex, 1031);
    });
}

for (const [right, desktop, expectedLeft] of [[650, true, undefined], [850, true, 'auto'], [850, false, undefined]]) {
    test(`extra tools flip within the workspace: right=${right}, desktop=${desktop}`, () => {
        const start = source.indexOf('    #displayMoreTools() {');
        const end = source.indexOf('\n    #deleteAllPagesSigns()', start);
        const method = source.slice(start, end).replace('#displayMoreTools', 'displayMoreTools');
        const menu = nativeElement({
            style: {removeProperty(name) { delete this[name]; }},
            getBoundingClientRect: () => ({right})
        });
        menu.classList.add('d-none');
        const toggle = vm.runInNewContext('({' + method + '}).displayMoreTools', {
            setStyles,
            window: {innerWidth: 1200, matchMedia: () => ({matches: desktop})},
            document: {
                querySelector: () => menu,
                getElementById: id => {
                    if (id === 'es-id-workspace-pdf') {
                        return {getBoundingClientRect: () => ({right: 700})};
                    }
                    return nativeElement();
                }
            }
        });
        toggle.call({id: 0});
        assert.equal(menu.style.left, expectedLeft);
        toggle.call({id: 0});
        assert.equal(menu.style.left, undefined);
        assert.equal(menu.style.right, undefined);
    });
}
