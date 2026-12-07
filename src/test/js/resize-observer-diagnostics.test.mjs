import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';

const source = readFileSync('src/main/resources/static/js/modules/utils/ResizeObserverDiagnostics.js', 'utf8');
function fixture(pathname = '/user/signrequests/42') {
    class ResizeObserver {
        constructor(callback) {
            if (typeof callback !== 'function') throw new TypeError();
            this.callback = callback;
        }
        deliver(entries) { return this.callback(entries, this); }
    }
    const context = vm.createContext({window: {ResizeObserver}, location: {pathname},
        document: {currentScript: {src: '/diagnostics.js?version=test'}},
        navigator: {userAgent: 'test-browser'}, performance: {now: () => 100},
        innerWidth: 1200, innerHeight: 900, devicePixelRatio: 1});
    vm.runInContext(source, context);
    return {context, ResizeObserver};
}

test('keeps bounded callback origins, targets and dimensions without document content', () => {
    const {context, ResizeObserver} = fixture();
    let width = 10;
    const element = {tagName: 'DIV', id: 'es-test-target', classList: ['test'],
        textContent: 'private document', value: 'private input',
        getBoundingClientRect: () => ({width, height: 20})};
    const observer = new context.window.ResizeObserver(function (entries, deliveredObserver) {
        assert.equal(this, observer);
        assert.equal(deliveredObserver, observer);
        assert.equal(entries[0].target, element);
        width++;
    });
    assert.ok(observer instanceof ResizeObserver);
    for (let index = 0; index < 12; index++) observer.deliver([{target: element}]);
    const snapshot = context.window.esResizeObserverDiagnostics();
    assert.equal(snapshot.recent.length, 8);
    assert.equal(snapshot.recent[7].calls, 12);
    assert.equal(snapshot.recent[7].targets[0].target, 'DIV#es-test-target.test');
    assert.equal(snapshot.recent[7].targets[0].before[0], 21);
    assert.equal(snapshot.recent[7].targets[0].after[0], 22);
    assert.match(snapshot.recent[7].origin, /Error/);
    assert.doesNotMatch(JSON.stringify(snapshot), /private document|private input/);
    assert.throws(() => new context.window.ResizeObserver(null), TypeError);
});

test('does not instrument unrelated pages and installs only once', () => {
    const unrelated = fixture('/user/home');
    assert.equal(unrelated.context.window.ResizeObserver, unrelated.ResizeObserver);
    const {context} = fixture();
    const installed = context.window.ResizeObserver;
    vm.runInContext(source, context);
    assert.equal(context.window.ResizeObserver, installed);
});

test('retains the original callback exception and its trace', () => {
    const {context} = fixture();
    const failure = new Error('test failure');
    const observer = new context.window.ResizeObserver(() => { throw failure; });
    assert.throws(() => observer.deliver([]), failure);
    assert.equal(context.window.esResizeObserverDiagnostics().recent.length, 1);
});

test('adds diagnostics to the message actually submitted to the server', () => {
    const globalUi = readFileSync('src/main/resources/static/js/modules/ui/GlobalUi.js', 'utf8');
    const start = globalUi.indexOf('window.onerror = ');
    const end = globalUi.indexOf('\n        };', start);
    let reported;
    const owner = {stringifyClientError: () => null, reportClientSideError: error => { reported = error; }};
    const context = vm.createContext({window: {location: {href: '/user/signrequests/42'},
        esResizeObserverDiagnostics: () => ({recent: [{id: 7}]})}, applicationEmail: '', alert() {}});
    vm.runInContext('(function () {' + globalUi.slice(start, end + 11) + '}).call(owner)',
        vm.createContext({...context, owner}));
    context.window.onerror('ResizeObserver loop completed with undelivered notifications.', '', 0, 0, null);
    assert.match(reported.msg, /ResizeObserverDiagnostics:.*"id":7/);
    context.window.onerror('Other error', '', 0, 0, null);
    assert.equal(reported.msg, 'Other error');
});
