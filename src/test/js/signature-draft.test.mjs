import assert from 'node:assert/strict';
import test from 'node:test';

import {SignPlacementController, SignRequestParams, SignWorkspaceController} from './helpers/signature-modules.mjs';
import {SPECIAL_SIGN_IMAGE_NUMBERS} from '../../main/resources/static/js/modules/ui/signrequests/SignatureImageResolver.js';
import {nativeElement} from './helpers/native-element.mjs';
import {EventFactory} from '../../main/resources/static/js/modules/utils/EventFactory.js';


test('locking or finishing a drag saves signatures but excludes spots', () => {
    let saves = 0;
    const controller = Object.assign(Object.create(SignPlacementController.prototype), {
        scheduleDraftSave: () => saves++
    });
    const spot = Object.assign(new EventFactory(), {cross: nativeElement()});
    const signature = Object.assign(new EventFactory(), {cross: nativeElement()});
    controller.bindSignRequestParamsEvents(spot, SPECIAL_SIGN_IMAGE_NUMBERS.SPOT, SPECIAL_SIGN_IMAGE_NUMBERS.SPOT, false);
    controller.bindSignRequestParamsEvents(signature, 1, 0, false);

    spot.fireEvent('lock');
    assert.equal(saves, 0);
    signature.fireEvent('lock');
    assert.equal(saves, 1);
    spot.fireEvent('dragStop');
    assert.equal(saves, 1);
    signature.fireEvent('dragStop');
    assert.equal(saves, 2);
});
test('drafts exclude spots with the default image number and preserve signatures and annotations', () => {
    const spot = {
        id: SPECIAL_SIGN_IMAGE_NUMBERS.SPOT,
        signImageNumber: 0,
        synchronizePositionWithRenderedCross: () => assert.fail('A spot must not be serialized')
    };
    const signature = {id: 1, signImageNumber: 0, signScale: 0.5, signWidth: 100, signHeight: 50};
    const annotation = {id: 2, signImageNumber: -1, signScale: 1, signWidth: 20, signHeight: 20};
    const controller = Object.assign(Object.create(SignPlacementController.prototype), {
        signRequestParamses: new Map([[spot.id, spot], [signature.id, signature], [annotation.id, annotation]])
    });

    const draft = controller.buildDraftSignRequestParams();
    assert.deepEqual(draft.map(params => params.signImageNumber), [0, -1]);
    assert.equal(draft[0].signWidth, 200);
    assert.equal(draft[0].signHeight, 100);

    controller.signRequestParamses = new Map([[spot.id, spot]]);
    assert.deepEqual(controller.buildDraftSignRequestParams(), []);
});

test('visa configuration fills extra text without creating a standalone text annotation', () => {
    const params = SignRequestParams.resolveVisaSignatureParams({visaSignatureParams: {
        addWatermark: false,
        addExtra: true,
        extraDate: true,
        isExtraText: true,
        extraText: 'Viser par : ',
        signImageNumber: 0
    }});

    assert.equal(params.extraText, 'Viser par : ');
    assert.equal(params.textPart, null);
    assert.equal(params.extraDate, true);
    assert.equal(params.signImageNumber, 0);
    assert.equal(params.isExtraText, true);
    assert.equal(SignRequestParams.resolveVisaSignatureParams({visaSignatureParams: null}), null);
});
test('visa draft preserves edited text and controls and restores as a signature', async () => {
    const params = SignRequestParams.resolveVisaSignatureParams({visaSignatureParams: {
        extraText: 'Viser par : ', extraDate: true, signImageNumber: 0
    }}, {
        id: 1, signPageNumber: 2, signImageNumber: 2,
        extraText: 'Viser par : Alice', textPart: null, isExtraText: true,
        addWatermark: true, addExtra: true, extraDate: false, addImage: false
    });
    const placement = Object.assign(Object.create(SignPlacementController.prototype), {
        signRequestParamses: new Map([[1, params]])
    });
    const [draft] = placement.buildDraftSignRequestParams();
    let restored;
    const workspace = Object.assign(Object.create(SignWorkspaceController.prototype), {
        signPlacementController: {
            addText: () => assert.fail('A visa must restore as a signature'),
            addSign: (...args) => { restored = args; }
        }
    });

    await workspace.restoreDraftSignRequestParam(draft);

    assert.deepEqual(restored.slice(0, 5), [2, true, 2, null, 'signature']);
    assert.equal(restored[5].extraText, 'Viser par : Alice');
    assert.equal(restored[5].textPart, null);
    assert.equal(restored[5].extraDate, false);
    assert.equal(restored[5].addWatermark, true);
    assert.equal(restored[5].addImage, false);
});

test('standalone text annotations, including empty text, restore through addText', async () => {
    for (const textPart of ['', 'Annotation']) {
        const draft = {signPageNumber: 3, textPart, signImageNumber: 0};
        let restored;
        const workspace = Object.assign(Object.create(SignWorkspaceController.prototype), {
            signPlacementController: {
                addText: (...args) => { restored = args; },
                addSign: () => assert.fail('A text annotation must restore through addText')
            }
        });

        await workspace.restoreDraftSignRequestParam(draft);

        assert.deepEqual(restored, [3, draft]);
    }
});

test('cleared visa draft text is not replaced by the configured default', () => {
    const params = SignRequestParams.resolveVisaSignatureParams({visaSignatureParams: {
        extraText: 'Viser par : ', isExtraText: true, signImageNumber: 0
    }}, {extraText: '', isExtraText: false, signImageNumber: 2});

    assert.equal(params.extraText, '');
    assert.equal(params.isExtraText, false);
    assert.equal(params.signImageNumber, 2);
});

test('duplicate uses copy then paste and keeps an independent snapshot', () => {
    const controller = Object.assign(new EventFactory(), {
        buildSignRequestParamsSnapshot: SignPlacementController.prototype.buildSignRequestParamsSnapshot,
        copySignPlacement: SignPlacementController.prototype.copySignPlacement,
        pasteSignPlacement: SignPlacementController.prototype.pasteSignPlacement,
        duplicateSignPlacement: SignPlacementController.prototype.duplicateSignPlacement
    });
    const source = {
        id: 7, signPageNumber: 2, signImageNumber: -1, signScale: 0.5,
        signWidth: 20, signHeight: 30, xPos: 100, yPos: 200,
        fontSize: 22, allPages: true, pdSignatureFieldName: 'Signature1'
    };
    const pasted = [];
    controller.addEventListener('pastePlacement', params => pasted.push(params));
    controller.duplicateSignPlacement(source);
    source.xPos = 999;
    source.fontSize = 10;
    controller.pasteSignPlacement();

    assert.equal(pasted.length, 2);
    assert.equal(pasted[0].id, undefined);
    assert.equal(pasted[0].pdSignatureFieldName, null);
    assert.equal(pasted[0].signWidth, 40);
    assert.equal(pasted[0].fontSize, 22);
    assert.equal(pasted[0].allPages, true);
    assert.deepEqual(pasted.map(params => [params.xPos, params.yPos]), [[100, 200], [100, 200]]);
    assert.equal(controller.placementClipboard.xPos, 100);
});

test('copy excludes spot and paraphe placements; empty paste does nothing', () => {
    const controller = Object.assign(Object.create(SignPlacementController.prototype), {
        placementClipboard: null,
        fireEvent: () => assert.fail('Nothing should be pasted')
    });
    assert.equal(controller.pasteSignPlacement(), false);
    assert.equal(controller.copySignPlacement({id: SPECIAL_SIGN_IMAGE_NUMBERS.SPOT}), false);
    assert.equal(controller.copySignPlacement({id: 1, signImageNumber: SPECIAL_SIGN_IMAGE_NUMBERS.PARAPHE}), false);
});

test('clipboard shortcuts require placement focus and preserve native editing and text selection', t => {
    t.after(() => { delete globalThis.document; delete globalThis.window; });
    const placement = Object.assign(Object.create(SignRequestParams.prototype), {
        cross: {contains: element => element?.placement === true},
        tools: {contains: element => element?.tools === true},
        fireEvent: (name, [request]) => { request.handled = true; }
    });
    let selectedText = '';
    let prevented = 0;
    globalThis.window = {getSelection: () => ({toString: () => selectedText})};
    globalThis.document = {activeElement: {placement: true, closest: () => null}};
    const event = {key: 'c', ctrlKey: true, preventDefault: () => prevented++};
    assert.equal(placement.handleClipboardKeydown(event), true);
    assert.equal(prevented, 1);
    for (const activeElement of [
        {placement: false, closest: () => null},
        {placement: true, closest: () => ({tagName: 'TEXTAREA'})},
        {tools: true, closest: () => ({className: 'modal'})}
    ]) {
        document.activeElement = activeElement;
        assert.equal(placement.handleClipboardKeydown(event), false);
    }
    document.activeElement = {placement: true, closest: () => null};
    selectedText = 'PDF selection';
    assert.equal(placement.handleClipboardKeydown(event), false);
    selectedText = '';
    assert.equal(placement.handleClipboardKeydown({...event, altKey: true}), false);
    assert.equal(placement.handleClipboardKeydown({...event, repeat: true}), false);
    assert.equal(placement.handleClipboardKeydown({...event, ctrlKey: false, metaKey: true}), true);
    placement.fireEvent = () => {};
    assert.equal(placement.handleClipboardKeydown({...event, key: 'v'}), false);
    assert.equal(prevented, 2);
});

test('paste reuses draft restoration, focuses the copy and saves it', async () => {
    const calls = [];
    const params = {signPageNumber: 2, signImageNumber: -1, xPos: 100, yPos: 200};
    const placement = {
        restorePlacementAppearance: restored => assert.equal(restored, params),
        placeNearCopySource: (x, y) => {
            assert.deepEqual([x, y], [100, 200]);
            calls.push('position');
        },
        simulateDrop: () => calls.push('drop'),
        activatePlacement: () => calls.push('activate'),
        cross: nativeElement({focus: () => calls.push('focus')})
    };
    const workspace = Object.assign(Object.create(SignWorkspaceController.prototype), {
        isPdf: true, pdfRenderComplete: true,
        signPlacementController: {
            addSign: (...args) => { assert.equal(args[5], params); return placement; },
            scheduleDraftSave: () => calls.push('save')
        },
        updateAnnotationActionButtonsAvailability: () => calls.push('refresh')
    });
    await workspace.pasteSignPlacement(params);
    assert.deepEqual(calls, ['position', 'drop', 'activate', 'focus', 'save', 'refresh']);
    workspace.addCommentEnabled = true;
    await workspace.pasteSignPlacement(params);
    assert.equal(calls.length, 6);
});

test('queued pastes finish restoring before the next placement starts', async () => {
    const calls = [];
    let releaseFirst;
    const first = new Promise(resolve => { releaseFirst = resolve; });
    const workspace = Object.assign(Object.create(SignWorkspaceController.prototype), {
        placementPastePromise: Promise.resolve(),
        pdfViewer: {pageNum: 2},
        pasteSignPlacement: async params => {
            calls.push(`start ${params.id}`);
            assert.equal(params.signPageNumber, params.id === 1 ? 2 : 3);
            if (params.id === 1) await first;
            calls.push(`end ${params.id}`);
        }
    });
    workspace.queuePasteSignPlacement({id: 1, signPageNumber: 1});
    workspace.pdfViewer.pageNum = 3;
    workspace.queuePasteSignPlacement({id: 2, signPageNumber: 1});
    await Promise.resolve();
    assert.deepEqual(calls, ['start 1']);
    releaseFirst();
    await workspace.placementPastePromise;
    assert.deepEqual(calls, ['start 1', 'end 1', 'start 2', 'end 2']);
});

test('paste remains available after locking the copied placement without intercepting native inputs', t => {
    t.after(() => { delete globalThis.document; delete globalThis.window; });
    const pasted = [];
    const source = Object.assign(new EventFactory(), {
        id: 1, signImageNumber: 0, signWidth: 20, signHeight: 20, xPos: 50, yPos: 100,
        cross: nativeElement(),
        synchronizePositionWithRenderedCross: () => {}
    });
    const controller = Object.assign(new EventFactory(), {
        ...Object.fromEntries(['buildSignRequestParamsSnapshot', 'copySignPlacement', 'pasteSignPlacement', 'handlePasteKeydown', 'bindSignRequestParamsEvents']
            .map(name => [name, SignPlacementController.prototype[name]])),
        scheduleDraftSave: () => {}
    });
    controller.bindSignRequestParamsEvents(source, 1, 0, false);
    controller.addEventListener('pastePlacement', params => pasted.push(params));
    source.fireEvent('clipboard', [{}]);
    source.fireEvent('lock');
    const body = {closest: () => null};
    globalThis.document = {body, activeElement: body, querySelector: () => null};
    globalThis.window = {getSelection: () => ({toString: () => ''})};
    let prevented = 0;
    const event = {key: 'v', ctrlKey: true, preventDefault: () => prevented++};
    assert.equal(controller.handlePasteKeydown(event), true);
    assert.equal(pasted.length, 1);
    assert.equal(pasted[0].xPos, 50);
    for (const activeElement of [
        {closest: () => ({tagName: 'TEXTAREA'})},
        {closest: () => ({className: 'modal'})}
    ]) {
        document.activeElement = activeElement;
        assert.equal(controller.handlePasteKeydown(event), false);
    }
    document.activeElement = {tagName: 'BUTTON', closest: () => null};
    assert.equal(controller.handlePasteKeydown({...event, ctrlKey: false, metaKey: true}), true);
    assert.equal(prevented, 2);
});

test('the document paste listener leaves unrelated keystrokes to the browser', t => {
    const controller = Object.assign(Object.create(SignPlacementController.prototype), {
        abortController: new AbortController(),
        getScrollContainer: () => null,
        handlePasteKeydown: () => false
    });
    globalThis.window = new EventTarget();
    globalThis.document = Object.assign(new EventTarget(), {readyState: 'complete'});
    t.after(() => {
        controller.abortController.abort();
        SignPlacementController.clipboardController = null;
        delete globalThis.document;
        delete globalThis.window;
    });
    controller.initListeners();
    const event = new Event('keydown', {cancelable: true});
    Object.defineProperty(event, 'key', {value: 'a'});
    assert.equal(document.dispatchEvent(event), true);
    assert.equal(event.defaultPrevented, false);
});

test('placement save failures remain visible to the signing barrier and a later save can retry', async () => {
    let attempts = 0;
    const controller = Object.assign(Object.create(SignPlacementController.prototype), {
        signRequestId: 42,
        draftSavePromise: Promise.resolve(),
        buildDraftSignRequestParams: () => [],
        saveDraftSignRequestParams: async () => {
            attempts++;
            if (attempts === 1) throw new Error('HTTP 409');
        }
    });
    controller.scheduleDraftSave();
    await Promise.resolve();
    await assert.rejects(controller.draftSavePromise, /HTTP 409/);
    controller.scheduleDraftSave();
    await Promise.resolve();
    await controller.draftSavePromise;
    assert.equal(attempts, 2);
});
