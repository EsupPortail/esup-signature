import assert from 'node:assert/strict';
import test from 'node:test';

import {SignWorkspaceController} from './helpers/signature-modules.mjs';

test('saves PDF drafts in order, including cleared values, through the OTP profile', async () => {
    const previousFetch = globalThis.fetch;
    const requests = [];
    let releaseFirst;
    let nextCommands = 0;
    globalThis.document = {body: {dataset: {esupSignrequestProfilePath: 'otp'}}};
    globalThis.fetch = async (url, options) => {
        requests.push({url, ...options});
        if (requests.length === 1) {
            await new Promise(resolve => { releaseFirst = resolve; });
        }
        return {ok: true};
    };
    const workspace = Object.assign(Object.create(SignWorkspaceController.prototype), {
        formId: null,
        signable: true,
        signRequestId: 42,
        csrf: {headerName: 'X-CSRF-TOKEN', token: 'token'},
        dataDraftSavePromise: Promise.resolve(),
        pdfViewer: {
            dataFields: [{name: 'name'}, {name: 'checkbox'}],
            savedFields: new Map([['name', 'Alice'], ['checkbox', 'on']])
        },
        executeNextCommand: () => nextCommands++
    });
    try {
        const firstSave = workspace.pushData(false);
        workspace.pdfViewer.savedFields.set('name', '');
        workspace.pdfViewer.savedFields.set('checkbox', 'off');
        const secondSave = workspace.pushData(false);
        await new Promise(resolve => setImmediate(resolve));
        assert.equal(requests.length, 1);
        assert.equal(nextCommands, 0);
        releaseFirst();
        await Promise.all([firstSave, secondSave]);
        assert.deepEqual(requests.map(request => JSON.parse(request.body)), [
            {name: 'Alice', checkbox: 'on'}, {name: '', checkbox: 'off'}
        ]);
        assert.equal(requests[0].url, '/otp/signrequests/42/draft-datas');
        assert.equal(requests[0].headers['X-CSRF-TOKEN'], 'token');
        assert.equal(nextCommands, 2);
    } finally {
        globalThis.fetch = previousFetch;
        delete globalThis.document;
    }
});
