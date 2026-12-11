import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';

const script = readFileSync(new URL('../../main/resources/static/js/modules/bootstrap/NavBootstrap.js', import.meta.url), 'utf8');

for (const initiallyConnected of [false, true]) {
    test(`local NexU availability and server refresh (initial connection: ${initiallyConnected})`, async () => {
        const events = new Map();
        const classes = new Set(['text-bg-light', 'text-muted']);
        if (initiallyConnected) classes.add('text-bg-success');
        const hidden = {};
        const indicator = {
            classList: {
                contains: name => classes.has(name),
                remove: (...names) => names.forEach(name => classes.delete(name)),
                toggle(name, enabled) {
                    if (enabled) classes.add(name);
                    else classes.delete(name);
                }
            },
            querySelector: () => hidden
        };
        const badge = {};
        const elements = {
            'es-id-user-infos': {addEventListener: (name, callback) => events.set(name, callback)},
            'es-id-navbar-dss-client-status': {querySelector: () => badge},
            'es-id-navbar-dss-client-indicator': indicator
        };
        let serverConnected = false;
        runInNewContext(script, {
            document: {
                getElementById: id => elements[id],
                addEventListener: (name, callback) => events.set(name, callback)
            },
            esupMessage: key => key,
            fetch: async () => ({ok: true, json: async () => ({hasConnectedDssClient: serverConnected})})
        });
        events.get('DOMContentLoaded')();
        const availability = events.get('es:nexu-client-availability');
        availability({detail: {available: false}});
        assert.equal(classes.has('text-bg-success'), initiallyConnected);
        availability({detail: {available: true}});
        await events.get('show.bs.collapse')();
        assert.equal(classes.has('text-bg-success'), true);
        assert.equal(classes.has('text-muted'), false);
        assert.equal(classes.has('text-bg-light'), false);
        assert.equal(badge.className, 'badge text-bg-success');
        assert.equal(hidden.textContent, 'nav.dssClient.connected');
        availability({detail: {available: false}});
        assert.equal(classes.has('text-bg-success'), false);
        assert.equal(indicator.title, 'nav.dssClient.disconnected');
        serverConnected = true;
        await events.get('show.bs.collapse')();
        availability({detail: {available: false}});
        assert.equal(classes.has('text-bg-success'), true);
    });
}
