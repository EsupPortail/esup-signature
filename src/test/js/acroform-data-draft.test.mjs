import assert from 'node:assert/strict';
import test from 'node:test';

import {SignWorkspaceController} from './helpers/signature-modules.mjs';

test('saves PDF drafts in order, including cleared values, through the OTP profile', async () => {
    const previousFetch = globalThis.fetch;
    const requests = [];
    let releaseFirst;
    let nextCommands = 0;
    globalThis.document = {body: {dataset: {esupSignrequestProfilePath: 'otp'}}};
    globalThis.fetch = async (url, options) => {
        requests.push({url, ...options});
        if (requests.length === 1) {
            await new Promise(resolve => { releaseFirst = resolve; });
        }
        return {ok: true};
    };
    const workspace = Object.assign(Object.create(SignWorkspaceController.prototype), {
        formId: null,
        signable: true,
        signRequestId: 42,
        csrf: {headerName: 'X-CSRF-TOKEN', token: 'token'},
        dataDraftSavePromise: Promise.resolve(),
        pdfViewer: {
            dataFields: [{name: 'name'}, {name: 'checkbox'}],
            savedFields: new Map([['name', 'Alice'], ['checkbox', 'on']])
        },
        executeNextCommand: () => nextCommands++
    });
    try {
        const firstSave = workspace.pushData(false);
        workspace.pdfViewer.savedFields.set('name', '');
        workspace.pdfViewer.savedFields.set('checkbox', 'off');
        const secondSave = workspace.pushData(false);
        await new Promise(resolve => setImmediate(resolve));
        assert.equal(requests.length, 1);
        assert.equal(nextCommands, 0);
        releaseFirst();
        await Promise.all([firstSave, secondSave]);
        assert.deepEqual(requests.map(request => JSON.parse(request.body)), [
            {name: 'Alice', checkbox: 'on'}, {name: '', checkbox: 'off'}
        ]);
        assert.equal(requests[0].url, '/otp/signrequests/42/draft-datas');
        assert.equal(requests[0].headers['X-CSRF-TOKEN'], 'token');
        assert.equal(nextCommands, 2);
    } finally {
        globalThis.fetch = previousFetch;
        delete globalThis.document;
    }
});

test('waits for field extraction and queued data and placement saves before submitting', async () => {
    const {SignatureFlowController} = await import('../../main/resources/static/js/modules/ui/signrequests/SignatureFlowController.js');
    let releaseFields;
    let releasePlacement;
    const events = [];
    const workspace = Object.assign(Object.create(SignWorkspaceController.prototype), {
        dataSavePromise: Promise.resolve(),
        dataDraftSavePromise: Promise.resolve(),
        pdfViewer: {pdfDoc: {
            numPages: 1,
            getPage: () => new Promise(resolve => {
                releaseFields = () => resolve({getAnnotations: () => []});
            })
        }, saveValues: () => events.push('fields')},
        pushData: async () => { events.push('data'); },
        signPlacementController: {
            draftSavePromise: new Promise(resolve => { releasePlacement = resolve; }),
            signRequestParamses: new Map()
        }
    });
    const flow = Object.assign(Object.create(SignatureFlowController.prototype), {
        signUi: {workspace, isPdf: false, currentSignType: 'hiddenVisa'},
        state: {},
        getContextualPassword: () => '',
        getContextualSignAll: () => false,
        sendData: () => events.push('sign')
    });
    const previousDocument = globalThis.document;
    globalThis.document = {getElementById: () => null};
    try {
        const save = workspace.saveData();
        const submit = flow.submitSignRequest();
        await new Promise(resolve => setImmediate(resolve));
        assert.deepEqual(events, []);
        releaseFields();
        await save;
        assert.deepEqual(events, ['fields', 'data']);
        releasePlacement();
        await submit;
        assert.deepEqual(events, ['fields', 'data', 'sign']);
    } finally {
        globalThis.document = previousDocument;
    }
});

test('a failed draft prevents signing and restores the launch controls', async () => {
    const {SignatureFlowController} = await import('../../main/resources/static/js/modules/ui/signrequests/SignatureFlowController.js');
    const previous = {document: globalThis.document, bootstrap: globalThis.bootstrap, esupDialog: globalThis.esupDialog, esupMessage: globalThis.esupMessage};
    let hidden = false;
    let disabled;
    let message;
    globalThis.document = {getElementById: () => ({})};
    globalThis.bootstrap = {Modal: {getOrCreateInstance: () => ({hide: () => { hidden = true; }})}};
    globalThis.esupDialog = {alert: options => { message = options.message; }};
    globalThis.esupMessage = key => key;
    const workspace = Object.assign(Object.create(SignWorkspaceController.prototype), {
        dataSavePromise: Promise.resolve(),
        dataDraftSavePromise: Promise.resolve().then(() => { throw new Error('HTTP 409'); })
    });
    const flow = Object.assign(Object.create(SignatureFlowController.prototype), {
        signUi: {workspace},
        setLaunchButtonsDisabled: value => { disabled = value; },
        sendData: () => assert.fail('Must not sign after a failed save')
    });
    try {
        await flow.submitSignRequest();
        assert.equal(hidden, true);
        assert.equal(disabled, false);
        assert.equal(message, 'dialog.message.draftSaveFailed');
    } finally {
        Object.assign(globalThis, previous);
    }
});

test('includes placement saves scheduled in a microtask and added while waiting', async () => {
    let releaseFirst;
    let releaseSecond;
    const placement = {draftSavePromise: Promise.resolve()};
    const workspace = Object.assign(Object.create(SignWorkspaceController.prototype), {
        dataSavePromise: Promise.resolve(),
        dataDraftSavePromise: Promise.resolve(),
        signPlacementController: placement
    });
    queueMicrotask(() => {
        placement.draftSavePromise = new Promise(resolve => { releaseFirst = resolve; });
    });
    let finished = false;
    const wait = workspace.waitForDraftSaves().then(() => { finished = true; });
    await new Promise(resolve => setImmediate(resolve));
    assert.equal(finished, false);
    placement.draftSavePromise = new Promise(resolve => { releaseSecond = resolve; });
    releaseFirst();
    await new Promise(resolve => setImmediate(resolve));
    assert.equal(finished, false);
    releaseSecond();
    await wait;
    assert.equal(finished, true);
});

test('double clicks launch only one signature while drafts are pending and until navigation', async () => {
    const {SignatureFlowController} = await import('../../main/resources/static/js/modules/ui/signrequests/SignatureFlowController.js');
    const previous = {document: globalThis.document, bootstrap: globalThis.bootstrap};
    globalThis.document = {querySelector: () => null, querySelectorAll: () => [], getElementById: () => null};
    globalThis.bootstrap = {Modal: {getOrCreateInstance: () => ({show() {}})}};
    let releaseDraft;
    let requests = 0;
    let confirmations = 0;
    const workspace = Object.assign(Object.create(SignWorkspaceController.prototype), {
        dataDraftSavePromise: new Promise(resolve => { releaseDraft = resolve; }),
        signPlacementController: {signRequestParamses: new Map()}
    });
    const flow = Object.assign(Object.create(SignatureFlowController.prototype), {
        signUi: {workspace, isPdf: false, currentSignType: 'hiddenVisa'},
        state: {},
        resolveRequestedNextUrl: () => null,
        requestContextualInfo: async () => { confirmations++; return true; },
        getContextualPassword: () => '',
        getContextualSignAll: () => false,
        sendData: () => { requests++; }
    });
    try {
        // Preflight already disables the buttons before calling launchSign.
        flow.setLaunchButtonsDisabled(true);
        flow.launchSign();
        flow.launchSign();
        await new Promise(resolve => setImmediate(resolve));
        assert.equal(confirmations, 1);
        assert.equal(requests, 0);
        releaseDraft();
        await new Promise(resolve => setImmediate(resolve));
        assert.equal(requests, 1);
        flow.launchSign();
        assert.equal(confirmations, 1);
        assert.equal(requests, 1);
        // Failure/cancellation restores controls and allows another attempt.
        flow.setLaunchButtonsDisabled(false);
        flow.launchSign();
        await new Promise(resolve => setImmediate(resolve));
        assert.equal(requests, 2);
    } finally {
        Object.assign(globalThis, previous);
    }
});
