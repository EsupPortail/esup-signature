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

for (const template of ['index.html', 'includes/new-featured.html', 'includes/new-all.html']) {
    test('personal workflow menu is clickable in ' + template, {skip: !chromium}, () => {
        const directory = mkdtempSync(join(tmpdir(), 'home-personal-menu-'));
        try {
            const resources = new URL('../../main/resources/', import.meta.url);
            const vendor = new URL('../../../target/classes/static/vendor/bootstrap/dist/', import.meta.url);
            const styles = readFileSync(new URL('css/bootstrap.min.css', vendor), 'utf8')
                + ['layout.css', 'style.css'].map(name => readFileSync(
                    new URL('static/css/' + name, resources), 'utf8')).join('\n');
            const bootstrap = readFileSync(new URL('js/bootstrap.bundle.min.js', vendor), 'utf8');
            const source = readFileSync(new URL('templates/user/home/' + template, resources), 'utf8');
            const start = source.indexOf('<div th:id="\'btn-workflow-');
            assert.ok(start >= 0);
            // Render one owned workflow; backend ownership filtering is unchanged.
            const tile = source.slice(start, source.indexOf('</th:block>', start))
                .replace(/th:id="'([^']+)' \+ \$\{workflow.id\}"/g, 'id="$11"')
                .replace(/th:data-bs-target="'#menu-' \+ \$\{workflow.id\}"/g, 'data-bs-target="#menu-1"')
                .replace(/<span th:text="[^\"]*"><\/span>/g, '<span>TOTO</span>');
            const globalUi = readFileSync(new URL('static/js/modules/ui/GlobalUi.js', resources), 'utf8');
            const listenerStart = globalUi.indexOf("document.querySelectorAll('.toggle-mini-menu')");
            const listener = globalUi.slice(listenerStart, globalUi.indexOf("document.querySelectorAll('.prevent')", listenerStart));
            for (const width of [400, 1280]) {
                writeFileSync(join(directory, 'test.html'), `<style>${styles}
.collapsing { transition: none !important; }</style>
<body class="es-home-page"><div id="es-id-favorites-column" class="col-lg-4">
<div id="es-id-my-favorites"><div id="es-id-my-favorites-workflows" class="d-flex flex-wrap">${tile}</div></div>
</div><pre id="es-test-result"></pre><script>${bootstrap}</script><script>
(async () => {
    const errors = [];
    ${listener}
    let launches = 0;
    document.querySelectorAll('.start-wizard-workflow-button').forEach(link => {
        link.addEventListener('click', event => { event.preventDefault(); launches++; });
    });
    function clickVisibleCenter(button) {
        const bounds = button.getBoundingClientRect();
        const hit = document.elementFromPoint(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2);
        if (!bounds.width || !bounds.height || !button.contains(hit)) {
            errors.push('control covered: ' + button.className);
            return;
        }
        hit.click();
    }
    clickVisibleCenter(document.getElementById('menu-toggle_1'));
    await new Promise(resolve => setTimeout(resolve, 100));
    const menu = document.getElementById('menu-1');
    if (!menu.classList.contains('show')) errors.push('menu did not open');
    for (const selector of ['.workflow-update-button', '.workflow-delete-button']) {
        const button = menu.querySelector(selector);
        let clicks = 0;
        button.addEventListener('click', () => clicks++);
        clickVisibleCenter(button);
        if (clicks !== 1) errors.push('action not clickable: ' + selector);
    }
    if (launches !== 0) errors.push('wizard launched from menu');
    document.getElementById('es-test-result').textContent = JSON.stringify(errors);
})();
</script></body>`);
                const output = execFileSync(chromium, ['--headless', '--no-sandbox', '--disable-gpu',
                    '--window-size=' + width + ',900', '--dump-dom', '--virtual-time-budget=1500',
                    'file://' + join(directory, 'test.html')], {encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore']});
                assert.equal(output.match(/<pre id="es-test-result">([^<]*)<\/pre>/)?.[1], '[]', 'viewport ' + width);
            }
        } finally {
            rmSync(directory, {recursive: true, force: true});
        }
    });
}
