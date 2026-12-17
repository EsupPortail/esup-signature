import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {SignatureFlowController} from '../../main/resources/static/js/modules/ui/signrequests/SignatureFlowController.js';
import {nativeElement} from './helpers/native-element.mjs';

// Exercise the modal orchestration independently of the workspace and PDF imports.
globalThis.document = {addEventListener() {}};
const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/signrequests/SignUi.js', import.meta.url), 'utf8');
const {SignUi} = await import('data:text/javascript,' + encodeURIComponent(source.replace(/^import .*;\n/gm, '')));

function fixture() {
    const elements = new Map();
    const element = selector => {
        if (!elements.has(selector)) elements.set(selector, nativeElement({
            replaceChildren(...children) { this.children = children; }, remove() {}, prepend() {},
            append(...children) { this.children.push(...children); },
            toggleAttribute() {}, querySelector: element,
            dataset: {optionTitle: 'Documents', cancelLabel: 'Cancel', continueLabel: 'Continue', clientLabel: 'All'},
        }));
        return elements.get(selector);
    };
    const modal = element('modal');
    let shown = 0;
    let resets = 0;
    const instance = {show() { shown++; }, hide() { modal.dispatchEvent(new Event('hidden.bs.modal')); }};
    globalThis.bootstrap = {Modal: {getInstance: () => instance, getOrCreateInstance: () => instance}};
    globalThis.document = {getElementById: () => null, createElement: () => nativeElement({append(...children) { this.children.push(...children); }})};
    globalThis.cloneTemplate = () => ({firstElementChild: element('content')});
    let requestedIds;
    globalThis.htmx = {trigger(content) { requestedIds = content.esNexuRequest.ids; content.esNexuRequest.resolve(true); }};
    const ui = Object.assign(Object.create(SignUi.prototype), {
        nexuProcessModal: modal, nexuProcessLoading: element('loading'),
        nexuProcessContent: element('process'), nexuProcessError: element('error'),
        signatureFlowController: {setContextualSignAll(value) { ui.signAll = value; }, resetLaunchUiState() { resets++; }}
    });
    return {ui, element, get shown() { return shown; }, get requestedIds() { return requestedIds; }, get resets() { return resets; }};
}

test('NexU uses its modal for preparation even when no document choice is required', async () => {
    const f = fixture();
    assert.equal(await f.ui.showNexuPreparation(false), true);
    assert.equal(f.ui.nexuPreparing, true);
    assert.equal(f.shown, 1);
    assert.equal(await f.ui.openNexuProcessModal([42, 43]), true);
    assert.deepEqual(f.requestedIds, [42, 43]);
    assert.equal(f.ui.nexuPreparing, false);
    assert.equal(f.resets, 1);
});

test('document selection stays in NexU and continues with the selected scope', async () => {
    const f = fixture();
    const result = f.ui.showNexuPreparation(true);
    f.element('#es-id-sign-context-all').checked = true;
    const actions = f.element('content').children.at(-1);
    actions.children[1].dispatchEvent(new Event('click'));
    assert.equal(await result, true);
    assert.equal(f.ui.signAll, true);
    assert.equal(f.ui.nexuPreparing, true);
    assert.equal(f.shown, 1);
});

test('canceling document selection does not start preparation', async () => {
    const f = fixture();
    const result = f.ui.showNexuPreparation(true);
    f.element('content').children.at(-1).children[0].dispatchEvent(new Event('click'));
    assert.equal(await result, false);
    assert.equal(f.ui.nexuPreparing, false);
});

test('preparation failures remain inside NexU and allow closing it', () => {
    const f = fixture();
    f.ui.setNexuPreparing(true);
    const flow = Object.assign(Object.create(SignatureFlowController.prototype), {
        signUi: f.ui, signatureSubmissionStarted: true, setLaunchButtonsDisabled() {}
    });
    flow.showPreparationError('Save failed');
    const alert = f.ui.nexuProcessError.children[0];
    assert.equal(alert.textContent, 'Save failed');
    assert.equal(alert.id, 'es-id-nexu-preparation-error-message');
    assert.equal(alert.className, 'alert alert-danger mb-0');
    assert.equal(alert.getAttribute('role'), 'alert');
    assert.equal(f.ui.nexuProcessError.classList.contains('d-none'), false);
    assert.equal(f.ui.nexuPreparing, false);
    assert.equal(flow.signatureSubmissionStarted, false);
});

test('contextual NexU information bypasses the separate confirmation dialog', async () => {
    const flow = Object.assign(Object.create(SignatureFlowController.prototype), {
        contextualPassword: '', contextualSignAll: null,
        signUi: {nexuProcessModal: {}, nbPendingSignRequests: 3,
            getSelectedCertType: () => 'nexuCert',
            showNexuPreparation: async needsSignAll => { assert.equal(needsSignAll, true); return true; }}
    });
    assert.equal(await flow.requestContextualInfo(), true);
});

test('NexU waits for the signature panel to finish closing before opening', async () => {
    const f = fixture();
    const panel = new EventTarget();
    globalThis.document.getElementById = () => panel;
    globalThis.bootstrap.Modal.getInstance = () => ({_isTransitioning: true});
    const result = f.ui.showNexuPreparation(false);
    assert.equal(f.shown, 0);
    panel.dispatchEvent(new Event('hidden.bs.modal'));
    assert.equal(await result, true);
    assert.equal(f.shown, 1);
});

test('each NexU launch clears the previous local window position before showing the modal', async () => {
    const f = fixture();
    const dialog = f.element('.modal-dialog');
    for (let launch = 0; launch < 2; launch++) {
        dialog.classList.add('es-dss-client-dialog-local');
        globalThis.bootstrap.Modal.getOrCreateInstance = () => ({show() {
            assert.equal(dialog.classList.contains('es-dss-client-dialog-local'), false);
        }});
        assert.equal(await f.ui.showNexuPreparation(false), true);
    }
});
