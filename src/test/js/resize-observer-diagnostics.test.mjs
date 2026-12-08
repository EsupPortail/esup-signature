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
    const frames = new Map();
    const mutations = [];
    let frameId = 0;
    class MutationObserver {
        constructor(callback) { this.callback = callback; mutations.push(this); }
        observe() {}
        disconnect() { this.disconnected = true; }
    }
    const context = vm.createContext({window: {ResizeObserver, addEventListener() {},
        requestAnimationFrame(callback) { frames.set(++frameId, callback); return frameId; },
        cancelAnimationFrame(id) { frames.delete(id); }}, MutationObserver, location: {pathname},
        document: {documentElement: {}, currentScript: {src: '/diagnostics.js?version=test'}, addEventListener() {}, getElementById() { return null; }},
        getComputedStyle: () => ({width: '10px', height: '20px', boxSizing: 'content-box'}),
        navigator: {userAgent: 'test-browser'}, performance: {now: () => 100},
        innerWidth: 1200, innerHeight: 900, devicePixelRatio: 1});
    vm.runInContext(source, context);
    return {context, ResizeObserver, frames, mutations};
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

test('measures the CSS content box independently of padding, borders and transforms', () => {
    const {context} = fixture();
    context.getComputedStyle = () => ({width: '414px', height: '40px', boxSizing: 'border-box',
        paddingLeft: '24px', paddingRight: '24px', paddingTop: '4px', paddingBottom: '4px',
        borderLeftWidth: '1px', borderRightWidth: '1px', borderTopWidth: '1px', borderBottomWidth: '1px'});
    const target = {tagName: 'DIV', id: 'es-tools', classList: [], getBoundingClientRect: () => ({width: 828, height: 80})};
    const observer = new context.window.ResizeObserver(() => {});
    observer.observe(target);
    assert.deepEqual(Array.from(context.window.esResizeObserverDiagnostics().observed[0].targets[0].currentContent), [364, 30]);
    target.offsetWidth = 414;
    target.clientWidth = 397;
    assert.deepEqual(Array.from(context.window.esResizeObserverDiagnostics().observed[0].targets[0].currentContent), [349, 30]);
});

test('reports alert opening before blocking and closing afterwards with distinct snapshots', () => {
    const globalUi = readFileSync('src/main/resources/static/js/modules/ui/GlobalUi.js', 'utf8');
    const start = globalUi.indexOf('window.onerror = ');
    const end = globalUi.indexOf('\n        };', start);
    const events = [];
    const reports = [];
    const diagnostics = () => ({timeline: events.slice()});
    diagnostics.record = type => events.push(type);
    const owner = {stringifyClientError: () => null, reportClientSideError: error => reports.push(JSON.parse(JSON.stringify(error)))};
    const context = vm.createContext({owner, window: {location: {href: '/user/signrequests/42'}, esResizeObserverDiagnostics: diagnostics},
        applicationEmail: '', alert() {
            assert.equal(reports.length, 1);
            assert.match(reports[0].msg, /alert-open/);
            assert.doesNotMatch(reports[0].msg, /alert-close/);
        }});
    vm.runInContext('(function () {' + globalUi.slice(start, end + 11) + '}).call(owner)', context);
    context.window.onerror('ResizeObserver loop completed with undelivered notifications.', '', 0, 0, null);
    assert.equal(reports.length, 2);
    assert.match(reports[1].msg, /phase: alert-closed/);
    assert.match(reports[1].msg, /alert-close/);
});

test('captures error event timestamps before the application handler and bounds the timeline', () => {
    const {context} = fixture('/user/home');
    const listeners = new Map();
    context.window.addEventListener = (name, callback) => listeners.set(name, callback);
    context.location.pathname = '/user/signrequests/42';
    vm.runInContext(source, context);
    listeners.get('error')({message: 'ResizeObserver loop completed with undelivered notifications.', timeStamp: 42});
    const diagnostics = context.window.esResizeObserverDiagnostics;
    const first = diagnostics();
    assert.equal(first.timeline[0].type, 'error-received');
    assert.equal(first.timeline[0].eventTime, 42);
    assert.equal(first.timeline[0].time, 100);
    assert.equal(first.timeline[0].resizeObserver, true);
    for (let index = 0; index < 30; index++) diagnostics.record('alert-close');
    assert.equal(diagnostics().timeline.length, 24);
    assert.equal(first.timeline.length, 1);
});

test('retains transient dimensions that return to normal without any resize callback', () => {
    const {context, frames, mutations} = fixture();
    let width = 100;
    const target = {tagName: 'DIV', id: 'es-transient', classList: [],
        getBoundingClientRect: () => ({width, height: 20})};
    context.getComputedStyle = () => ({width: width + 'px', height: '20px', boxSizing: 'content-box'});
    const observer = new context.window.ResizeObserver(() => assert.fail('No delivery expected'));
    observer.observe(target);
    function frame() {
        const [id, callback] = frames.entries().next().value;
        frames.delete(id);
        callback();
    }
    width = 120;
    frame();
    width = 100;
    mutations[0].callback();
    const snapshot = context.window.esResizeObserverDiagnostics();
    assert.equal(snapshot.dimensionChanges.length, 3);
    assert.equal(snapshot.dimensionChanges[1].reason, 'animation-frame');
    assert.equal(snapshot.dimensionChanges[1].after.content[0], 120);
    assert.equal(snapshot.dimensionChanges[2].reason, 'dom-mutation');
    assert.equal(snapshot.dimensionChanges[2].after.content[0], 100);
    assert.equal(snapshot.observed[0].targets[0].lastNotified, null);
    observer.disconnect();
    assert.equal(frames.size, 0);
    assert.equal(mutations[0].disconnected, true);
    observer.observe(target);
    assert.equal(frames.size, 1);
    observer.unobserve(target);
    assert.equal(frames.size, 0);
});

test('deduplicates shared targets and bounds dimension history', () => {
    const {context, mutations} = fixture();
    let width = 100;
    let reads = 0;
    const target = {tagName: 'DIV', id: 'es-shared', classList: [],
        getBoundingClientRect() { reads++; return {width, height: 20}; }};
    const first = new context.window.ResizeObserver(() => {});
    const second = new context.window.ResizeObserver(() => {});
    first.observe(target);
    second.observe(target);
    reads = 0;
    width++;
    mutations[0].callback();
    assert.equal(reads, 1);
    for (let index = 0; index < 60; index++) { width++; mutations[0].callback(); }
    const snapshot = context.window.esResizeObserverDiagnostics();
    assert.equal(snapshot.dimensionChanges.length, 40);
    assert.deepEqual(Array.from(snapshot.dimensionChanges[39].observers), [1, 2]);
});
