import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/users/UserUi.js', import.meta.url), 'utf8');
const start = source.indexOf('    applySignRequestParamsPreviewChrome() {');
const end = source.indexOf('\n    recenterSignRequestParamsPreview()', start);

test('preferred signature options override both horizontal anchors and keep their natural width', () => {
    const defaultTools = {style: {}};
    const extraTools = {
        style: {},
        classList: {remove(name) {assert.equal(name, 'd-none');}}
    };
    const apply = vm.runInNewContext('({' + source.slice(start, end) + '}).applySignRequestParamsPreviewChrome', {
        document: {getElementById(id) {
            if (id === 'es-id-default-tools_user-preview') return defaultTools;
            assert.equal(id, 'es-id-extra-tools_user-preview');
            return extraTools;
        }},
        setStyles(element, styles) {Object.assign(element.style, styles);}
    });
    const preview = {signRequestParams: {id: 'user-preview'}};
    apply.call(preview);
    assert.equal(preview.signRequestParams.keepExtraToolsVisible, true);
    assert.equal(defaultTools.style.display, 'none');
    assert.equal(extraTools.style.left, 'auto');
    assert.equal(extraTools.style.right, '30px');
    assert.equal(extraTools.style.width, 'max-content');
});

const placementSource = readFileSync(new URL('../../main/resources/static/js/prototypes/SignRequestParams.js', import.meta.url), 'utf8');

for (const persistent of [false, true]) {
    test(`clicking the extra text preserves tools only for preferences (${persistent})`, () => {
        let hidden = false;
        const self = {
            keepExtraToolsVisible: persistent,
            wantUnlock() {}, refreshToolsPosition() {},
            cross: {focus() {}}
        };
        const begin = placementSource.indexOf('function(e) {', placementSource.indexOf('["pointerdown","mousedown","click"]'));
        const end = placementSource.indexOf(', {signal: this.abortController.signal}', begin);
        const handler = vm.runInNewContext('(' + placementSource.slice(begin, end).replaceAll('#', '') + ')', {
            self,
            document: {getElementById() {
                return {classList: {add() {hidden = true;}}, setAttribute() {}};
            }}
        });
        handler({type: 'click', stopPropagation() {}, target: {closest() {return null;}}});
        assert.equal(hidden, !persistent);
    });

    test(`locking preserves tools only for preferences (${persistent})`, () => {
        const hidden = [];
        const tools = {classList: {add() {hidden.push('toolbar');}}};
        const begin = placementSource.indexOf('    lock() {');
        const end = placementSource.indexOf('\n    getBrowserZoom()', begin);
        const lock = vm.runInNewContext('({' + placementSource.slice(begin, end).replaceAll('#', '') + '}).lock', {
            document: {
                querySelector() {return {classList: {add() {hidden.push('menu');}}};},
                getElementById() {return {setAttribute() {}};}
            }
        });
        lock.call({
            keepExtraToolsVisible: persistent, locked: false, firstLaunch: true, tools,
            enableCrossResizable() {}, deactivateKeyboardPlacement() {},
            computeBgColor() {}, syncPrefillView() {}, fireEvent() {}
        });
        if (persistent) assert.deepEqual(hidden, []);
        else assert.deepEqual(hidden, ['menu', 'toolbar']);
    });
}
