import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/modules/utils/FilePondWidget.js', import.meta.url), 'utf8');
const context = vm.createContext({});
vm.runInContext(source.slice(source.indexOf('class FilePondWidget')).replaceAll('import.meta.url', '"http://signature.test/FilePondWidget.js"')
    + '\nglobalThis.Widget = FilePondWidget;', context);

test('revealing FilePond removes its skeleton and restores its visibility', () => {
    const calls = [];
    const widget = Object.create(context.Widget.prototype);
    widget.loading = {remove: () => calls.push('remove skeleton')};
    widget.element = {classList: {remove: value => calls.push(value)}};
    widget.reveal();
    assert.deepEqual(calls, ['remove skeleton', 'd-none']);
    assert.equal(widget.loading, null);
    widget.reveal();
    assert.deepEqual(calls, ['remove skeleton', 'd-none', 'd-none']);
});
