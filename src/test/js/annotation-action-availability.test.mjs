import assert from 'node:assert/strict';
import test from 'node:test';

import {readFileSync} from 'node:fs';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/signrequests/SignWorkspaceController.js', import.meta.url), 'utf8');
const context = vm.createContext({document: {getElementById: () => null, body: {classList: {contains: () => false}}}});
vm.runInContext(source.slice(source.indexOf('export class ')).replace('export class ', 'class ')
    + '\nglobalThis.SignWorkspaceController = SignWorkspaceController;', context);
const {SignWorkspaceController} = context;

test('annotation tools stay disabled on every page while a signature is placed', () => {
    const states = [];
    const workspace = Object.assign(Object.create(SignWorkspaceController.prototype), {
        isPdf: true,
        pdfRenderComplete: true,
        editable: true,
        spotAddAllowed: true,
        pdfViewer: {pageNum: 1},
        signPlacementController: {signRequestParamses: new Map([
            [1, {isSign: true, signImageNumber: 0, signPageNumber: 2}]
        ])},
        toolbar: {setAnnotationActionButtonsDisabled: (...disabled) => states.push(disabled)}
    });

    for (const page of [1, 2, 3]) {
        workspace.pdfViewer.pageNum = page;
        workspace.updateAnnotationActionButtonsAvailability();
    }
    assert.deepEqual(states, [[true, true], [true, true], [true, true]]);

    workspace.signPlacementController.signRequestParamses.clear();
    workspace.updateAnnotationActionButtonsAvailability();
    assert.deepEqual(states.at(-1), [false, false]);

    workspace.signPlacementController.signRequestParamses.set(999999, {
        isSign: true, signImageNumber: 999999, signPageNumber: 3
    });
    workspace.updateAnnotationActionButtonsAvailability();
    assert.deepEqual(states.at(-1), [false, false]);

    workspace.pdfRenderComplete = false;
    workspace.updateAnnotationActionButtonsAvailability();
    assert.deepEqual(states.at(-1), [true, true]);
});

test('signature mode keeps insertion tools hidden when editing is forbidden', () => {
    for (const editable of [false, true]) {
        const insertionTool = {visible: null};
        context.setVisible = (element, visible) => {
            if (element != null) element.visible = visible;
        };
        context.document.querySelectorAll = selector => {
            if (selector === '#es-id-insert-btn-div, #insert-btn') return [insertionTool];
            return [];
        };
        const workspace = Object.assign(Object.create(SignWorkspaceController.prototype), {
            editable,
            isPdf: false,
            signPlacementController: {},
            disableAllModes() {},
            setToolsBarDisabled() {},
            refreshToolbarAccessibility() {},
            setSignSpacesDroppableEnabled() {},
            toggleDNone() {},
            hideAllPostits() {},
            updateAnnotationActionButtonsAvailability() {}
        });
        workspace.enableSignMode();
        assert.equal(insertionTool.visible, editable);
    }
});
