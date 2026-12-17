import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';

function load(name, scope) {
    const source = readFileSync(new URL(`../../main/resources/static/js/modules/ui/signrequests/${name}.js`, import.meta.url), 'utf8');
    const context = vm.createContext({document: {addEventListener() {}}, console, ...scope});
    vm.runInContext(source.replace(/^import .*;\n/gm, '').replace(`export class ${name}`, `class ${name}`) + `\nglobalThis.Type = ${name};`, context);
    return context.Type;
}

for (const connected of [true, false]) {
    test(`show detects the expected client with WSS connected=${connected}`, async () => {
        let probes = 0;
        let availability;
        const SignUi = load('SignUi', {Nexu: class {
            constructor(...args) { probes++; args[7](true); }
        }});
        const ui = Object.create(SignUi.prototype);
        ui.state = {currentSignType: "nexuSign"};
        Object.defineProperty(ui, 'signable', {value: true});
        ui.ensureSealCertificateSelection = () => {};
        ui.updateMobileCertTypeVisibility = () => {};
        ui.refreshDssClientSignStatus = async () => ({hasRegisteredDssClient: true, hasConnectedDssClient: connected});
        ui.applyDssClientSignStatus = () => { availability = true; };
        ui.setNexuCertAvailability = value => { availability = value; };
        ui.checkSignOptions();
        await Promise.resolve();
        assert.equal(probes, Number(!connected));
        assert.equal(availability, true);
        if (!connected) assert.equal(ui.legacyNexuAvailable, true);
    });
}

for (const transport of ['legacy', undefined]) {
    test(`signature launch respects transport ${transport}`, () => {
        let localStarts = 0;
        const NexuProcessUi = load('NexuProcessUi', {Nexu: class {
            constructor() { localStarts++; }
        }});
        const root = {dataset: {nexuTransport: transport}, querySelectorAll: () => [], closest: () => null, classList: {toggle() {}}};
        const ui = new NexuProcessUi(root);
        ui.setProcessState = () => {};
        ui.getConfig = () => ({dssClientMode: root.dataset.dssClientMode === 'true', legacyNexuEnabled: true});
        const status = {hasRegisteredDssClient: true, hasConnectedDssClient: false, devices: []};
        ui.applyDssClientStatus(status);
        ui.startNexu();
        assert.equal(localStarts, 1);
        // A WSS reconnection must not override the local client already selected on show.
        if (transport === 'legacy') {
            status.hasConnectedDssClient = true;
            status.devices = [{connected: true}];
            ui.applyDssClientStatus(status);
            assert.equal(root.dataset.dssClientMode, 'false');
        }
    });
}

test('legacy detection uses localhost:9795 and has a bounded timeout', async () => {
    let request;
    const Nexu = load('Nexu', {
        AbortSignal,
        setVisible() {},
        document: {querySelectorAll: () => [], getElementById: () => null},
        fetch: async (url, options) => {
            request = {url, options};
            return {ok: true, json: async () => ({version: '1.3.0'})};
        }
    });
    const client = Object.create(Nexu.prototype);
    client.bindingPorts = '9795';
    client.checkNexu = () => {};
    await client.checkNexuClient();
    assert.equal(request.url, 'http://localhost:9795/nexu-info');
    assert.ok(request.options.signal instanceof AbortSignal);
    assert.equal(client.detectedPort, '9795');
});

test('show passes the detected local transport to the signature modal before initialization', () => {
    const listeners = new Map();
    const root = {dataset: {}};
    let initialized = false;
    load('SignUi', {
        document: {addEventListener: (event, listener) => listeners.set(event, listener)},
        NexuProcessUi: {initWithin() {
            assert.equal(root.dataset.nexuTransport, 'legacy');
            initialized = true;
        }}
    });
    const ctx = {
        response: {raw: {ok: true}},
        nexuUi: {legacyNexuAvailable: true, nexuProcessModal: {querySelectorAll: () => [root]}}
    };
    listeners.get('htmx:after:swap')({detail: {ctx}});
    assert.equal(initialized, true);
});

for (const connected of [false, true]) {
    test(`local progress visibility after initial WSS state, connected=${connected}`, () => {
        let localStarts = 0;
        let hidden = false;
        let documentsHidden = false;
        const documents = {classList: {toggle(name, value) { assert.equal(name, 'd-none'); documentsHidden = value; }, add() {documentsHidden = true;}}};
        const surface = {classList: {toggle(name, value) { if (name === 'd-none') hidden = value; }}};
        const progress = {style: {}};
        const NexuProcessUi = load('NexuProcessUi', {Nexu: class {
            constructor() { localStarts++; }
        }});
        const root = {
            dataset: {dssClientMode: 'true', nexuRootUrl: 'http://localhost'}, closest: () => null,
            classList: {toggle() {}}, querySelector: selector => {
                if (selector === '#es-dss-client-documents') return documents;
                if (selector.startsWith('#es-dss-client-step') || selector === '#es-dss-client-manage-button') return null;
                return surface;
            },
            querySelectorAll(selector) {
                if (selector === '#es-dss-client-documents') return [documents];
                if (selector === '[data-nexu-view]' || selector === '[data-nexu-view~="active"]') return [progress];
                return [];
            }
        };
        const ui = new NexuProcessUi(root);
        ui.setProcessState('active');
        assert.equal(hidden, true);
        if (!connected) ui.applyDssClientStatus({hasRegisteredDssClient: true, hasConnectedDssClient: false});
        ui.startNexu();
        assert.equal(hidden, connected);
        assert.equal(documentsHidden, !connected);
        assert.equal(localStarts, Number(!connected));
        if (!connected) assert.equal(progress.style.display, '');
    });
}


test('a connected WSS client does not start signing before explicit mode selection', async () => {
    const NexuProcessUi = load('NexuProcessUi', {Nexu: {}});
    const root = {dataset: {nexuRootUrl: 'http://localhost'}, addEventListener() {}, querySelectorAll: () => []};
    const ui = new NexuProcessUi(root);
    let signatures = 0;
    ui.setProcessState = () => {};
    ui.refreshDssClientStatus = async () => ({hasConnectedDssClient: true, devices: [{connected: true}]});
    ui.startNexu = () => {};
    ui.startDssClientSignature = () => {signatures++;};
    ui.init();
    await Promise.resolve();
    assert.equal(signatures, 0);
});
