import test from 'node:test';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {mkdtempSync, readFileSync, rmSync, writeFileSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';

const resources = new URL('../../main/resources/', import.meta.url);
const css = [readFileSync('node_modules/bootstrap/dist/css/bootstrap.min.css', 'utf8'),
    ...['style.css', 'layout.css', 'medias.css'].map(name => readFileSync(new URL('static/css/' + name, resources), 'utf8'))].join('\n');

test('signature extra tools fit small screens and keep desktop positioning', () => {
    const directory = mkdtempSync(join(tmpdir(), 'es-extra-tools-'));
    try {
        const messages = new Map(readFileSync(new URL('i18n/messages.properties', resources), 'utf8')
            .split('\n').map(line => [line.slice(0, line.indexOf('=')).trim(), line.slice(line.indexOf('=') + 1).trim()]));
        const workspace = readFileSync(new URL('templates/user/signrequests/includes/workspace.html', resources), 'utf8');
        const toolbar = workspace.slice(workspace.indexOf('<div id="es-id-cross-tools_x"'), workspace.indexOf('<div id="es-id-spot-modal"'))
            .replaceAll('_x', '_0').replace('es-cross-tools d-none', 'es-cross-tools')
            .replace('es-extra-tools d-flex flex-column d-none', 'es-extra-tools d-flex flex-column')
            .replace(/<span th:text="#\{([^}]+)}"><\/span>/g, (match, key) => {
                assert.ok(messages.has(key), key);
                return '<span>' + messages.get(key) + '</span>';
            });
        writeFileSync(join(directory, 'fixture.html'), `<style>${css}</style><body class="es-signrequest-page">
            <div id="es-id-pdf"><div class="es-cross position-relative" style="width:100%;height:900px">
            ${toolbar}</div></div><style>body.es-signrequest-page #es-id-pdf .es-cross > #es-id-cross-tools_0 {left:auto;right:8px;top:8px;bottom:auto;transform:none}</style></body>`);
        writeFileSync(join(directory, 'test.html'), `<body><pre id="result"></pre><script>
            (async () => {
                const results = [];
                for (const width of [280, 320, 390, 540, 767, 1024]) {
                    const frame = document.createElement('iframe');
                    frame.style.width = width + 'px';
                    frame.style.height = '900px';
                    frame.src = 'fixture.html';
                    document.body.append(frame);
                    await new Promise(resolve => frame.onload = resolve);
                    const doc = frame.contentDocument;
                    const menu = doc.getElementById('es-id-extra-tools_0');
                    const rect = menu.getBoundingClientRect();
                    results.push({width, rect: rect.toJSON(), overflow: menu.scrollWidth > menu.clientWidth,
                        labelsFit: [...menu.querySelectorAll('button:not(.d-none) span')].every(label => {
                            const bounds = label.getBoundingClientRect();
                            return bounds.left >= rect.left && bounds.right <= rect.right;
                        }),
                        toolbarRight: doc.getElementById('es-id-cross-tools_0').getBoundingClientRect().right});
                }
                document.getElementById('result').textContent = JSON.stringify(results);
            })();</script>`);
        const output = execFileSync(process.env.CHROMIUM_PATH || '/usr/bin/chromium', ['--headless', '--no-sandbox', '--disable-gpu', '--allow-file-access-from-files', '--virtual-time-budget=3000', '--dump-dom', 'file://' + join(directory, 'test.html')], {encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore']});
        const results = JSON.parse(output.match(/<pre id="result">(.*?)<\/pre>/s)[1]);
        assert.equal(results.length, 6);
        for (const result of results) {
            if (result.width < 768) {
                assert.ok(result.rect.width > 150, JSON.stringify(result));
                assert.ok(result.rect.left >= 0 && result.rect.right <= result.width, JSON.stringify(result));
                assert.equal(result.overflow, false, JSON.stringify(result));
                assert.equal(result.labelsFit, true, JSON.stringify(result));
            } else {
                assert.ok(result.rect.left >= result.toolbarRight, JSON.stringify(result));
            }
        }
    } finally {
        rmSync(directory, {recursive: true, force: true});
    }
});

test('mobile discussion aligns with actions and desktop keeps its document toolbar', () => {
    const directory = mkdtempSync(join(tmpdir(), 'es-mobile-toolbar-'));
    try {
        const fixture = `<style>${css}</style><body class="es-signrequest-page"><div id="es-id-workspace" class="position-relative">
            <div id="es-id-nav-tools" class="es-nav-tools d-flex flex-row flex-lg-column flex-wrap flex-sm-nowrap flex-shrink-0 rounded m-1 border">
                <div id="es-id-nav-tools-breadcrumb" class="es-nav-tools-breadcrumb d-none"><button class="es-display-side-btn btn"></button><ul id="ws-tabs-mobile" data-es-tab-count="1" class="nav nav-tabs"></ul></div>
                <div id="es-id-nav-tools-actions" class="es-tools-actions d-flex align-items-center w-100"><div id="es-id-insert-btn-div" class="dropdown"><button id="es-id-insert-tools-toggle" aria-expanded="true" class="btn" style="height:40px;width:50px"></button><div id="es-id-insert-tools-menu" class="dropdown-menu show" style="top:100%;left:0;width:160px"><button id="es-test-insert-item" class="btn w-100" style="height:80px"></button></div></div></div>
            </div>
            <div id="es-id-document-tools-overlay" class="position-relative flex-shrink-0 w-100">
                <aside id="es-id-message-panel"><h2 id="es-id-message-title" class="h6 mb-0"><button id="es-id-message-header-toggle" class="btn w-100"></button></h2></aside>
                <div id="es-id-tools" class="es-tools d-flex p-1 px-4 px-sm-1"><button class="btn"></button></div>
            </div></div></body>`;
        writeFileSync(join(directory, 'fixture.html'), fixture);
        writeFileSync(join(directory, 'test.html'), `<body><pre id="result"></pre><script>
            (async () => {
                const results = [];
                for (const width of [320, 390, 540, 768, 1200]) {
                    const frame = document.createElement('iframe');
                    frame.style.width = width + 'px';
                    frame.style.height = '900px';
                    frame.src = 'fixture.html';
                    document.body.append(frame);
                    await new Promise(resolve => frame.onload = resolve);
                    const doc = frame.contentDocument;
                    const actions = doc.getElementById('es-id-nav-tools-actions').getBoundingClientRect();
                    const header = doc.getElementById('es-id-message-header-toggle').getBoundingClientRect();
                    const side = doc.querySelector('.es-display-side-btn');
                    const toolsStyle = frame.contentWindow.getComputedStyle(doc.getElementById('es-id-tools'));
                    const item = doc.getElementById('es-test-insert-item');
                    const itemRect = item.getBoundingClientRect();
                    const menuVisible = item.contains(doc.elementFromPoint(itemRect.left + itemRect.width / 2, itemRect.top + itemRect.height / 2));
                    const tabs = doc.getElementById('ws-tabs-mobile');
                    const singleHidden = tabs.getClientRects().length === 0;
                    tabs.dataset.esTabCount = '2';
                    const multipleVisible = tabs.getClientRects().length > 0;
                    tabs.dataset.esTabCount = '1';
                    results.push({width, toolsJustify: toolsStyle.justifyContent, toolsPadding: toolsStyle.padding, menuVisible, singleHidden, multipleVisible, header: header.toJSON(), actions: actions.toJSON(), aligned: Math.abs(header.top + header.height / 2 - actions.top - actions.height / 2) < 1,
                        position: frame.contentWindow.getComputedStyle(doc.getElementById('es-id-message-panel')).position,
                        sideVisible: frame.contentWindow.getComputedStyle(side).display !== 'none',
                        visible: doc.elementFromPoint(header.left + header.width / 2, header.top + header.height / 2)?.closest('#es-id-message-header-toggle') != null,
                        fits: header.left >= actions.left && header.right <= actions.right + 1});
                }
                document.getElementById('result').textContent = JSON.stringify(results);
            })();</script>`);
        const output = execFileSync(process.env.CHROMIUM_PATH || '/usr/bin/chromium', ['--headless', '--no-sandbox', '--disable-gpu', '--allow-file-access-from-files', '--virtual-time-budget=3000', '--dump-dom', 'file://' + join(directory, 'test.html')], {encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore']});
        const results = JSON.parse(output.match(/<pre id="result">(.*?)<\/pre>/s)[1]);
        assert.equal(results.length, 5);
        for (const result of results) {
            if (result.width < 576) {
                assert.equal(result.toolsJustify, 'space-between');
                assert.equal(result.toolsPadding, '4px 24px');
                assert.equal(result.singleHidden, true, JSON.stringify(result));
                assert.equal(result.multipleVisible, true, JSON.stringify(result));
                assert.equal(result.aligned, true, JSON.stringify(result));
                assert.equal(result.visible, true, JSON.stringify(result));
                assert.equal(result.menuVisible, true, JSON.stringify(result));
                assert.equal(result.fits, true, JSON.stringify(result));
                assert.equal(result.sideVisible, false);
                assert.equal(result.position, 'absolute');
            } else {
                assert.equal(result.toolsPadding, '4px');
                assert.equal(result.singleHidden, !result.multipleVisible);
                assert.equal(result.sideVisible, true);
                assert.notEqual(result.position, 'fixed');
            }
        }
    } finally {
        rmSync(directory, {recursive: true, force: true});
    }
});
