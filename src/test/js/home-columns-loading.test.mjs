import test from 'node:test';
import assert from 'node:assert/strict';
import {existsSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync} from 'node:fs';
import {homedir, tmpdir} from 'node:os';
import {join} from 'node:path';
import {execFileSync} from 'node:child_process';

const cache = join(homedir(), '.cache/ms-playwright');
let chromium = process.env.CHROMIUM_PATH;
if (!chromium && existsSync(cache)) {
    chromium = readdirSync(cache).filter(name => name.startsWith('chromium-'))
        .map(name => join(cache, name, 'chrome-linux64/chrome')).find(existsSync);
}

const resources = new URL('../../main/resources/', import.meta.url);
const template = readFileSync(new URL('templates/user/home/index.html', resources), 'utf8');
const initialScript = readFileSync(new URL('static/js/HomeInitialColumns.js', resources), 'utf8');
assert.match(template, /id="es-home-initial-columns"\s+th:src="@\{\/js\/HomeInitialColumns.js/);
const homeScript = readFileSync(new URL('static/js/modules/ui/HomeUi.js', resources), 'utf8')
    .replace(/^import .*;$/gm, '').replace('export class HomeUi', 'class HomeUi');

test('home columns retain their initial widths when HomeUi initializes', {skip: !chromium}, () => {
    const directory = mkdtempSync(join(tmpdir(), 'home-columns-loading-'));
    try {
        writeFileSync(join(directory, 'HomeInitialColumns.js'), initialScript);
        const bootstrap = readFileSync(new URL('../../../target/classes/static/vendor/bootstrap/dist/css/bootstrap.min.css', import.meta.url), 'utf8');
        for (const hasFavorites of [true, false]) {
            for (const collapsed of [null, 'true', 'false']) {
                for (const balanced of [null, 'true', 'false']) {
                    writeFileSync(join(directory, 'test.html'), `<meta http-equiv="Content-Security-Policy" content="script-src 'self' 'nonce-test'; style-src 'unsafe-inline'">
                        <style>${bootstrap}</style>
                        <div class="row">
                            <div id="es-id-documents-column" class="col-12 col-lg-8 col-xl-9"></div>
                            <div id="es-id-favorites-column" class="col-12 col-lg-4 col-xl-3" data-has-favorites="${hasFavorites}"></div>
                        </div>
                        <button id="es-id-toggle-size-btn"></button><pre id="result"></pre>
                        <script nonce="test">
                        localStorage.clear();
                        const collapsed = ${JSON.stringify(collapsed)};
                        const balanced = ${JSON.stringify(balanced)};
                        if (collapsed !== null) localStorage.setItem('esup-favorites-sidebar-collapsed', collapsed);
                        if (balanced !== null) localStorage.setItem('esup-favorites-sidebar-balanced', balanced);
                        </script><script src="HomeInitialColumns.js"></script><script nonce="test">
                        const bounds = () => ['es-id-documents-column', 'es-id-favorites-column']
                            .map(id => document.getElementById(id).getBoundingClientRect().width);
                        const before = bounds();
                        const initialClasses = document.getElementById('es-id-documents-column').className;
                        ${homeScript}
                        globalThis.esupMessage = key => key;
                        const home = Object.create(HomeUi.prototype);
                        home.initFavoritesSidebarToggle();
                        const after = bounds();
                        document.getElementById('result').textContent = JSON.stringify({before, after, initialClasses});
                        </script>`);
                    const output = execFileSync(chromium, ['--headless', '--no-sandbox', '--disable-gpu', '--window-size=1600,900',
                        '--dump-dom', 'file://' + join(directory, 'test.html')],
                        {encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore']});
                    const result = JSON.parse(output.match(/<pre id="result">([^<]*)<\/pre>/)[1]);
                    assert.deepEqual(result.before, result.after, JSON.stringify({hasFavorites, collapsed, balanced}));
                    const hidden = collapsed === 'true' || (collapsed === null && !hasFavorites);
                    assert.equal(result.before[1] === 0, hidden);
                    if (!hidden && balanced === 'true') {
                        assert.match(result.initialClasses, /col-lg-7/);
                    }
                }
            }
        }
    } finally {
        rmSync(directory, {recursive: true, force: true});
    }
});
