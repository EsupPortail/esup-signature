import {test} from 'node:test';
import assert from 'node:assert/strict';
import {SignatureFlowController} from '../../main/resources/static/js/modules/ui/signrequests/SignatureFlowController.js';

function controller(remember = true) {
    const data = new Map([['esup-signature.gotoNext', 'true']]);
    globalThis.window = {localStorage: {
        getItem: key => data.get(key),
        setItem: (key, value) => data.set(key, value),
        removeItem: key => data.delete(key)
    }};
    const flow = Object.assign(Object.create(SignatureFlowController.prototype), {
        signUi: {signaturePanel: {selection: {remember}}},
        gotoNextStorageKey: 'esup-signature.gotoNext',
        gotoNextPreference: null
    });
    return {flow, data};
}

test('disabling memory clears gotoNext and synchronizes the default value', () => {
    const {flow, data} = controller();
    assert.equal(flow.getStoredGotoNextPreference(), true);
    flow.signUi.signaturePanel.selection.remember = false;
    let synchronized;
    flow.syncAllGotoNextPreferences = value => { synchronized = value; };
    flow.resetGotoNextPreference();
    assert.equal(flow.getStoredGotoNextPreference(), false);
    assert.equal(data.has(flow.gotoNextStorageKey), false);
    assert.equal(synchronized, false);
    flow.storeGotoNextPreference(true);
    assert.equal(flow.getStoredGotoNextPreference(), true);
    assert.equal(data.has(flow.gotoNextStorageKey), false);
});

test('disabled memory ignores stored gotoNext before the panel is created', () => {
    const {flow, data} = controller();
    flow.signUi.signaturePanel = null;
    globalThis.document = {body: {dataset: {esupUserId: '42'}}};
    data.set('esup-signature.mode.remember.42', 'false');
    assert.equal(flow.getStoredGotoNextPreference(), false);
    flow.storeGotoNextPreference(false);
    assert.equal(data.get(flow.gotoNextStorageKey), 'true');
});

test('re-enabling memory saves the current gotoNext choice', () => {
    const {flow, data} = controller(false);
    flow.storeGotoNextPreference(false);
    flow.signUi.signaturePanel.selection.remember = true;
    flow.storeGotoNextPreference(flow.getStoredGotoNextPreference());
    assert.equal(data.get(flow.gotoNextStorageKey), 'false');
});
