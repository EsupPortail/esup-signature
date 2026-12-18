import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';
import {nativeElement} from './helpers/native-element.mjs';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/WizUi.js', import.meta.url), 'utf8');
const context = vm.createContext({document: {addEventListener() {}}});
vm.runInContext(source.replace(/^import .*;\n/gm, '').replace('export class WizUi', 'globalThis.WizUi = class WizUi'), context);

function wizard() {
    const ui = Object.create(context.WizUi.prototype);
    const calls = [];
    Object.assign(ui, {
        modal: nativeElement(), modalController: new AbortController(),
        div: {querySelectorAll: () => []},
        selfSignDisplayForm: () => calls.push('self'),
        fastSignDisplayForm: () => calls.push('fast'),
        workflowSignDisplayForm: () => calls.push('workflow'),
        afterDisplay: () => calls.push('afterDisplay'),
        manageMinMaxLevels() {}, syncWizardProgress() {}, requestModalFocus() {},
        handleFragmentFailure: ctx => calls.push(ctx.error.message)
    });
    return {ui, calls};
}

for (const type of ['self', 'fast', 'workflow']) {
    for (const visible of [false, true]) {
        test(`${type} initializes after both fragment arrival and modal display (visible=${visible})`, () => {
            const {ui, calls} = wizard();
            if (visible) ui.modal.classList.add('show');
            const ctx = {response: {raw: {ok: true}}, wizardStart: type};
            ui.initializeFragment(ctx);
            if (!visible) assert.deepEqual(calls, []);
            ui.modal.classList.add('show');
            ui.modal.dispatchEvent(new Event('shown.bs.modal'));
            ui.modal.dispatchEvent(new Event('shown.bs.modal'));
            const expected = [type];
            if (type === 'fast') expected.push('afterDisplay');
            assert.deepEqual(calls, expected);
        });
    }
}

test('closing the wizard cancels its deferred initialization', () => {
    const {ui, calls} = wizard();
    ui.initializeFragment({response: {raw: {ok: true}}, wizardStart: 'fast'});
    ui.modalController.abort();
    ui.modal.classList.add('show');
    ui.modal.dispatchEvent(new Event('shown.bs.modal'));
    assert.deepEqual(calls, []);
});

test('deferred initialization failures retain the existing error handling', () => {
    const {ui, calls} = wizard();
    ui.fastSignDisplayForm = () => {throw new Error('initialization failed');};
    ui.initializeFragment({response: {raw: {ok: true}}, wizardStart: 'fast'});
    ui.modal.classList.add('show');
    ui.modal.dispatchEvent(new Event('shown.bs.modal'));
    assert.deepEqual(calls, ['initialization failed']);
});
