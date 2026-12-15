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

test('favorite tiles keep their star in the corner and follow favorite state', {skip: !chromium}, () => {
    const directory = mkdtempSync(join(tmpdir(), 'home-favorite-tiles-'));
    try {
        const resources = new URL('../../main/resources/', import.meta.url);
        const bootstrap = readFileSync(new URL('../../../target/classes/static/vendor/bootstrap/dist/css/bootstrap.min.css', import.meta.url), 'utf8');
        const styles = bootstrap + ['layout.css', 'style.css']
            .map(name => readFileSync(new URL('static/css/' + name, resources), 'utf8')).join('\n')
            + ['regular', 'solid'].map(kind => readFileSync(new URL(
                '../../../target/classes/static/vendor/@flaticon/flaticon-uicons/css/' + kind + '/rounded.css',
                import.meta.url), 'utf8')).join('\n');
        const tiles = ['workflow', 'form'].map(type => readFileSync(
            new URL('templates/user/home/includes/new-' + type + '.html', resources), 'utf8')
            .replace(/<\/?(?:html|th:block)\b[^>]*>/g, '')
            // This fixture starts with inactive favorites; HomeSearchBrowserIT covers Thymeleaf rendering.
            .replace(/(<i class=")([^"]+)("[^>]*th:classappend="[^"]*"[^>]*>)/g,
                '$1$2 fi-rr-star text-secondary$3')).join('');
        const script = readFileSync(new URL('static/js/modules/ui/HomeUi.js', resources), 'utf8')
            .replace(/^import .*;$/gm, '').replace('export class HomeUi', 'class HomeUi');
        writeFileSync(join(directory, 'test.html'), `<style>${styles}
#es-id-new-workflow *, #es-id-new-form * { transition: none !important; }</style>${tiles}<pre id="result"></pre>
            <script>${script}
            (async () => {
            const errors = [];
            if (window.$ !== undefined || window.jQuery !== undefined) errors.push('unexpected jQuery');
            const home = Object.create(HomeUi.prototype);
            home.syncFavoriteItem = () => {};
            home.syncFavoriteEmptyState = () => {};
            let favorite = false;
            let requests = 0;
            window.fetch = async () => { requests++; favorite = !favorite; return {ok: true, json: async () => favorite}; };
            document.head.insertAdjacentHTML('beforeend', '<meta name="_csrf_header" content="csrf"><meta name="_csrf" content="test">');
            home.initFavoriteToggles();
            for (const root of document.querySelectorAll('#es-id-new-workflow, #es-id-new-form')) {
                const link = root.querySelector('button');
                const indicator = link.querySelector('.es-favorite-icon');
                const icon = indicator.querySelector('i');
                link.dataset.esItemId = '1';
                link.setAttribute('aria-pressed', 'false');
                if (!icon.classList.contains('text-secondary')) errors.push('initial inactive state');
                if (root.querySelectorAll('button, a').length !== 1 || indicator.getAttribute('aria-hidden') !== 'true') errors.push('single control');
                const bounds = link.getBoundingClientRect();
                const star = indicator.getBoundingClientRect();
                const heading = root.querySelector('h6');
                const tileIcon = heading.querySelector('i:first-child');
                for (const width of [160, 210]) {
                    link.style.setProperty('width', width + 'px', 'important');
                    for (const label of ['sign_cachet', 'Circuit de David Lemaignent']) {
                        heading.querySelector('span').textContent = label;
                        const headingBounds = heading.getBoundingClientRect();
                        const iconBounds = tileIcon.getBoundingClientRect();
                        if (headingBounds.bottom < iconBounds.bottom) errors.push('clipped tile icon at ' + width + ': ' + label);
                    }
                }
                if (Math.abs(star.right - bounds.right) > 2 || Math.abs(star.top - bounds.top) > 2) errors.push('corner');
                if (getComputedStyle(indicator).padding !== '0px' || getComputedStyle(icon).fontSize !== '20px') errors.push('indicator size');
                icon.click();
                await new Promise(resolve => setTimeout(resolve, 0));
                if (link.getAttribute('aria-pressed') !== 'true' || !icon.classList.contains('text-warning')) errors.push('active state');
                if (getComputedStyle(icon, '::before').content === 'none'
                    || getComputedStyle(icon, '::before').fontFamily !== 'uicons-solid-rounded') errors.push('active glyph');
                if (getComputedStyle(link).borderTopWidth !== '2px') errors.push('active width');
                if (getComputedStyle(link).borderTopColor !== getComputedStyle(icon).color) errors.push('active color ' + getComputedStyle(link).borderTopColor + ' warning=' + getComputedStyle(link).getPropertyValue('--bs-warning') + ' / ' + getComputedStyle(icon).color);
                link.click();
                await new Promise(resolve => setTimeout(resolve, 0));
                if (link.getAttribute('aria-pressed') !== 'false' || !icon.classList.contains('text-secondary')) errors.push('inactive state');
                if (getComputedStyle(link).borderTopWidth !== '1px') errors.push('inactive width');
            }
            if (requests !== 4) errors.push('request count');
            document.getElementById('result').textContent = JSON.stringify(errors);
            })();
            </script>`);
        const output = execFileSync(chromium, ['--headless', '--no-sandbox', '--disable-gpu', '--dump-dom', '--virtual-time-budget=1500',
            'file://' + join(directory, 'test.html')], {encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore']});
        assert.equal(output.match(/<pre id="result">([^<]*)<\/pre>/)?.[1], '[]');
    } finally {
        rmSync(directory, {recursive: true, force: true});
    }
});
