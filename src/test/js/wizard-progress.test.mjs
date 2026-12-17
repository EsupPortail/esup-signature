import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/WizUi.js', import.meta.url), 'utf8');
const context = vm.createContext({document: {addEventListener() {}}});
vm.runInContext(source.replace(/^import .*;\n/gm, '').replace('export class WizUi', 'globalThis.WizUi = class WizUi'), context);
function step(state) {
    const classes = new Set([state].filter(Boolean));
    return {
        classes, attributes: {},
        classList: {
            contains: value => classes.has(value),
            toggle(value, enabled) { if (enabled) classes.add(value); else classes.delete(value); }
        },
        setAttribute(key, value) { this.attributes[key] = value; },
        removeAttribute(key) { delete this.attributes[key]; }
    };
}
function wizard(states) {
    const steps = states.map(step);
    const ui = Object.create(context.WizUi.prototype);
    ui.div = {querySelectorAll(selector) {
        assert.equal(selector, '.es-wizard-progress');
        return [{children: steps}];
    }};
    return {ui, steps};
}
test('wizard preserves the server step and exposes only one current step', () => {
    const {ui, steps} = wizard(['complete', 'active', '']);
    ui.syncWizardProgress();
    assert.deepEqual(steps.map(s => [...s.classes]), [['complete'], ['active'], ['disabled']]);
    assert.deepEqual(steps.map(s => s.attributes['aria-current']), [undefined, 'step', undefined]);
});
test('forward and backward navigation restores completed and upcoming steps', () => {
    const {ui, steps} = wizard(['active', 'disabled']);
    ui.syncWizardProgress(2);
    assert.deepEqual(steps.map(s => [...s.classes]), [['complete'], ['active']]);
    ui.syncWizardProgress(1);
    assert.deepEqual(steps.map(s => [...s.classes]), [['active'], ['disabled']]);
    assert.deepEqual(steps.map(s => s.attributes['aria-current']), ['step', undefined]);
});

for (const [name, progressId, states, validationStep, editingStep] of [
    ['self signature', '#es-id-wiz-self-sign-progress', ['active', 'disabled'], 2, 1],
    ['fast signature', '#es-id-wiz-fast-sign-progress', ['complete', 'active', 'disabled'], 3, 2]
]) {
    test(`${name} activates validation during submission and restores editing after failure`, () => {
        const {ui, steps} = wizard(states);
        ui.fastSignStep = editingStep;
        ui.div.querySelector = selector => selector === progressId;
        const queryProgress = ui.div.querySelectorAll;
        ui.div.querySelectorAll = selector => {
            if (selector === '.es-wizard-progress') return queryProgress(selector);
            return [];
        };
        context.document.querySelectorAll = () => [];
        const controls = [];
        ui.fileInput = {adapter: {setControlsDisabled: disabled => controls.push(disabled)}};
        ui.disableButtons();
        assert.deepEqual(controls, [true]);
        assert.equal(steps[validationStep - 1].attributes['aria-current'], 'step');
        assert.equal(steps.filter(step => step.classes.has('active')).length, 1);
        assert.ok(steps.slice(0, validationStep - 1).every(step => step.classes.has('complete')));
        ui.enableButtons();
        assert.deepEqual(controls, [true, false]);
        assert.equal(steps[editingStep - 1].attributes['aria-current'], 'step');
        assert.equal(steps[validationStep - 1].classes.has('disabled'), true);
    });
}
