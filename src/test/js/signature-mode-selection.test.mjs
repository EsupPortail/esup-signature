import {test} from 'node:test';
import assert from 'node:assert/strict';
import {SignaturePanelController} from '../../main/resources/static/js/modules/ui/signrequests/SignaturePanelController.js';
import {SignatureModeSelection, stageNexuPreference, commitNexuPreference} from '../../main/resources/static/js/modules/ui/signrequests/SignatureModeSelection.js';

const modes = [
    {value: 'imageStamp', level: 2, available: true},
    {value: 'userCert', level: 3, available: true},
    {value: 'nexuCert', level: 3, available: true}
];
function memory() {
    const data = new Map();
    return {getItem: key => data.get(key), setItem: (key, value) => data.set(key, value), removeItem: key => data.delete(key)};
}
function selection(preferred) {
    const storage = memory();
    if (preferred) storage.setItem('esup-signature.mode.42', preferred);
    return new SignatureModeSelection(storage, 42);
}
test('compatible last choice takes priority over minimum level', () => {
    assert.equal(selection('nexuCert').choose(modes, 2).value, 'nexuCert');
});
test('simple default uses lowest compatible level', () => {
    assert.equal(selection().choose(modes, 2).value, 'imageStamp');
});
test('advanced default excludes image stamp without overwriting preference', () => {
    const policy = selection('imageStamp');
    assert.equal(policy.choose(modes, 3).value, 'userCert');
    policy.commit('userCert');
    assert.equal(policy.read(), 'imageStamp');
});
test('qualified has no compatible mode; future level four requires no rule change', () => {
    const policy = selection('nexuCert');
    assert.equal(policy.choose(modes, 4), null);
    assert.equal(policy.choose([...modes, {value: 'future', level: 4, available: true}], 4).value, 'future');
});
test('qualified allows NexU and known qualified certificates but rejects advanced certificates', () => {
    const qualifiedModes = [
        {value: 'groupCert', level: 3, available: true},
        {value: 'sealCert', level: 4, available: true},
        {value: 'nexuCert', level: 4, available: true}
    ];
    const policy = selection('nexuCert');
    assert.equal(policy.choose(qualifiedModes, 4).value, 'nexuCert');
    assert.equal(policy.compatible(qualifiedModes[0], 4), false);
    assert.equal(policy.compatible(qualifiedModes[1], 3), true);
    qualifiedModes[2].available = false;
    assert.equal(policy.choose(qualifiedModes, 4).value, 'sealCert');
});
test('unavailable preference falls back and returns when available', () => {
    const policy = selection('nexuCert');
    assert.equal(policy.choose(modes.map(mode => ({...mode, available: mode.value !== 'nexuCert'})), 3).value, 'userCert');
    assert.equal(policy.choose(modes, 3).value, 'nexuCert');
});
test('explicit choice is not persisted before commit', () => {
    const policy = selection('nexuCert');
    policy.select('userCert');
    assert.equal(policy.choose(modes, 2).value, 'userCert');
    assert.equal(policy.read(), 'nexuCert');
    policy.commit('userCert');
    assert.equal(policy.read(), 'userCert');
});
for (const remember of [true, false]) {
    test(`panel submit persists the selected mode before launch when remember is ${remember}`, () => {
        const policy = selection('imageStamp');
        policy.setRemember(remember);
        const panel = {
            selection: policy,
            hiddenOnDesktop: false,
            media: {matches: true},
            ui: {
                getSelectedCertType: () => 'nexuCert',
                signatureFlowController: {
                    launchFromPanel() {
                        if (remember) {
                            assert.equal(policy.read(), 'nexuCert');
                        } else {
                            assert.equal(policy.read(), null);
                        }
                    }
                }
            }
        };
        SignaturePanelController.prototype.handlePrimaryLaunch.call(panel, {preventDefault() {}});
        assert.equal(new SignatureModeSelection(policy.storage, 42).read(), policy.read());
    });
}
test('storage failure does not prevent selection or signing', () => {
    const policy = new SignatureModeSelection({getItem() {throw Error();}, setItem() {throw Error();}}, 42);
    assert.equal(policy.choose(modes, 2).value, 'imageStamp');
    policy.select('userCert');
    assert.doesNotThrow(() => policy.commit('userCert'));
    assert.doesNotThrow(() => policy.setRemember(false));
});
test('disabled memory clears preference and restores the default mode', () => {
    const policy = selection('nexuCert');
    policy.select('userCert');
    policy.setRemember(false);
    assert.equal(policy.storage.getItem(policy.key), undefined);
    assert.equal(policy.choose(modes, 2).value, 'imageStamp');
    assert.equal(policy.choose(modes, 3).value, 'userCert');
    policy.commit('userCert');
    assert.equal(policy.storage.getItem(policy.key), undefined);
    const reloaded = new SignatureModeSelection(policy.storage, 42);
    assert.equal(reloaded.remember, false);
    assert.equal(reloaded.choose(modes, 2).value, 'imageStamp');
    policy.setRemember(true);
    policy.select('userCert');
    policy.commit('userCert');
    assert.equal(new SignatureModeSelection(policy.storage, 42).read(), 'userCert');
});
test('NexU preference commits only for matching successful documents', () => {
    globalThis.sessionStorage = memory();
    globalThis.localStorage = memory();
    const policy = selection('imageStamp');
    policy.select('nexuCert');
    stageNexuPreference(policy, [10]);
    assert.equal(localStorage.getItem(policy.key), undefined);
    commitNexuPreference([11]);
    assert.equal(localStorage.getItem(policy.key), undefined);
    stageNexuPreference(policy, [10]);
    commitNexuPreference(['10']);
    assert.equal(localStorage.getItem(policy.key), 'nexuCert');
});
test('disabled memory prevents NexU staging and a pending preference commit', () => {
    globalThis.sessionStorage = memory();
    globalThis.localStorage = memory();
    const policy = new SignatureModeSelection(localStorage, 42);
    policy.select('nexuCert');
    stageNexuPreference(policy, [10]);
    policy.setRemember(false);
    commitNexuPreference([10]);
    assert.equal(localStorage.getItem(policy.key), undefined);
    stageNexuPreference(policy, [10]);
    assert.equal(sessionStorage.getItem('esup-signature.pending-mode'), undefined);
});
