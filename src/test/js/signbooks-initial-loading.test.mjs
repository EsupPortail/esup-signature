import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/signbooks/ListSignBooksUi.js', import.meta.url), 'utf8');
const classSource = source.slice(source.indexOf('export class ListSignBooksUi'), source.indexOf("\ndocument.addEventListener('htmx:config"));

test('initial infinite loading starts even before HTMX processes the page', () => {
    const button = {};
    const processed = new WeakSet();
    let requests = 0;
    const context = vm.createContext({
        document: {getElementById: () => button},
        htmx: {
            process(element) { processed.add(element); },
            trigger(element, event) {
                assert.equal(event, 'es-next-page');
                assert.equal(element.esListSignBooksUi, context.list);
                if (processed.has(element)) requests++;
            }
        }
    });
    vm.runInContext(classSource.replace('export class', 'class')
        + '\nglobalThis.list = Object.create(ListSignBooksUi.prototype);', context);
    context.list.detectEndDiv();
    assert.equal(requests, 1);
    context.list.isLoadingPage = true;
    context.list.addToPage();
    assert.equal(requests, 1);
});

for (const scenario of [
    {name: 'connected WSS client', status: {hasRegisteredDssClient: true, hasConnectedDssClient: true}, available: true},
    {name: 'disconnected registered WSS client with local client', status: {hasRegisteredDssClient: true, hasConnectedDssClient: false}, legacy: true},
    {name: 'disconnected registered WSS client without local client', status: {hasRegisteredDssClient: true, hasConnectedDssClient: false}, legacy: true, localAvailable: false},
    {name: 'legacy client without WSS registration', status: {hasRegisteredDssClient: false}, legacy: true},
    {name: 'legacy fallback when status fails', status: null, legacy: true}
]) {
    test(`signature mode detection: ${scenario.name}`, async () => {
        let probes = 0;
        class Nexu {
            static async getDssClientStatus() { return scenario.status; }
            constructor(...args) {
                probes++;
                args[7](scenario.localAvailable !== false);
            }
        }
        const level = {};
        const unavailable = {};
        const input = {
            value: 'nexuCert', dataset: {}, disabled: true,
            closest: () => ({querySelectorAll: selector => {
                if (selector === '.es-signature-mode-level') return [level];
                return [unavailable];
            }})
        };
        const context = vm.createContext({Nexu});
        vm.runInContext(classSource.replace('export class', 'class')
            + '\nglobalThis.list = Object.create(ListSignBooksUi.prototype);', context);
        context.list.certTypeInputs = [input];
        await context.list.createNexuClient();
        let available = scenario.available;
        if (scenario.legacy) available = scenario.localAvailable !== false;
        assert.equal(input.dataset.modeAvailable, String(available));
        assert.equal(input.disabled, !available);
        assert.equal(level.hidden, !available);
        assert.equal(unavailable.hidden, available);
        assert.equal(probes, Number(Boolean(scenario.legacy)));
    });
}
