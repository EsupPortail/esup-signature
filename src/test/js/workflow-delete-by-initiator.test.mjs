import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/workflows/WorkflowUi.js', import.meta.url), 'utf8');

for (const checked of [true, false]) {
    test(`initiator deletion follows system ownership (initially ${checked})`, () => {
        let onChange;
        const ownerSystem = {checked, addEventListener(event, callback) {
            assert.equal(event, 'change');
            onChange = callback;
        }};
        const allowDeleteByInitiator = {checked: true};
        const elements = {'es-id-owner-system': ownerSystem, 'es-allow-delete-by-initiator-input': allowDeleteByInitiator};
        const context = vm.createContext({document: {getElementById: id => elements[id]}});
        vm.runInContext(source.replace(/^import .*;\n/gm, '').replace('export class WorkflowUi', 'globalThis.WorkflowUi = class WorkflowUi'), context);
        const ui = Object.create(context.WorkflowUi.prototype);
        ui.initAllowDeleteByInitiator();
        assert.equal(allowDeleteByInitiator.disabled, !checked);
        assert.equal(allowDeleteByInitiator.checked, checked);
        ownerSystem.checked = !checked;
        onChange();
        assert.equal(allowDeleteByInitiator.disabled, checked);
        assert.equal(allowDeleteByInitiator.checked, false);
        ownerSystem.checked = checked;
        onChange();
        assert.equal(allowDeleteByInitiator.disabled, !checked);
        assert.equal(allowDeleteByInitiator.checked, false);
        delete elements['es-id-owner-system'];
        assert.doesNotThrow(() => ui.initAllowDeleteByInitiator());
    });
}
