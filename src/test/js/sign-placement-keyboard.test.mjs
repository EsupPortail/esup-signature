import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/prototypes/SignRequestParams.js', import.meta.url), 'utf8');
const start = source.indexOf('    #handleKeydown(e) {');
const end = source.indexOf('\n    handleClipboardKeydown(e)', start);
const method = source.slice(start, end).replaceAll('this.#', 'this.').replace('#handleKeydown', 'handleKeydown');

function fixture(key, target = 'cross', shiftKey = false) {
    const calls = [];
    const cross = {};
    const tool = {focus: () => calls.push('tool')};
    let activeElement = cross;
    if (target === 'tool') activeElement = tool;
    if (target === 'input') activeElement = {tagName: 'INPUT'};
    activeElement.closest = () => null;
    cross.contains = () => target !== 'outside';
    const document = {activeElement};
    const handler = vm.runInNewContext('({' + method + '}).handleKeydown', {document, focusSignatureSubmit: () => calls.push('submit')});
    const placement = {
        cross,
        tools: {contains: element => element === tool, querySelectorAll: selector => {
            assert.equal(selector, 'button:enabled');
            return [Object.assign(tool, {getClientRects: () => [{}]})];
        }},
        isKeyboardPlacementActive: () => true,
        handleClipboardKeydown: () => false,
        lock: () => calls.push('lock')
    };
    const event = {key, shiftKey, preventDefault: () => calls.push('preventDefault'),
        stopPropagation: () => calls.push('stopPropagation')};
    return {calls, run: () => handler.call(placement, event)};
}

test('Tab from placement focuses the first available tool', () => {
    const f = fixture('Tab');
    f.run();
    assert.deepEqual(f.calls, ['preventDefault', 'tool']);
});

for (const target of ['cross', 'tool', 'input']) {
    test(`Escape from ${target} locks placement and focuses bottom submit`, () => {
        const f = fixture('Escape', target);
        f.run();
        assert.deepEqual(f.calls, ['preventDefault', 'stopPropagation', 'lock', 'submit']);
    });
}

test('leaving keyboard placement removes only its application semantics', () => {
    const start = source.indexOf('    #deactivateKeyboardPlacement() {');
    const end = source.indexOf('\n    #isKeyboardPlacementActive()', start);
    const method = source.slice(start, end).replace('#deactivateKeyboardPlacement', 'deactivateKeyboardPlacement');
    const deactivate = vm.runInNewContext('({' + method + '}).deactivateKeyboardPlacement', {
        activeKeyboardPlacementId: null
    });
    const removed = [];
    const placement = {id: 1, cross: {
        getAttribute: () => 'es-id-placement-keyboard-label',
        removeAttribute: attribute => removed.push(attribute)
    }};
    deactivate.call(placement);
    assert.deepEqual(removed, ['role', 'aria-labelledby', 'aria-describedby']);
    removed.length = 0;
    placement.cross.getAttribute = () => 'another-label';
    deactivate.call(placement);
    assert.deepEqual(removed, []);
});

const positionStart = source.indexOf('    positionBottomRight(targetPageNumber) {');
const positionEnd = source.indexOf('\n    changeSignSize(', positionStart);
const positionMethod = source.slice(positionStart, positionEnd).replaceAll('this.#', 'this.');

test('automatic placement uses the last page geometry at the current scale', () => {
    const calls = [];
    const signature = {
        currentScale: 1.5,
        getBrowserZoom: () => 2,
        signWidth: 100,
        signHeight: 60,
        getPageLayout: page => {
            assert.equal(page, 5);
            return {width: 900, height: 1200};
        },
        cross: {setAttribute: (name, value) => calls.push([name, value])},
        applyCurrentSignRequestParams: () => calls.push('apply'),
        refreshAllPagesSigns: () => {}
    };
    vm.runInNewContext('({' + positionMethod + '}).positionBottomRight').call(signature, 5);
    assert.equal(signature.signPageNumber, 5);
    assert.equal(signature.xPos, 199);
    assert.equal(signature.yPos, 339);
    assert.deepEqual(calls, [['page', 5], 'apply']);
});

for (const target of ['tool', 'outside']) {
    test(`arrow keys outside placement focus do not move the signature (${target})`, () => {
        const f = fixture('ArrowDown', target);
        assert.equal(f.run(), true);
        assert.deepEqual(f.calls, []);
    });
}

const workspaceSource = readFileSync(new URL('../../main/resources/static/js/modules/ui/signrequests/SignWorkspaceController.js', import.meta.url), 'utf8');
const activateStart = workspaceSource.indexOf('    activateSignPlacement(');
const activateEnd = workspaceSource.indexOf('\n    shouldDisplayCommentsOnLoad(', activateStart);

test('deferred activation does not unlock a placement after keyboard completion', () => {
    const frames = [];
    const activate = vm.runInNewContext('({' + workspaceSource.slice(activateStart, activateEnd) + '}).activateSignPlacement', {
        window: {requestAnimationFrame: callback => frames.push(callback)}
    });
    const signature = {locked: true, activatePlacement() { this.locked = false; }};
    const workspace = {
        signSpaceManager: {placeSignOnOverlappingSignSpace: () => false},
        updateAnnotationActionButtonsAvailability() {}
    };
    activate.call(workspace, signature, null);
    signature.locked = true;
    frames[0]();
    assert.equal(signature.locked, true);
});

const initialPositionStart = source.indexOf('        if(signRequestParamsModel == null ||');
const initialPositionEnd = source.indexOf('\n        if (!light &&', initialPositionStart);
const initializePosition = vm.runInNewContext('(function(signRequestParamsModel, scale, scrollTop) {'
    + source.slice(initialPositionStart, initialPositionEnd).replaceAll('this.#', 'this.') + '})');

for (const page of [1, 2, 3]) {
    for (const model of [{signImageNumber: 0}, {signImageNumber: -1}, null]) {
        test(`new placement ${JSON.stringify(model)} starts on page ${page}`, () => {
            const pageTop = (page - 1) * 1100;
            const placement = {
                signPageNumber: page, offset: pageTop, signWidth: 200, signScale: 0.5, currentScale: 1,
                getPageLayout: pageNumber => {
                    assert.equal(pageNumber, page);
                    return {top: pageTop, left: 0, width: 600};
                },
                getBrowserZoom: () => 1,
                getViewportHeight: () => 800
            };
            initializePosition.call(placement, model, 1, pageTop + 100);
            assert.equal(placement.xPos, 250);
            assert.equal(placement.yPos, 500);
        });
    }
}

test('initial placement preserves existing workflow coordinates', () => {
    const placement = {xPos: 12, yPos: 34};
    initializePosition.call(placement, {xPos: 12, yPos: 34}, 1, 1200);
    assert.equal(placement.xPos, 12);
    assert.equal(placement.yPos, 34);
});
