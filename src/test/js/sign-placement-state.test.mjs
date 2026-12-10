import assert from 'node:assert/strict';
import test from 'node:test';

import {SignPlacementController} from './helpers/signature-modules.mjs';

function controller(overrides = {}) {
    return Object.assign(Object.create(SignPlacementController.prototype), {
        isOtp: false,
        signatureStepRequested: false,
        syncAddSignButtonState: () => {},
        ...overrides
    });
}

test('an existing signature does not request another image selection', () => {
    const placement = controller({
        hasStartedSignaturePlacement: () => true
    });

    placement.refreshSteps();

    assert.equal(placement.signatureStepRequested, false);
    assert.equal(placement.requiresSignatureImageSelection(null), false);
});

test('annotation tools never request a signature image', () => {
    const placement = controller({
        isOtp: true,
        signatureStepRequested: true
    });

    assert.equal(placement.requiresSignatureImageSelection(null), false);
    assert.equal(placement.requiresSignatureImageSelection('annotation'), false);
});

test('every annotation tool identifies its placement explicitly', async () => {
    const calls = [];
    const placement = controller({
        addSign: (...args) => {
            calls.push(args);
            return Promise.resolve(null);
        }
    });

    placement.addCheckImage(2);
    placement.addTimesImage(2);
    placement.addCircleImage(2);
    placement.addMinusImage(2);
    await placement.addText(2);

    assert.equal(calls.length, 5);
    calls.forEach(args => assert.equal(args[4], 'annotation'));
});

test('image selection remains available for explicit signature insertion', () => {
    assert.equal(controller({isOtp: true}).requiresSignatureImageSelection('signature'), true);
    assert.equal(controller({signatureStepRequested: true}).requiresSignatureImageSelection('signature'), true);
    assert.equal(controller().requiresSignatureImageSelection('signature'), false);
});

test('panel actions focus and delete the requested placement', () => {
    const calls = [];
    const attributes = new Map();
    const element = {
        getBoundingClientRect: () => ({top: 620, height: 80}),
        hasAttribute: name => attributes.has(name),
        setAttribute: (name, value) => attributes.set(name, value),
        focus: options => calls.push(['focus', options])
    };
    const workspace = {
        scrollTop: 200,
        clientHeight: 400,
        getBoundingClientRect: () => ({top: 120}),
        scrollTo: options => calls.push(['workspace-scroll', options])
    };
    const sign = {
        cross: element,
        deletePlacement: () => calls.push(['delete'])
    };
    const placement = controller({
        signRequestParamses: new Map([[7, sign]]),
        getScrollContainer: () => workspace
    });

    assert.equal(placement.focusSignPlacement(7), true);
    assert.equal(placement.deleteSignPlacement(7), true);
    assert.equal(placement.focusSignPlacement(99), false);
    assert.equal(placement.deleteSignPlacement(99), false);
    assert.deepEqual(calls.map(call => call[0]), ['workspace-scroll', 'focus', 'delete']);
    assert.deepEqual(calls[0][1], {top: 540, behavior: 'smooth'});
    assert.equal(attributes.get('tabindex'), '-1');
    assert.deepEqual(calls[1][1], {preventScroll: true});
});

function signatureStorage(values = {}) {
    const entries = new Map(Object.entries(values));
    return {getItem: key => entries.get(key) ?? null};
}

function withSignatureStorage(session, local, action) {
    const previousSession = globalThis.sessionStorage;
    const previousLocal = globalThis.localStorage;
    globalThis.sessionStorage = signatureStorage(session);
    globalThis.localStorage = signatureStorage(local);
    try {
        action();
    } finally {
        globalThis.sessionStorage = previousSession;
        globalThis.localStorage = previousLocal;
    }
}

test('global defaults initialize signatures while preserving workflow position and selected image', () => {
    withSignatureStorage({defaultSignatureParams: JSON.stringify({addExtra: true, extraName: true})}, {}, () => {
        const model = controller().buildInitialSignRequestParamsModel({xPos: 12, yPos: 34, addExtra: false, extraName: false}, 2, false);
        assert.equal(model.addExtra, true);
        assert.equal(model.extraName, true);
        assert.equal(model.xPos, 12);
        assert.equal(model.yPos, 34);
        assert.equal(model.signImageNumber, 2);
    });
});

test('local signature settings take precedence over global defaults including false values', () => {
    withSignatureStorage({defaultSignatureParams: JSON.stringify({addExtra: true, extraName: true, extraText: 'default'})},
        {addExtra: 'false', extraName: 'false', extraDate: 'true', extraText: 'false'}, () => {
            const model = controller().buildInitialSignRequestParamsModel(null, 0, false);
            assert.equal(model.addExtra, false);
            assert.equal(model.extraName, false);
            assert.equal(model.extraDate, true);
            assert.equal(model.extraText, '');
        });
});

test('favorites retain their existing priority and global defaults do not apply to initials', () => {
    const defaults = JSON.stringify({addExtra: true});
    withSignatureStorage({defaultSignatureParams: defaults, favoriteSignRequestParams: JSON.stringify({addExtra: false})}, {}, () => {
        assert.equal(controller().buildInitialSignRequestParamsModel(null, 0, false).addExtra, false);
        assert.equal(controller().buildInitialSignRequestParamsModel(null, 0, true).addExtra, undefined);
    });
});


test('forced appearance bypasses stored defaults and favorites while preserving placement', () => {
    withSignatureStorage({
        defaultSignatureParams: JSON.stringify({signScale: 9, xPos: 999}),
        favoriteSignRequestParams: JSON.stringify({signScale: 8, xPos: 888})
    }, {addWatermark: 'false'}, () => {
        const placement = controller({signatureUiConfig: {forceSignRequestParams: {addWatermark: true}}});
        const model = placement.buildInitialSignRequestParamsModel({xPos: 12, yPos: 34, signScale: 0.5}, 2, false);
        assert.deepEqual(model, {xPos: 12, yPos: 34, signScale: 0.5, signImageNumber: 2});
        assert.deepEqual(placement.buildInitialSignRequestParamsModel(null, 0, false), {signImageNumber: 0});
    });
});


test('external users without edit permission cannot add annotations regardless of step rules', () => {
    for (const currentStepMultiSign of [true, false]) {
        const placement = controller({
            editable: false,
            currentStepMultiSign,
            currentStepSingleSignWithAnnotation: true,
            currentSignRequestParamses: []
        });
        assert.equal(placement.canAddAnnotations(), false);
    }
});

test('edit permission preserves the annotation restrictions of the current step', () => {
    const placement = controller({
        editable: true,
        currentStepMultiSign: false,
        currentStepSingleSignWithAnnotation: false,
        currentSignRequestParamses: []
    });
    assert.equal(placement.canAddAnnotations(), false);
    placement.currentStepSingleSignWithAnnotation = true;
    assert.equal(placement.canAddAnnotations(), true);
});
