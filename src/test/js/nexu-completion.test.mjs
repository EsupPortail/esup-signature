import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/signrequests/NexuProcessUi.js', import.meta.url), 'utf8');
const {NexuProcessUi} = await import('data:text/javascript,' + encodeURIComponent(source.replace(/^import .*;\n/gm, '')));

for (const config of [
    {ids: [1], massSignReportId: null, expected: '/user/signrequests/1'},
    {ids: [1], massSignReportId: 42, expected: '/user/signbooks'},
    {ids: [1, 2], massSignReportId: null, expected: '/user/signbooks'},
    {ids: [1, 2], massSignReportId: 42, returnUrl: '/user/signbooks?statusFilter=toSign&page=2#results',
        expected: '/user/signbooks?statusFilter=toSign&page=2#results'},
    {ids: [1, 2], massSignReportId: 42, returnUrl: 'https://elsewhere.test/user/signbooks', expected: '/user/signbooks'}
]) {
    test(`closing redirects only after completion: ${JSON.stringify(config)}`, () => {
        const modal = new EventTarget();
        const link = Object.assign(new EventTarget(), {href: '/user/signrequests/1'});
        const root = {closest: () => modal, querySelector: selector => {
            if (selector === '#es-id-return2') return link;
            return null;
        }};
        const ui = new NexuProcessUi(root);
        ui.getConfig = () => ({...config, urlProfil: 'user'});
        const states = [];
        ui.setProcessState = state => states.push(state);
        globalThis.window = {location: {href: '/current', origin: 'https://signature.test', search: '?' + new URLSearchParams({returnUrl: config.returnUrl || ''})}, setTimeout: () => 1, clearTimeout() {}};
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

for (const interruption of ['none', 'click', 'close', 'detach']) {
    test(`successful signature returns after three seconds, interruption=${interruption}`, t => {
        t.mock.timers.enable({apis: ['setTimeout']});
        const previousWindow = globalThis.window;
        t.after(() => {globalThis.window = previousWindow;});
        globalThis.window = {setTimeout, clearTimeout, location: {href: '/current'}};
        const modal = new EventTarget();
        let clicks = 0;
        const link = Object.assign(new EventTarget(), {
            href: '/user/signrequests/1', isConnected: true,
            click() {clicks++; this.dispatchEvent(new Event('click'));}
        });
        let animation;
        const progress = {animate: (frames, options) => {animation = {frames, options};}};
        const root = {closest: () => modal, querySelector: selector => {
            if (selector === '#es-id-return2') return link;
            return progress;
        }};
        const ui = new NexuProcessUi(root);
        ui.getConfig = () => ({ids: [1], urlProfil: 'user'});
        ui.setProcessState = () => {};
        ui.completeSignature();
        assert.equal(animation.options.duration, 3000);
        assert.equal(animation.frames[1].transform, 'scaleX(0)');
        t.mock.timers.tick(2999);
        assert.equal(clicks, 0);
        if (interruption === 'click') link.dispatchEvent(new Event('click'));
        if (interruption === 'close') modal.dispatchEvent(new Event('hidden.bs.modal'));
        if (interruption === 'detach') link.isConnected = false;
        t.mock.timers.tick(1);
        if (interruption === 'none') assert.equal(clicks, 1);
        else assert.equal(clicks, 0);
    });
}

test('finalization blocks dashboard navigation and modal closing, warns on departure and restores controls', t => {
    const previousWindow = globalThis.window;
    t.after(() => {globalThis.window = previousWindow;});
    globalThis.window = new EventTarget();
    const close = {disabled: false};
    const modal = Object.assign(new EventTarget(), {querySelectorAll: () => [close]});
    const attributes = new Map();
    const classes = new Set();
    const link = {classList: {toggle(name, active) {
        if (active) classes.add(name);
        else classes.delete(name);
    }}, setAttribute: (name, value) => attributes.set(name, value), removeAttribute: name => attributes.delete(name)};
    const root = Object.assign(new EventTarget(), {
        closest: () => modal,
        querySelector: () => link
    });
    const ui = new NexuProcessUi(root);
    const attempt = ui.bindDssClientCancellation('device', 'preparation', '/');
    ui.setFinalizationGuard(true);
    assert.equal(close.disabled, true);
    assert.equal(classes.has('disabled'), true);
    assert.equal(attributes.get('aria-disabled'), 'true');
    assert.equal(attributes.get('tabindex'), '-1');
    for (const [target, type] of [[modal, 'hide.bs.modal'], [window, 'beforeunload'], [root, 'click']]) {
        const event = new Event(type, {cancelable: true});
        if (type === 'beforeunload') Object.defineProperty(event, 'returnValue', {value: undefined, writable: true});
        target.dispatchEvent(event);
        assert.equal(event.defaultPrevented, true);
    }
    window.dispatchEvent(new Event('pagehide'));
    assert.equal(attempt.cancelled, false);
    attempt.cleanup();
    assert.equal(close.disabled, false);
    assert.equal(classes.has('disabled'), false);
    assert.equal(attributes.has('aria-disabled'), false);
    const departure = new Event('beforeunload', {cancelable: true});
    window.dispatchEvent(departure);
    assert.equal(departure.defaultPrevented, false);
});
