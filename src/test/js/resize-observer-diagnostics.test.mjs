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
        observe() {}
        unobserve() {}
        disconnect() {}
        deliver(entries) { return this.callback(entries, this); }
    }
    const context = vm.createContext({window: {ResizeObserver}, location: {pathname},
        document: {currentScript: {src: '/diagnostics.js?version=test'}, addEventListener() {}, getElementById() { return null; }},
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

test('snapshots every observed target including pending deliveries and cleans up subscriptions', () => {
    const {context} = fixture();
    let width = 10;
    const elements = Array.from({length: 5}, (_, index) => ({
        tagName: 'DIV', id: 'es-target-' + index, classList: [], isConnected: true,
        getBoundingClientRect: () => ({width, height: 20})
    }));
    const observer = new context.window.ResizeObserver(() => {});
    for (const element of elements) observer.observe(element);
    assert.equal(context.window.esResizeObserverDiagnostics().observed[0].targets[4].lastNotified, null);
    observer.deliver(elements.map(target => ({target, contentRect: {width: 8, height: 18}})));
    width = 30;
    let snapshot = context.window.esResizeObserverDiagnostics();
    assert.equal(snapshot.observed[0].targets.length, 5);
    assert.deepEqual(Array.from(snapshot.observed[0].targets[4].current), [30, 20]);
    assert.deepEqual(Array.from(snapshot.observed[0].targets[4].lastNotified), [8, 18]);
    assert.deepEqual(Array.from(snapshot.observed[0].targets[4].lastRect), [10, 20]);
    observer.unobserve(elements[0]);
    assert.equal(context.window.esResizeObserverDiagnostics().observed[0].targets.length, 4);
    observer.disconnect();
    assert.equal(context.window.esResizeObserverDiagnostics().observed.length, 0);
    observer.observe(elements[0]);
    snapshot = context.window.esResizeObserverDiagnostics();
    assert.equal(snapshot.observed[0].targets[0].lastNotified, null);
});

test('records PDF lifecycle and current rendered dimensions without reading content', () => {
    const {context} = fixture('/user/home');
    const listeners = new Map();
    context.location.pathname = '/user/signrequests/42';
    context.document.addEventListener = (name, callback) => listeners.set(name, callback);
    context.document.readyState = 'complete';
    context.document.body = {classList: {contains: name => name === 'es-pdf-render-mode'}};
    context.document.getElementById = id => {
        if (id === 'es-id-pdf') return {getAttribute: () => 'true', getBoundingClientRect: () => ({width: 387, height: 5536}),
            querySelectorAll: () => [1, 2]};
        return null;
    };
    vm.runInContext(source, context);
    listeners.get('renderFinished')();
    let snapshot = context.window.esResizeObserverDiagnostics();
    assert.equal(snapshot.pdf.renderMode, true);
    assert.equal(snapshot.pdf.busy, 'true');
    assert.equal(snapshot.pdf.lastEvent.name, 'renderFinished');
    assert.equal(snapshot.pdf.canvases, 2);
    assert.deepEqual(Array.from(snapshot.pdf.size), [387, 5536]);
    listeners.get('renderFailed')();
    snapshot = context.window.esResizeObserverDiagnostics();
    assert.equal(snapshot.pdf.lastEvent.name, 'renderFailed');
});
