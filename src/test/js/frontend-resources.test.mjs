import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {existsSync, mkdtempSync, readFileSync, rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import test from 'node:test';
import vm from 'node:vm';

test('frontend build supplies the telephone assets referenced by the layouts', () => {
    const output = mkdtempSync(join(tmpdir(), 'esup-frontend-'));
    try {
        execFileSync(process.execPath, ['src/main/frontend/copy-resources.mjs',
            '--output', join(output, 'main'), '--test-output', join(output, 'test')], {stdio: 'pipe'});
        for (const layout of ['head.html', 'head-lite.html', 'head-full.html', 'scripts.html']) {
            const template = readFileSync(`src/main/resources/templates/fragments/layout/${layout}`, 'utf8');
            const references = [...template.matchAll(/\/vendor\/intl-tel-input\/[^()"\s]+/g)];
            assert.ok(references.length > 0, layout);
            for (const [resource] of references) {
                assert.ok(existsSync(join(output, 'main/static', resource)), resource);
            }
        }
        for (const asset of ['dist/img/flags.webp', 'dist/img/flags@2x.webp', 'LICENSE']) {
            assert.ok(existsSync(join(output, 'main/static/vendor/intl-tel-input', asset)), asset);
        }
        const scripts = readFileSync('src/main/resources/templates/fragments/layout/scripts.html', 'utf8');
        assert.ok(existsSync(join(output, 'main/static/vendor/hammerjs/hammer.min.js')));
        assert.match(scripts, /\/vendor\/hammerjs\/hammer\.min\.js/);
        const telephoneScript = scripts.match(/<script\b[^>]*intlTelInputWithUtils\.js[^>]*>/);
        assert.ok(telephoneScript);
        assert.doesNotMatch(telephoneScript[0], /\btype\s*=\s*["']module["']|\basync\b|\bdefer\b/);
        const context = vm.createContext({});
        vm.runInContext(readFileSync(join(output,
            'main/static/vendor/intl-tel-input/dist/js/intlTelInputWithUtils.js'), 'utf8'), context);
        assert.equal(typeof context.intlTelInput, 'function');
        assert.equal(typeof context.intlTelInput.utils.isValidNumber, 'function');
    } finally {
        rmSync(output, {recursive: true, force: true});
    }
});
