import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/modules/signrequests/SignRequestAttachment.js', import.meta.url), 'utf8');
const start = source.indexOf('            if (addAttachmentForm) {');
const block = source.slice(start, source.indexOf("            document.addEventListener('submit'", start));

function setup() {
    let submit;
    let finish;
    let requests = 0;
    let resets = 0;
    const reports = [];
    const messages = [];
    const button = {disabled: false};
    const context = vm.createContext({
        addAttachmentForm: {action: '/add-attachment/42', addEventListener: (type, callback) => {submit = callback;}, reset: () => {resets++;}},
        document: {getElementById: () => button, dispatchEvent: event => reports.push(event.detail)},
        CustomEvent: class {constructor(type, options) {this.detail = options.detail;}},
        FormData: class {},
        fetch: () => {requests++; return new Promise(resolve => {finish = resolve;});},
        attachmentsTbody: null, renderLinks() {}, updateEmptyState() {}, updateAttachmentValidationState() {},
        showMessage: (...args) => messages.push(args)
    });
    vm.runInContext(block, context);
    return {submit: () => submit({preventDefault() {}}), button, reports, messages,
        finish: response => finish(response), requests: () => requests, resets: () => resets};
}

for (const status of [200, 503]) {
    test(`duplicate submissions are blocked and controls restored after HTTP ${status}`, async () => {
        const form = setup();
        const first = form.submit();
        await form.submit();
        assert.equal(form.requests(), 1);
        assert.equal(form.button.disabled, true);
        form.finish({ok: status === 200, status, headers: {get: () => 'application/json'}, json: async () => ({message: 'result'})});
        await first;
        assert.equal(form.button.disabled, false);
        assert.equal(form.resets(), Number(status === 200));
        assert.equal(form.reports[1].status, status);
        let expectedType = 'error';
        if (status === 200) expectedType = 'success';
        assert.equal(form.messages[0][0], expectedType);
        const retry = form.submit();
        assert.equal(form.requests(), 2);
        form.finish({ok: false, status: 503, headers: {get: () => 'application/json'}, json: async () => ({message: 'result'})});
        await retry;
    });
}
