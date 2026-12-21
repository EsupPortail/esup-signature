import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {SignPlacementController} from './helpers/signature-modules.mjs';

const source = readFileSync(new URL('../../main/resources/static/js/modules/signrequests/SignRequest.js', import.meta.url), 'utf8')
    .replace(/^import .*;\n/gm, '');

for (const viewer of [false, true]) {
    test(`placement controller reads the viewer flag from the rendered page (viewer=${viewer})`, t => {
        const previousDocument = globalThis.document;
        globalThis.document = {body: {dataset: {esupOtpViewer: String(viewer)}}, getElementById: () => null};
        t.after(() => { globalThis.document = previousDocument; });
        for (const method of ['initializeSpecialSignImageNumbers', 'initListeners', 'refreshSteps', 'syncAddSignButtonState']) {
            t.mock.method(SignPlacementController.prototype, method, () => {});
        }
        t.mock.method(SignPlacementController.prototype, 'getCurrentScrollTop', () => 0);
        const placement = new SignPlacementController(null, null, false, false, null, ['default-image'],
            null, null, false, false, true, null, null);
        assert.equal(placement.isOtpViewer, viewer);
        placement.abortController.abort();
    });

    test(`first connection starts the help tour only for non-viewers (viewer=${viewer})`, () => {
        let tours = 0;
        let started = 0;
        const listeners = new Map();
        const document = {
            body: {dataset: {esupOtpViewer: String(viewer), esupSignrequestHelpEnabled: 'true', esupSignrequestHelpOtp: 'true'}},
            documentElement: {dataset: {}},
            addEventListener: (name, listener) => listeners.set(name, listener),
            removeEventListener: name => listeners.delete(name)
        };
        runInNewContext(source, {
            document, window: {},
            sessionStorage: {getItem: () => JSON.stringify({uiParams: {signRequestHelp: false}})},
            SignRequestHelp: class {
                constructor(done) { assert.equal(done, false); tours++; }
                autoStart() { started++; }
            }
        });
        if (viewer) {
            assert.equal(listeners.size, 0);
        } else {
            listeners.get('globalUiReady')();
        }
        assert.equal(tours, Number(!viewer));
        assert.equal(started, Number(!viewer));
    });

    for (const readyState of ['loading', 'complete']) {
        test(`one signature image does not prompt a viewer (${readyState}, viewer=${viewer})`, async t => {
            const previousDocument = globalThis.document;
            const previousWindow = globalThis.window;
            const placement = Object.assign(Object.create(SignPlacementController.prototype), {
                abortController: new AbortController(), isOtpViewer: viewer, signImages: ['default-image'],
                getScrollContainer: () => null, getCurrentScrollTop: () => 0,
                userSignatureUpdatedHandler() {}, userSignatureDeletedHandler() {},
                popUserUi() { prompts++; }
            });
            let prompts = 0;
            globalThis.window = new EventTarget();
            globalThis.document = Object.assign(new EventTarget(), {readyState});
            t.after(() => {
                placement.abortController.abort();
                SignPlacementController.clipboardController = null;
                globalThis.document = previousDocument;
                globalThis.window = previousWindow;
            });
            placement.initListeners();
            document.dispatchEvent(new Event('DOMContentLoaded'));
            await Promise.resolve();
            assert.equal(prompts, Number(!viewer));
        });
    }
}

test('viewer modal guard also blocks explicit requests for a signature visual', () => {
    const placement = Object.create(SignPlacementController.prototype);
    placement.isOtpViewer = true;
    Object.defineProperty(placement, 'userUI', {get: () => assert.fail('Viewer must not initialize signature UI')});
    assert.doesNotThrow(() => placement.popUserUi());
});
