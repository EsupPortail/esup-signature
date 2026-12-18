import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/GlobalUi.js', import.meta.url), 'utf8');
const classSource = source.replace(/^import .*;\n/gm, '').replace('export class GlobalUi', 'class GlobalUi');
const start = source.indexOf('window.onerror = ');
const handler = source.slice(start, source.indexOf('\n        };', start) + 11);

function setup() {
    const listeners = {};
    const reports = [];
    const document = {scripts: [], hasFocus: () => true, visibilityState: 'visible', addEventListener(name, callback) {listeners[name] = callback;}};
    const context = vm.createContext({document, URL, navigator: {userAgent: 'secret-user CriOS/159.0 private', maxTouchPoints: 5},
        performance: {now: () => 100}, reports,
        innerWidth: 390, innerHeight: 844,
        location: {origin: 'https://private', pathname: '/user/signrequests/5397304', href: 'https://private/user/signrequests/5397304?token=secret'},
        addEventListener(name, callback) {listeners[name] = callback;}});
    vm.runInContext('window = globalThis;', context);
    vm.runInContext(classSource + '\nowner = Object.create(GlobalUi.prototype); owner.initOpaqueErrorDiagnostics();' +
        '\nowner.reportClientSideError = error => reports.push(error);' +
        '\n(function () {' + handler + '}).call(owner);', context);
    return {context, listeners, reports};
}

test('opaque errors contain bounded technical context without DOM content, identifiers or URLs', () => {
    const {context, listeners, reports} = setup();
    for (let index = 0; index < 20; index++) {
        listeners.click({type: 'click', target: {tagName: 'INPUT', id: 'secret-id', value: 'secret-value', textContent: 'secret-text'}});
    }
    listeners.click({type: 'click', target: {tagName: 'SECRET-CUSTOM-ELEMENT'}});
    context.onerror('Script error.', 'https://private/file.js?token=secret', 0, 0, new Error('secret-stack'));
    const payload = JSON.stringify(reports[0]);
    assert.ok(Buffer.byteLength(payload) <= 1000);
    assert.doesNotMatch(payload, /secret|5397304|https:|private/);
    assert.equal(reports[0].url, 'signrequest');
    assert.equal(reports[0].error, null);
    const diagnostics = JSON.parse(reports[0].msg.split(' | OpaqueErrorDiagnostics: ')[1]);
    assert.equal(diagnostics.browser, 'CriOS/159');
    assert.equal(diagnostics.events.length, 5);
    assert.equal(diagnostics.events.at(-1)[1], 'other');
    assert.deepEqual(diagnostics.viewport, [390, 844]);
});

test('page lifecycle is recorded and existing detailed errors keep their behavior', () => {
    const {context, listeners, reports} = setup();
    context.document.visibilityState = 'hidden';
    listeners.visibilitychange({type: 'visibilitychange'});
    listeners.pagehide({type: 'pagehide'});
    context.onerror('Script error.', '', 0, 0, null);
    assert.match(reports[0].msg, /hidden/);
    assert.match(reports[0].msg, /pagehide/);
    context.onerror('Other JavaScript error', '/app.js', 12, 3, {stack: 'existing stack'});
    assert.equal(reports[1].msg, 'Other JavaScript error');
    assert.equal(reports[1].url, '/app.js');
    assert.equal(reports[1].error, 'existing stack');
});


test('native error metadata, script origins and persisted navigation omit raw sources', () => {
    const {context, listeners, reports} = setup();
    context.document.scripts = [
        {src: 'https://private/js/app.js?token=secret'},
        {src: 'https://secret-host/script.js?token=secret'},
        {src: 'blob:https://private/secret-id'}, {src: ''}
    ];
    listeners.pagehide({type: 'pagehide', persisted: true});
    listeners.pageshow({type: 'pageshow', persisted: true});
    listeners.blur({type: 'blur'});
    listeners.visibilitychange({type: 'visibilitychange'});
    listeners.error({message: 'Script error.', isTrusted: true, filename: 'https://secret-host/secret.js', error: null});
    context.onerror('Script error.', '', 0, 0, null);
    const payload = JSON.stringify(reports[0]);
    assert.ok(Buffer.byteLength(payload) <= 1000);
    assert.doesNotMatch(payload, /secret|private|https:/);
    const diagnostic = JSON.parse(reports[0].msg.split(' | OpaqueErrorDiagnostics: ')[1]);
    assert.deepEqual(diagnostic.scripts, {sameOrigin: 1, external: 1, blob: 1});
    assert.deepEqual(diagnostic.errorEvent, {trusted: true, source: 'external', hasError: false});
    assert.equal(diagnostic.events[0][3], true);
    assert.equal(diagnostic.events[1][3], true);
    assert.equal(diagnostic.events[3][3], 'visible');
    context.onerror('Script error.', '', 0, 0, null);
    assert.equal(JSON.parse(reports[1].msg.split(' | OpaqueErrorDiagnostics: ')[1]).errorEvent, null);
});

test('resize bursts are coalesced and a full lifecycle report stays below the server limit', () => {
    const {context, listeners, reports} = setup();
    context.performance.now = () => 999999999;
    for (const type of ['pagehide', 'pageshow', 'visibilitychange', 'blur']) listeners[type]({type, persisted: true});
    for (let index = 0; index < 100; index++) listeners.resize({type: 'resize'});
    listeners.error({message: 'Script error.', isTrusted: false, filename: '', error: null});
    context.onerror('Script error.', '', 0, 0, null);
    assert.ok(Buffer.byteLength(JSON.stringify(reports[0])) <= 1000);
    const diagnostic = JSON.parse(reports[0].msg.split(' | OpaqueErrorDiagnostics: ')[1]);
    assert.equal(diagnostic.events.length, 5);
    assert.equal(diagnostic.events[0][0], 'pagehide');
    assert.equal(diagnostic.errorEvent.source, 'none');
});


test('attachment actions and HTTP outcomes expose only allowlisted technical data', () => {
    const {context, listeners, reports} = setup();
    context.visualViewport = {width: 177.4, height: 289.2, scale: 2};
    context.document.querySelector = () => ({id: 'es-id-attachment', textContent: 'private'});
    listeners.click({type: 'click', target: {tagName: 'SPAN', closest: () => ({id: 'es-id-add-attachment-submit'})}});
    listeners['es:attachment-operation']({detail: {phase: 'response', status: 503, secret: 'private'}});
    listeners['es:attachment-operation']({detail: {phase: 'private', status: 200}});
    listeners['es:attachment-operation']({detail: {phase: 'failure', status: 0}});
    context.onerror('Script error.', '', 0, 0, null);
    const diagnostic = JSON.parse(reports[0].msg.split(' | OpaqueErrorDiagnostics: ')[1]);
    assert.deepEqual(diagnostic.events[0], ['click', 'other', 0, 'attachment-submit']);
    assert.deepEqual(diagnostic.attachmentOperation, ['failure', 503, 0]);
    assert.deepEqual(diagnostic.visualViewport, [177, 289, 2]);
    assert.equal(diagnostic.activeModal, 'attachments');
    assert.doesNotMatch(JSON.stringify(reports[0]), /private|secret/);
});

test('unhandled promise rejections preserve available exception stacks', () => {
    const {listeners, reports} = setup();
    listeners.unhandledrejection({reason: {stack: 'TypeError: failure at module.js:12'}});
    assert.equal(reports[0].msg, 'Unhandled promise rejection');
    assert.equal(reports[0].url, 'signrequest');
    assert.equal(reports[0].error, 'TypeError: failure at module.js:12');
});
