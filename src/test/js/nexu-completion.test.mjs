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
