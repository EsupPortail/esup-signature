import test from 'node:test';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {mkdtempSync, readFileSync, rmSync, writeFileSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join, resolve} from 'node:path';
import {pathToFileURL} from 'node:url';

test('mobile document tools fit and oversized PDF pages remain reachable from the left', () => {
    const resources = new URL('../../main/resources/', import.meta.url);
    const workspace = readFileSync(new URL('templates/user/signrequests/includes/workspace.html', resources), 'utf8');
    const tools = readFileSync(new URL('templates/user/signrequests/includes/tools.html', resources), 'utf8');
    const sections = readFileSync(new URL('templates/user/signrequests/includes/show-sections.html', resources), 'utf8');
    const messages = new Map(readFileSync(new URL('i18n/messages.properties', resources), 'utf8').split('\n')
        .map(line => [line.slice(0, line.indexOf('=')).trim(), line.slice(line.indexOf('=') + 1).trim()]));
    const labels = html => html.replace(/th:text="#\{([^}]+)}"/g, (match, key) => 'data-label="' + messages.get(key) + '"')
        .replace(/(<span[^>]*data-label="([^"]*)"[^>]*>)[^<]*(<\/span>)/g, '$1$2$3');
    const css = [readFileSync('node_modules/bootstrap/dist/css/bootstrap.min.css', 'utf8'),
        readFileSync('node_modules/overlayscrollbars/styles/overlayscrollbars.min.css', 'utf8'),
        ...['layout.css', 'style.css', 'overrides.css', 'medias.css'].map(name => readFileSync(new URL('static/css/' + name, resources), 'utf8'))].join('\n');
    const documentTools = labels(workspace.slice(workspace.indexOf('<div id="es-id-document-tools-overlay"'), workspace.lastIndexOf('</html>')))
        .replace(/<th:block[^>]*>[\s\S]*?<\/th:block>/, '')
        .replace('class="d-flex justify-content-center btn es-btn-transparent text-dark not-viewed-position"', 'class="d-flex justify-content-center btn es-btn-transparent text-dark not-viewed-position es-form-dirty-indicator"');
    const addButton = labels(tools.match(/<button id="es-id-add-sign-button"[\s\S]*?<\/button>/)[0]).replace(/<\/?th:block[^>]*>/g, '')
        .replace(/<span th:if="[^"]*" class="es-add-sign-button-label"[^>]*>.*?<\/span>/, '');
    const pdfClasses = workspace.match(/id="es-id-workspace-pdf"[^>]*class="([^"]*)"/)[1];
    const subnavClasses = sections.match(/th:fragment="breadcrumb-content\(tabsId\)"[^>]*class="([^"]*)"/)[1];
    const directory = mkdtempSync(join(tmpdir(), 'es-mobile-document-'));
    try {
        writeFileSync(join(directory, 'fixture.html'), `<style>${css}</style><body class="es-signrequest-page">
            <div id="es-id-workspace" class="es-workspace d-flex flex-column">
            <div id="es-id-nav-tools" class="es-nav-tools d-flex m-1 border">
                <div id="es-id-nav-tools-breadcrumb" class="es-nav-tools-breadcrumb"><div id="es-id-document-subnav-content-ws-tabs-mobile" class="${subnavClasses}"><button class="btn">1 / 1</button></div></div>
                <div id="es-id-nav-tools-actions" class="es-tools-actions d-flex align-items-center gap-2 w-100">
                    <button id="es-id-insert-tools-toggle" class="btn" aria-expanded="false">+</button>
                    <div id="es-id-signing-toolbar" class="es-signing-toolbar d-flex ms-1"><div id="es-id-signing-actions" class="es-signing-actions d-flex gap-2">${addButton}<button id="es-id-signature-panel-submit" class="btn btn-success">${messages.get('signaturePanel.short.signature')}</button></div></div>
                </div></div>
            ${documentTools}
            <div id="es-id-workspace-pdf" class="${pdfClasses} es-workspace-pdf" style="height:300px;flex:none">
                <form id="es-id-sign-form"><div id="es-id-pdf"><div id="es-id-page_1" style="width:800px;height:500px;flex-shrink:0"></div></div></form>
            </div></div><script src="${pathToFileURL(resolve('node_modules/overlayscrollbars/browser/overlayscrollbars.browser.es6.min.js'))}"></script>
            <script src="${new URL('static/js/modules/bootstrap/ScrollbarsBootstrap.js', resources)}"></script></body>`);
        writeFileSync(join(directory, 'test.html'), `<pre id="result"></pre><script>
            (async () => {
                const results = [];
                for (const width of [320, 350, 390, 540, 640, 768]) {
                    const frame = document.createElement('iframe');
                    frame.style.width = width + 'px'; frame.style.height = '900px';
                    frame.src = 'fixture.html'; document.body.append(frame);
                    await new Promise(resolve => frame.onload = resolve);
                    const doc = frame.contentDocument;
                    doc.getElementById('es-id-page-num').value = '1';
                    doc.getElementById('es-id-page-count').textContent = '4';
                    doc.getElementById('es-id-zoom').textContent = '120';
                    doc.getElementById('es-id-prev').remove();
                    doc.getElementById('es-id-next').remove();
                    await new Promise(resolve => setTimeout(resolve, 100));
                    const rect = id => doc.getElementById(id).getBoundingClientRect();
                    const tools = doc.getElementById('es-id-tools');
                    const pdf = doc.getElementById('es-id-workspace-pdf');
                    const label = doc.querySelector('#es-id-add-sign-button-short-label');
                    results.push({width, coarse: frame.contentWindow.matchMedia('(pointer: coarse)').matches, toolbarOverflow: tools.scrollWidth - tools.clientWidth,
                        overlayOverflow: doc.getElementById('es-id-document-tools-overlay').scrollWidth - doc.getElementById('es-id-document-tools-overlay').clientWidth,
                        toolbarWidth: rect('es-id-tools').width, overlayWidth: rect('es-id-document-tools-overlay').width,
                        indicatorInset: rect('es-id-page-indicator').left - rect('es-id-tools').left,
                        pageLeft: rect('es-id-page_1').left, pdfLeft: rect('es-id-workspace-pdf').left,
                        pdfOverflow: pdf.scrollWidth > pdf.clientWidth,
                        labelVisible: label.getClientRects().length > 0,
                        labelFits: rect('es-id-add-sign-button').right <= rect('es-id-nav-tools-actions').right + 1,
                        subnavMargin: frame.contentWindow.getComputedStyle(doc.getElementById('es-id-document-subnav-content-ws-tabs-mobile')).marginLeft});
                }
                document.getElementById('result').textContent = JSON.stringify(results);
            })();</script>`);
        for (const touchFlags of [[], ['--touch-events=enabled', '--blink-settings=primaryPointerType=2,availablePointerTypes=2']]) {
            const output = execFileSync(process.env.CHROMIUM_PATH || '/usr/bin/chromium', [...touchFlags, '--headless', '--no-sandbox', '--disable-gpu', '--allow-file-access-from-files', '--virtual-time-budget=3000', '--dump-dom', 'file://' + join(directory, 'test.html')], {encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore']});
            const results = JSON.parse(output.match(/<pre id="result">(.*?)<\/pre>/s)[1]);
            assert.equal(results.length, 6);
            assert.equal(results[0].coarse, touchFlags.length > 0);
            for (const result of results) {
                assert.ok(result.toolbarOverflow <= 1, JSON.stringify(result));
                assert.ok(result.overlayOverflow <= 1, JSON.stringify(result));
                assert.ok(result.overlayWidth - result.toolbarWidth <= 20, JSON.stringify(result));
                assert.ok(result.indicatorInset >= 4, JSON.stringify(result));
                assert.ok(result.pageLeft >= result.pdfLeft, JSON.stringify(result));
                assert.equal(result.pdfOverflow, true, JSON.stringify(result));
                assert.equal(result.labelVisible, result.width >= 350, JSON.stringify(result));
                assert.equal(result.labelFits, true, JSON.stringify(result));
                assert.equal(result.subnavMargin, '4px');
            }
        }
    } finally {
        rmSync(directory, {recursive: true, force: true});
    }
});
