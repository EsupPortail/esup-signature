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
        const ui = new NexuProcessUi({isConnected: true});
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
