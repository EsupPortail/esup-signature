import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {nativeElement} from './helpers/native-element.mjs';

const source = readFileSync(new URL('../../main/resources/static/js/modules/utils/SelectUser.js', import.meta.url), 'utf8');
const {default: SelectUser} = await import('data:text/javascript,' + encodeURIComponent(source.replace(/^import .*;\n/gm, '')));

function fixture(withContainer) {
    const elements = new Map();
    const selectField = nativeElement({id: 'es-id-viewers'});
    const container = nativeElement();
    if (withContainer) elements.set('es-id-viewers-external-users', container);
    globalThis.document = {getElementById: id => elements.get(id) ?? null};
    let templateId;
    const detail = {};
    globalThis.cloneTemplate = id => {
        templateId = id;
        return {firstElementChild: {}, querySelector: () => detail};
    };
    const selectUser = Object.assign(Object.create(SelectUser.prototype), {
        selectField, checkList: null, flag: false,
        csrf: {parameterName: '_csrf', token: 'test'},
        slimSelect: {getSelected: () => ['user@example.org']}
    });
    return {selectUser, container, elements, detail, get templateId() { return templateId; }};
}

test('external user errors tolerate selects without an external users container', () => {
    const {selectUser} = fixture(false);
    assert.doesNotThrow(() => selectUser.displayExternalsError(new Error('Network error')));
});

test('selects explicitly disabling external checks skip the external user request', async () => {
    const {selectUser} = fixture(false);
    selectUser.selectField.setAttribute('data-es-check-external', 'false');
    let requests = 0;
    globalThis.fetch = async () => { requests++; return {ok: false, status: 503}; };
    await selectUser.displayTempUsers([]);
    assert.equal(requests, 0);
});

test('external checks remain enabled by default even without a container', async () => {
    const {selectUser} = fixture(false);
    let requests = 0;
    globalThis.fetch = async () => {
        requests++;
        return {ok: false, status: 503, headers: {get: () => null}};
    };
    await selectUser.displayTempUsers([]);
    assert.equal(requests, 1);
});

test('list lookup failures without an external users container do not reject', async () => {
    const {selectUser} = fixture(false);
    selectUser.flag = true;
    globalThis.fetch = async () => ({ok: false, status: 503});
    await selectUser.displayTempUsers([{value: 'list@example.org'}]);
});

for (const status of [500, 503]) {
    test(`external user HTTP ${status} errors display one alert without rejecting`, async () => {
        const f = fixture(true);
        globalThis.fetch = async () => ({
            ok: false, status, headers: {get: () => 'application/json'},
            json: async () => ({message: 'Server detail'})
        });
        await f.selectUser.displayTempUsers([]);
        assert.equal(f.container.children.length, 1);
        let expectedTemplate = 'es-id-external-user-retry-template';
        if (status === 500) expectedTemplate = 'es-id-external-user-error-template';
        assert.equal(f.templateId, expectedTemplate);
        assert.equal(f.detail.textContent, 'Server detail');
        f.elements.set('es-id-external-users-error-viewers', f.container.children[0].firstElementChild);
        await f.selectUser.displayTempUsers([]);
        assert.equal(f.container.children.length, 1);
    });
}

test('external user verification still renders successful responses when the container exists', async () => {
    const {selectUser} = fixture(true);
    const users = [{email: 'user@example.org'}];
    let rendered;
    selectUser.displayTempUsersSuccess = data => { rendered = data; };
    globalThis.fetch = async () => ({ok: true, json: async () => users});
    await selectUser.displayTempUsers([]);
    assert.deepEqual(rendered, users);
});

for (const template of [
    'user/workflows/show.html',
    'user/signrequests/includes/modals/update-signbook.html',
    'user/signrequests/includes/modals/show-modals.html',
    'admin/workflows/update.html'
]) {
    test(`${template} explicitly disables external checks for observers`, () => {
        const html = readFileSync(new URL(`../../main/resources/templates/${template}`, import.meta.url), 'utf8');
        const observers = [...html.matchAll(/<select\b[^>]*\bname="(?:viewers|viewersEmails)"[^>]*>/g)];
        assert.ok(observers.length > 0);
        for (const [select] of observers) {
            assert.match(select, /data-es-check-external="false"/);
        }
    });
}
