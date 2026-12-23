import {test} from 'node:test';
import assert from 'node:assert/strict';
import {SignatureFlowController} from '../../main/resources/static/js/modules/ui/signrequests/SignatureFlowController.js';

for (const width of [390, 1399, 1400, 1920]) {
    for (const checked of [false, true]) {
        test(`signature modal focus at ${width}px with selected mode: ${checked}`, t => {
            const modal = new EventTarget();
            const focused = [];
            const certType = {checked, disabled: false, focus: () => focused.push('mode')};
            const comment = {focus: () => focused.push('comment')};
            const originalDocument = globalThis.document;
            const originalWindow = globalThis.window;
            t.after(() => {
                globalThis.document = originalDocument;
                globalThis.window = originalWindow;
            });
            globalThis.window = {matchMedia: query => {
                assert.equal(query, '(min-width: 1400px)');
                return {matches: width >= 1400};
            }};
            globalThis.document = {
                querySelector: selector => {
                    if (selector === '#es-id-signature-panel-host') return modal;
                    if (selector === '#es-id-sign-comment') return comment;
                    return null;
                },
                querySelectorAll: () => [certType]
            };
            let preferencesInitialized = false;
            const flow = Object.assign(Object.create(SignatureFlowController.prototype), {
                initGotoNextPreferenceBinding: () => { preferencesInitialized = true; }
            });
            flow.initSignModalLifecycle();
            modal.dispatchEvent(new Event('shown.bs.modal'));
            assert.equal(preferencesInitialized, true);
            let expected = [];
            if (width >= 1400) {
                if (checked) {
                    expected = ['comment'];
                } else {
                    expected = ['mode'];
                }
            }
            assert.deepEqual(focused, expected);
        });
    }
}
