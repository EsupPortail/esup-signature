import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/signrequests/SignatureFlowController.js', import.meta.url), 'utf8');
const {SignatureFlowController} = await import('data:text/javascript,' + encodeURIComponent(source.replace(/^import .*;\n/gm, '')));

for (const mode of [
    {value: 'imageStamp', level: 2, allowed: false},
    {value: 'userCert', level: 3, allowed: true},
    {value: 'nexuCert', level: 4, allowed: true}
]) {
    for (const scenario of [
        {slots: [], repeatable: false, images: [], allowed: mode.allowed},
        {slots: [{ready: false}], repeatable: false, images: [], allowed: false},
        {slots: [], repeatable: true, images: [], allowed: mode.allowed},
        {slots: [{ready: false}], repeatable: true, images: [], allowed: false},
        {slots: [{ready: false}], repeatable: false, images: [{}], allowed: false}
    ]) {
        test(`${mode.value}: ${JSON.stringify(scenario)}`, async () => {
            globalThis.document = {querySelector: selector => {
                if (selector.startsWith('#es-id-sign-space_')) {
                    return null;
                }
                return {dataset: {level: String(mode.level), modeAvailable: "true", compatible: "true"}, disabled: true};
            },
                getElementById: () => ({dataset: {title: ''}})};
            globalThis.esupMessage = key => key;
            const dialogs = [];
            globalThis.esupDialog = {confirm: options => dialogs.push(options), alert: options => dialogs.push(options)};
            // Supply template helpers through the same module evaluation used by the browser.
            const moduleSource = 'const cloneTemplate = () => ({firstElementChild: {}}); const templateHtml = () => "";\n' + source.replace(/^import .*;\n/gm, '');
            const {SignatureFlowController: Controller} = await import('data:text/javascript,' + encodeURIComponent(moduleSource));
            const flow = Object.assign(Object.create(Controller.prototype), {signUi: {currentSignType: 'signature', isPdf: true, nbPendingSignRequests: 1, stepRepeatable: scenario.repeatable,
                workspace: {signPlacementController: {lockSigns() {}, getActiveSigns: () => scenario.images}, saveData() {}, workflow: false,
                    // Text and checkbox annotations do not fill a signature image slot.
                    checkSignsPositions: () => 0, currentSignRequestParamses: scenario.slots}}});
            flow.setLaunchButtonsDisabled = () => {};
            flow.checkAttachement = async () => true;
            let insertions = 0;
            flow.activateAddSignButton = () => { insertions++; };
            const launches = [];
            flow.confirmLaunchSignModal = forcePanel => launches.push(forcePanel);
            flow.prepareLaunchSign(false);
            await new Promise(resolve => setImmediate(resolve));
            assert.equal(dialogs.length, 1);
            assert.equal(typeof dialogs[0].buttons === 'object', scenario.allowed);
            if (scenario.allowed) {
                // Closing via cross, backdrop or Escape must only cancel the launch.
                for (const target of [undefined, {closest: () => null}]) {
                    dialogs[0].callback(false, {target});
                    assert.equal(insertions, 0);
                    assert.deepEqual(launches, []);
                }
                dialogs[0].callback(false, {target: {closest: () => ({})}});
                assert.equal(insertions, 1);
                dialogs[0].callback(true);
                await new Promise(resolve => setImmediate(resolve));
                assert.deepEqual(launches, [false]);
            } else {
                dialogs[0].callback();
                assert.equal(insertions, 0);
                assert.deepEqual(launches, []);
            }
        });
    }
}

test('hidden visa permits signing without an image; absent or unavailable modes do not', () => {
    const flow = Object.assign(Object.create(SignatureFlowController.prototype), {signUi: {currentSignType: 'hiddenVisa'}});
    assert.equal(flow.canSignWithoutImage(), true);
    flow.signUi.currentSignType = 'signature';
    globalThis.document = {querySelector: () => null};
    assert.equal(flow.canSignWithoutImage(), false);
    globalThis.document = {querySelector: () => ({disabled: true, dataset: {level: '4', modeAvailable: 'false'}})};
    assert.equal(flow.canSignWithoutImage(), false);
    globalThis.document = {querySelector: () => ({dataset: {level: '4', modeAvailable: 'true', compatible: 'false'}})};
    assert.equal(flow.canSignWithoutImage(), false);
});
