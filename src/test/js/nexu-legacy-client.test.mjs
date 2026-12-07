import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {register} from 'node:module';

register('./helpers/htmx-boundary-loader.mjs', import.meta.url);
const {Nexu} = await import('../../main/resources/static/js/modules/ui/signrequests/Nexu.js');
const script = readFileSync(new URL('./fixtures/nexu-legacy-client.js', import.meta.url), 'utf8');

function client(t) {
    const scope = {};
    runInNewContext(script, scope);
    t.mock.method(Nexu, 'getGlobalScope', () => scope);
    let request;
    class ClientRequest {
        constructor() { request = this; }
        open(method, url) { this.method = method; this.url = url; }
        setRequestHeader() {}
        send(body) { this.body = body; }
    }
    const previousRequest = globalThis.XMLHttpRequest;
    globalThis.XMLHttpRequest = ClientRequest;
    t.after(() => {
        if (previousRequest === undefined) {
            delete globalThis.XMLHttpRequest;
        } else {
            globalThis.XMLHttpRequest = previousRequest;
        }
    });
    return {scope, request: () => request};
}

test('legacy certificates script works without jQuery', t => {
    const fixture = client(t);
    let result;
    Nexu.getClientFunction('nexu_get_certificates')(value => result = value, assert.fail);
    const request = fixture.request();
    assert.equal(fixture.scope.$, undefined);
    assert.equal(request.url, 'http://localhost:9795/rest/certificates');
    assert.equal(request.method, 'POST');
    assert.deepEqual(JSON.parse(request.body), {});
    request.status = 200;
    request.responseText = '{"response":{"certificates":[]}}';
    request.onload();
    assert.deepEqual(result, {response: {certificates: []}});
});

test('legacy signing preserves token, key, digest and bytes', t => {
    const fixture = client(t);
    Nexu.getClientFunction('nexu_sign_with_token_infos')('token', 'key', 'YWJj', 'SHA256', () => {}, assert.fail);
    assert.equal(fixture.request().url, 'http://localhost:9795/rest/sign');
    assert.deepEqual(JSON.parse(fixture.request().body), {
        tokenId: {id: 'token'}, keyId: 'key', toBeSigned: {bytes: 'YWJj'}, digestAlgorithm: 'SHA256'
    });
});

test('legacy transport reports HTTP, JSON and network failures', t => {
    const fixture = client(t);
    let failures = 0;
    Nexu.getClientFunction('nexu_get_certificates')(assert.fail, error => {
        assert.equal(error, fixture.request());
        failures++;
    });
    const request = fixture.request();
    request.status = 500;
    request.responseText = '{"errorMessage":"failure"}';
    request.onload();
    assert.equal(request.responseJSON.errorMessage, 'failure');
    request.status = 200;
    request.responseText = 'invalid';
    request.onload();
    request.onerror();
    request.onabort();
    assert.equal(failures, 4);
});

test('client transport without jQuery dependency stays unchanged', t => {
    const scope = {callUrl() {}, nexu_get_certificates() {}};
    const transport = scope.callUrl;
    t.mock.method(Nexu, 'getGlobalScope', () => scope);
    assert.equal(Nexu.getClientFunction('nexu_get_certificates'), scope.nexu_get_certificates);
    assert.equal(scope.callUrl, transport);
});
