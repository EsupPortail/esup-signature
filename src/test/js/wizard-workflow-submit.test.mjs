import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/WizUi.js', import.meta.url), 'utf8');

for (const pending of [true, false]) {
    for (const success of [true, false]) {
        test(`workflow submission accepts JSON success and plain text errors (pending=${pending}, success=${success})`, async () => {
            const alerts = [];
            const location = {};
            let enabled = false;
            const context = vm.createContext({
                document: {addEventListener() {}, querySelectorAll: () => []},
                location,
                esupDialog: {alert: options => alerts.push(options)},
                fetch: async (url, options) => {
                    assert.ok(url.includes('/wiz-init-workflow/42?pending=' + pending));
                    assert.ok(options.headers.Accept.includes('application/json'));
                    assert.ok(options.headers.Accept.includes('text/plain'));
                    assert.equal(options.headers['Content-Type'], 'application/json');
                    assert.equal(options.method, 'POST');
                    assert.equal(options.body, '[]');
                    return {ok: success, status: 400, text: async () => 'workflow error'};
                }
            });
            vm.runInContext(source.replace(/^import .*;\n/gm, '').replace('export class WizUi', 'globalThis.WizUi = class WizUi'), context);
            const ui = Object.create(context.WizUi.prototype);
            Object.assign(ui, {
                newSignBookId: 42, csrf: {parameterName: '_csrf', token: 'token'},
                disableButtons() {}, enableButtons() { enabled = true; },
                buildSteps: () => [], workflowErrorMessage: text => text
            });
            await ui.workflowSignSubmitLastStepData(pending);
            if (success) {
                assert.equal(location.href, '/user/signbooks/42');
                assert.equal(enabled, false);
                assert.equal(alerts.length, 0);
            } else {
                assert.equal(location.href, undefined);
                assert.equal(enabled, true);
                assert.equal(alerts[0].message, 'workflow error');
            }
        });
    }
}
