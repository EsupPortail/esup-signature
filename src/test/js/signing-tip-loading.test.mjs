import test from 'node:test';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {mkdtempSync, readFileSync, rmSync, writeFileSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {runInNewContext} from 'node:vm';

test('PDF signing tip keeps its initial dimensions when tabs finish loading', () => {
    const resources = new URL('../../main/resources/', import.meta.url);
    const template = readFileSync(new URL('templates/user/signrequests/includes/show-sections.html', resources), 'utf8');
    const tip = template.slice(template.indexOf('<div id="es-id-signing-tip"'), template.indexOf('</nav>'));
    assert.match(tip, /th:classappend="\$\{ \{true: 'text-nowrap'}\[actionable && pdfSignature]}"/);
    const initialScript = readFileSync(new URL('static/js/customs/signing-tip.js', resources), 'utf8');
    assert.match(tip, /<script th:src="@\{\/js\/customs\/signing-tip.js\(version=\$\{resourceVersion}\)}"><\/script>/);
    const controller = readFileSync(new URL('static/js/modules/ui/signrequests/SignaturePanelController.js', resources), 'utf8');
    const update = controller.slice(controller.indexOf("        const signingTip = document.getElementById('es-id-signing-tip-pdf');"), controller.indexOf("        window.dispatchEvent(new Event('resize'));"));
    const classes = tip.match(/class="([^"]+)"/)[1] + ' text-nowrap';
    const css = [readFileSync('node_modules/bootstrap/dist/css/bootstrap.min.css', 'utf8'),
        readFileSync(new URL('static/css/style.css', resources), 'utf8'),
        readFileSync(new URL('static/css/layout.css', resources), 'utf8')].join('\n');
    const directory = mkdtempSync(join(tmpdir(), 'es-signing-tip-'));
    try {
        writeFileSync(join(directory, 'test.html'), `<style>${css}</style>
            <nav class="es-breadcrumb-nav es-breadcrumb-sign d-flex">
                <ul id="ws-tabs" class="es-signrequest-workspace-header es-tabs-loading flex-grow-1"><li class="es-skeleton-tabs position-absolute top-0 start-0 w-100 h-100">...</li><li>Document</li></ul>
                <div id="es-id-signing-tip" class="${classes}"><span id="es-id-signing-tip-pdf" data-panel-tip="Choose your mode on the right, then sign." data-fullwidth-tip="Use the signature button to continue signing the document.">Use the signature button to continue signing the document.</span></div>
            </nav><pre id="result"></pre><script>
                ${initialScript}
                const tip = document.getElementById('es-id-signing-tip');
                const before = tip.getBoundingClientRect();
                document.documentElement.classList.add('es-overlay-scrollbars');
                document.documentElement.setAttribute('data-overlayscrollbars-viewport', '');
                tip.classList.add('d-none', 'text-nowrap');
                document.getElementById('ws-tabs').classList.remove('es-tabs-loading');
                (function () { ${update} }).call({media: {matches: true}, hiddenOnDesktop: false});
                tip.classList.remove('d-none');
                const after = tip.getBoundingClientRect();
                document.getElementById('result').textContent = JSON.stringify({
                    before: [before.x, before.y, before.width, before.height],
                    after: [after.x, after.y, after.width, after.height]
                });
            </script>`);
        const output = execFileSync(process.env.CHROMIUM_PATH || '/usr/bin/chromium',
            ['--headless', '--window-size=1920,1080', '--no-sandbox', '--disable-gpu', '--dump-dom', 'file://' + join(directory, 'test.html')],
            {encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore']});
        const result = JSON.parse(output.match(/<pre id="result">([^<]+)<\/pre>/)[1]);
        assert.ok(result.before[2] > 0);
        assert.deepEqual(result.before, result.after);
    } finally {
        rmSync(directory, {recursive: true, force: true});
    }
});


test('initial signing message respects viewport and saved panel visibility', () => {
    const script = readFileSync(new URL('../../main/resources/static/js/customs/signing-tip.js', import.meta.url), 'utf8');
    for (const [desktop, stored, expected] of [
        [true, null, 'panel'], [true, 'true', 'fullwidth'],
        [false, null, 'fullwidth'], [false, 'false', 'fullwidth'],
        [true, 'unavailable', 'panel']
    ]) {
        const tip = {dataset: {panelTip: 'panel', fullwidthTip: 'fullwidth'}};
        runInNewContext(script, {
            document: {body: {dataset: {esupUserId: '42'}}, getElementById: () => tip},
            window: {
                matchMedia: () => ({matches: desktop}),
                localStorage: {getItem: key => {
                    assert.equal(key, 'esup-signature.panel.hidden.42');
                    if (stored === 'unavailable') throw new Error('Storage unavailable');
                    return stored;
                }}
            }
        });
        assert.equal(tip.textContent, expected);
    }
});
