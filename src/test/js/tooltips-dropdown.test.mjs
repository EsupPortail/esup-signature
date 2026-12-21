import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';
import {nativeElement} from './helpers/native-element.mjs';

const source = readFileSync(new URL('../../main/resources/static/js/modules/utils/Tooltips.js', import.meta.url), 'utf8');

for (const type of ['mouseover', 'focusin']) {
    test(`${type} preserves dropdown titles without creating a conflicting Bootstrap tooltip`, () => {
        const listeners = new Map();
        const created = [];
        vm.runInNewContext(source.replaceAll('export function ', 'function ') + '\ninitTooltips();', {
            document: {
                documentElement: nativeElement(),
                addEventListener: (type, handler) => listeners.set(type, handler)
            },
            MutationObserver: class {observe() {}},
            bootstrap: {Tooltip: class {
                constructor(element) { created.push(element); }
                show() {}
            }}
        });
        const dropdown = nativeElement({dataset: {bsToggle: 'dropdown'}});
        dropdown.setAttribute('title', 'Actions');
        dropdown.closest = () => dropdown;
        listeners.get(type)({type, target: dropdown, relatedTarget: null});
        assert.equal(created.length, 0);
        assert.equal(dropdown.getAttribute('title'), 'Actions');

        const button = nativeElement();
        button.setAttribute('title', 'Action');
        button.closest = () => button;
        listeners.get(type)({type, target: button, relatedTarget: null});
        assert.deepEqual(created, [button]);
    });
}
