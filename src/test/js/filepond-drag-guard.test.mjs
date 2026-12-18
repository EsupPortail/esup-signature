import assert from 'node:assert/strict';
import {cpSync, mkdirSync, mkdtempSync, readFileSync, rmSync} from 'node:fs';
import {execFileSync} from 'node:child_process';
import {tmpdir} from 'node:os';
import {join, resolve} from 'node:path';
import test from 'node:test';
import vm from 'node:vm';

const path = 'esm/elements/FilePondEntryList/index-svelte.js';
const original = readFileSync(join('node_modules/filepond', path), 'utf8');
const directory = mkdtempSync(join(tmpdir(), 'esup-filepond-test-'));
let patched;
try {
    for (const file of [path, 'esm/elements/attachments/measurable.js']) {
        const destination = join(directory, file);
        mkdirSync(resolve(destination, '..'), {recursive: true});
        cpSync(join('node_modules/filepond', file), destination);
    }
    execFileSync('git', ['apply', resolve('src/main/frontend/filepond-5.0.7.patch')], {cwd: directory});
    patched = readFileSync(join(directory, path), 'utf8');
} finally {
    rmSync(directory, {recursive: true, force: true});
}

function effect(source, marker) {
    const start = source.lastIndexOf('T(() => {', source.indexOf(marker));
    return source.slice(start, source.indexOf('\n  });', start) + 6);
}

for (const marker of ['const { viewPosition: e }', 'id: e,\n      element: r,']) {
    test(`drag effect waits for measurement: ${marker.split('\n')[0]}`, () => {
        let calculations = 0;
        let measured;
        const context = {
            T: callback => callback(), t: value => value(), b: callback => callback(),
            a: () => ({viewPosition: {x: 10, y: 10}}), j: () => measured, g: () => undefined,
            ie: () => 80, ye: () => true, ae: () => 20, u: () => undefined, v: () => undefined,
            n() {}, te: () => true,
            ee: rectangle => {assert.ok(rectangle); calculations++;},
            $: () => ({x: 0, y: 0})
        };
        assert.throws(() => vm.runInNewContext(effect(original, marker), context));
        vm.runInNewContext(effect(patched, marker), context);
        assert.equal(calculations, 0);
        if (marker.startsWith('const')) {
            measured = {x: 0, y: 0, width: 100, height: 100};
            vm.runInNewContext(effect(patched, marker), context);
            assert.equal(calculations, 1);
        }
    });
}
