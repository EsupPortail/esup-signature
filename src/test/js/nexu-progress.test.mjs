import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/signrequests/NexuProcessUi.js', import.meta.url), 'utf8');
const template = readFileSync(new URL('../../main/resources/templates/fragments/signatures/dss-client-documents.html', import.meta.url), 'utf8');
const {NexuProcessUi} = await import('data:text/javascript,' + encodeURIComponent(source.replace(/^import .*;\n/gm, '')));

test('finalization progress stays monotonic across server updates and exposes displayed progress', () => {
    assert.match(template, /id="es-dss-client-finalization-bar" hx-preserve/);
    assert.match(template, /data-finalization-percent=\$\{finalizationPercent\}/);

    const frames = [];
    const previousRequestAnimationFrame = globalThis.requestAnimationFrame;
    const previousCancelAnimationFrame = globalThis.cancelAnimationFrame;
    globalThis.requestAnimationFrame = callback => {
        frames.push(callback);
        return frames.length;
    };
    globalThis.cancelAnimationFrame = () => {};

    try {
        const finalization = {dataset: {finalizationPercent: '20'}};
        const status = {dataset: {phase: 'finalizing'}};
        const attributes = {'aria-valuenow': '20'};
        const bar = {
            style: {width: '20%'},
            getAttribute(name) {
                return attributes[name] ?? null;
            },
            setAttribute(name, value) {
                attributes[name] = value;
            }
        };
        const root = {
            querySelector(selector) {
                if (selector === '#es-dss-client-finalization-bar') return bar;
                if (selector === '#es-dss-client-finalization') return finalization;
                if (selector === '#es-dss-client-status') return status;
                return null;
            }
        };
        const ui = new NexuProcessUi({isConnected: true, closest: () => null});
        ui.root = root;
        const stop = ui.startFinalizationProgress();

        frames.shift()(0);
        frames.shift()(10000);
        const beforeLowerServerUpdate = Number.parseFloat(bar.style.width);

        finalization.dataset.finalizationPercent = '5';
        frames.shift()(11000);
        const afterLowerServerUpdate = Number.parseFloat(bar.style.width);
        assert.ok(afterLowerServerUpdate >= beforeLowerServerUpdate);

        finalization.dataset.finalizationPercent = '60';
        frames.shift()(12000);
        assert.ok(Number.parseFloat(bar.style.width) >= 60);
        assert.equal(Number(attributes['aria-valuenow']), Math.round(Number.parseFloat(bar.style.width)));

        stop();
    } finally {
        if (previousRequestAnimationFrame === undefined) {
            delete globalThis.requestAnimationFrame;
        } else {
            globalThis.requestAnimationFrame = previousRequestAnimationFrame;
        }
        if (previousCancelAnimationFrame === undefined) {
            delete globalThis.cancelAnimationFrame;
        } else {
            globalThis.cancelAnimationFrame = previousCancelAnimationFrame;
        }
    }
});

test('finalization progress stays at 100% for 500ms before completion', async () => {
    let releaseDelay;
    let requestedDelay;
    const previousWindow = globalThis.window;
    globalThis.window = {
        setTimeout(callback, delay) {
            releaseDelay = callback;
            requestedDelay = delay;
        }
    };

    try {
        const attributes = {'aria-valuenow': '99'};
        const bar = {
            style: {width: '99%'},
            setAttribute(name, value) {
                attributes[name] = value;
            }
        };
        const ui = new NexuProcessUi({querySelector: () => bar});
        const completion = ui.showFinalizationComplete();

        assert.equal(bar.style.width, '100%');
        assert.equal(attributes['aria-valuenow'], '100');
        assert.equal(requestedDelay, 500);

        let completed = false;
        completion.then(() => {
            completed = true;
        });
        await Promise.resolve();
        assert.equal(completed, false);

        releaseDelay();
        await completion;
        assert.equal(completed, true);
    } finally {
        if (previousWindow === undefined) {
            delete globalThis.window;
        } else {
            globalThis.window = previousWindow;
        }
    }
});

test('DSS stepper follows existing states and never completes an error', () => {
    const nodes = new Map();
    function node() {
        const classes = new Set();
        return {
            classes, attributes: {},
            classList: {toggle(name, enabled) { if (enabled) classes.add(name); else classes.delete(name); }},
            setAttribute(name, value) { this.attributes[name] = value; },
            removeAttribute(name) { delete this.attributes[name]; },
            querySelector() { return this.icon; }
        };
    }
    nodes.set('#es-dss-client-stepper', node());
    for (let index = 1; index <= 3; index++) {
        const step = node();
        step.icon = node();
        nodes.set(`#es-dss-client-step-${index}`, step);
    }
    const ui = new NexuProcessUi({querySelector: selector => nodes.get(selector)});
    ui.getConfig = () => ({dssClientMode: true});
    for (const [state, current] of [['choose-client', 1], ['active', 2], ['error', 2], ['success', 3]]) {
        ui.updateStepper(state);
        assert.equal(nodes.get(`#es-dss-client-step-${current}`).attributes['aria-current'], 'step');
        for (let index = 1; index <= 3; index++) {
            const completed = state === 'success' || (state === 'active' && index === 1);
            const step = nodes.get(`#es-dss-client-step-${index}`);
            assert.equal(step.classes.has('complete'), completed);
            assert.equal(step.classes.has('active'), index === current && state !== 'error' && !completed);
            assert.equal(step.classes.has('disabled'), index > current || state === 'error');
        }
    }
    ui.getConfig = () => ({dssClientMode: false});
    ui.updateStepper('active');
    assert.ok(nodes.get('#es-dss-client-stepper').classes.has('d-none'));
});

test('countdown formats the existing server value without changing its refresh or deadline', () => {
    assert.match(template, /format\('%02d:%02d', workflow.remainingSeconds \/ 60, workflow.remainingSeconds % 60\)/);
    assert.match(template, /workflow.remainingSeconds < 60/);
    assert.match(template, /data-deadline-epoch-ms=\$\{workflow.deadlineEpochMs\}/);
    assert.match(template, /hx-trigger="every 1s"/);
    assert.match(template, /th:title="\$\{document.sha256\}"/);
});


test('DSS stepper matches fast-sign progress structure and styles outside HTMX replacements', () => {
    const shared = readFileSync(new URL('../../main/resources/templates/user/signrequests/includes/modals/nexu-process-content.html', import.meta.url), 'utf8');
    const fastSign = readFileSync(new URL('../../main/resources/templates/user/wizard/wiz-fast-sign.html', import.meta.url), 'utf8');
    const referenceClasses = fastSign.match(/id="es-id-wiz-fast-sign-progress" class="([^"]+)"/)[1];
    assert.ok(shared.includes(`id="es-dss-client-progress" class="${referenceClasses}"`));
    const start = shared.indexOf('<div id="es-dss-client-stepper"');
    const end = shared.indexOf('<div id="es-dss-client-documents"');
    const stepper = shared.slice(start, end);
    assert.ok(start < end);
    assert.match(stepper, /class="px-3 pt-3 pb-2 flex-shrink-0 d-none"/);
    assert.equal((stepper.match(/class="es-step-horizontal-v2 d-flex/g) || []).length, 3);
    assert.equal((stepper.match(/class="es-step-horizontal-v2-icon"/g) || []).length, 3);
    assert.equal((stepper.match(/class="es-step-horizontal-v2-content"/g) || []).length, 3);
    assert.doesNotMatch(stepper, /<li|<ol/);
    assert.equal((stepper.match(/class="es-step-horizontal-v2[^"\n]*">\s*<div[^>]*class="es-step-horizontal-v2-icon"/g) || []).length, 3);
});


test('compact document review preserves full labelled fingerprints and HTMX islands', () => {
    assert.match(template, /document.sha256.replaceAll/);
    assert.doesNotMatch(template, /dssclient.presentation.fingerprint/);
    assert.doesNotMatch(template, /id="es-dss-client-signature-progress"|dssclient.documents.signature\(/);
    assert.match(template, /<label class="small fw-semibold text-body-secondary mb-1" th:for="\$\{'es-dss-document-' \+ signature.index \+ '-' \+ file.index\}"/);
    assert.match(template, /th:title="\$\{document.sha256\}"/);
    for (const id of ['es-dss-client-workflow', 'es-dss-client-document-list']) {
        assert.ok(template.includes(`id="${id}" hx-preserve`));
    }
    assert.match(template, /phase != 'documents_review' && workflow.phase != 'certificate_selection'/);
});

test('countdown moves to the heading on each update without cloning its deadline', () => {
    const slot = {children: [], replaceChildren(...children) { this.children = children; }};
    let countdown = {dataset: {deadlineEpochMs: '123456'}, textContent: '04:32'};
    const root = {
        closest: () => ({querySelector: () => slot}),
        querySelector: () => countdown
    };
    const ui = new NexuProcessUi(root);
    ui.updateCountdownPresentation();
    assert.equal(slot.children[0], countdown);
    assert.equal(slot.children[0].dataset.deadlineEpochMs, '123456');
    countdown = {dataset: {deadlineEpochMs: '123456'}, textContent: '04:31'};
    ui.updateCountdownPresentation();
    assert.deepEqual(slot.children, [countdown]);
    ui.updateCountdownPresentation(true);
    assert.deepEqual(slot.children, []);
});

test('each management submission gets a fresh UUID while the form retains it for technical retries', () => {
    const ui = new NexuProcessUi({});
    const form = {elements: {manageCorrelationId: {value: ''}}};
    ui.renewManageCorrelation(form);
    const first = form.elements.manageCorrelationId.value;
    assert.match(first, /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
    assert.equal(form.elements.manageCorrelationId.value, first);
    ui.renewManageCorrelation(form);
    assert.notEqual(form.elements.manageCorrelationId.value, first);
});
