import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/signrequests/NexuProcessUi.js', import.meta.url), 'utf8');
const {NexuProcessUi} = await import('data:text/javascript,' + encodeURIComponent(source.replace(/^import .*;\n/gm, '')));

for (const config of [
    {ids: [1], massSignReportId: null, expected: '/user/signrequests/1'},
    {ids: [1], massSignReportId: 42, expected: '/user/signbooks'},
    {ids: [1, 2], massSignReportId: null, expected: '/user/signbooks'}
]) {
    test(`closing redirects only after completion: ${JSON.stringify(config)}`, () => {
        const modal = new EventTarget();
        const link = {href: '/user/signrequests/1'};
        const root = {closest: () => modal, querySelector: () => link};
        const ui = new NexuProcessUi(root);
        ui.getConfig = () => ({...config, urlProfil: 'user'});
        const states = [];
        ui.setProcessState = state => states.push(state);
        globalThis.window = {location: {href: '/current'}};
        modal.dispatchEvent(new Event('hidden.bs.modal'));
        assert.equal(window.location.href, '/current');
        ui.completeSignature();
        assert.deepEqual(states, ['success']);
        assert.equal(link.href, config.expected);
        assert.equal(window.location.href, '/current');
        modal.dispatchEvent(new Event('hidden.bs.modal'));
        assert.equal(window.location.href, config.expected);
        window.location.href = '/elsewhere';
        modal.dispatchEvent(new Event('hidden.bs.modal'));
        assert.equal(window.location.href, '/elsewhere');
    });
}

for (const [status, expected, retryHidden, userMessage] of [
    ['FAILED', 'failed', false], ['PARTIALLY_SUCCEEDED', 'partial', true],
    ['CANCELLED', 'cancelled', false], [undefined, 'unknown', true],
    ['FAILED', 'Support absent', false, 'Support absent']
]) {
    for (const fullScreen of [true, false]) {
        test(`local result ${status} is explicit in fullScreen=${fullScreen}`, () => {
            const heading = {};
            const description = {};
            let hidden;
            const retry = {classList: {toggle(name, value) { hidden = value; }}};
            const root = {dataset: {resultFailed: 'failed', resultPartial: 'partial', resultCancelled: 'cancelled',
                resultUnknown: 'unknown', resultVerify: 'verify documents before retry'},
                querySelector(selector) {
                    if (selector === '#es-id-error-text') return heading;
                    if (selector === '#es-id-error-description') return description;
                    return retry;
                }};
            const ui = new NexuProcessUi(root);
            ui.showDssClientResult({signatureStatus: status, userMessage});
            assert.equal(heading.textContent, expected);
            assert.equal(description.textContent, 'verify documents before retry');
            assert.equal(hidden, retryHidden);
        });
    }
}

for (const [returnUrl, expected] of [
    ['/user/signbooks?statusFilter=toSign&workflowFilter=4&page=2#results', '/user/signbooks?statusFilter=toSign&workflowFilter=4&page=2#results'],
    ['https://elsewhere.test/user/signbooks', '/user/signbooks'],
    ['/user/signrequests/1', '/user/signbooks'],
    ['', '/user/signbooks']
]) {
    test(`mass-sign cancellation restores only the originating dashboard: ${returnUrl}`, () => {
        const previousWindow = globalThis.window;
        try {
            globalThis.window = {location: {origin: 'https://signature.test', search: '?' + new URLSearchParams({returnUrl})}};
            const link = {href: '/user/signbooks'};
            const ui = new NexuProcessUi({querySelector: () => link});
            ui.getConfig = () => ({fullScreen: true, urlProfil: 'user'});
            ui.configureCancelReturn();
            assert.equal(link.href, expected);
            ui.getConfig = () => ({fullScreen: false, urlProfil: 'user'});
            link.href = '/unchanged';
            ui.configureCancelReturn();
            assert.equal(link.href, '/unchanged');
        } finally {
            globalThis.window = previousWindow;
        }
    });
}
