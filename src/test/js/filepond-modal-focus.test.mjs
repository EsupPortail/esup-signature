import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/modules/utils/FilePondWidget.js', import.meta.url), 'utf8');

function fixture({focused = true, modalOpen = true, accepted = true} = {}) {
    const calls = [];
    const modal = {
        isConnected: true,
        classList: {contains: () => modalOpen},
        focus: options => calls.push(['focus', options.preventScroll])
    };
    const element = {
        closest: () => {
            if (modalOpen) return modal;
            return null;
        },
        removeEntries: id => calls.push(['remove', id])
    };
    const document = {activeElement: {}};
    if (focused) document.activeElement = element;
    const context = vm.createContext({document});
    vm.runInContext(source.slice(source.indexOf('class FilePondWidget')).replaceAll('import.meta.url', '"http://signature.test/FilePondWidget.js"')
        + '\nglobalThis.Widget = FilePondWidget;', context);
    const widget = Object.create(context.Widget.prototype);
    widget.element = element;
    widget.options = {beforeRemoveFile: async () => accepted};
    widget.getFile = () => ({id: 'document', abortProcessing() {}});
    return {widget, calls, document};
}

test('removing the focused document restores modal focus without scrolling', async () => {
    const {widget, calls} = fixture();
    await widget.removeFile('document');
    assert.deepEqual(calls, [['remove', 'document'], ['focus', true]]);
});

test('removal outside an open modal does not restore focus', async () => {
    const {widget, calls} = fixture({modalOpen: false});
    await widget.removeFile('document');
    assert.deepEqual(calls, [['remove', 'document']]);
});

test('focus moved during the server request is preserved', async () => {
    const {widget, calls, document} = fixture();
    widget.options.beforeRemoveFile = async () => {
        document.activeElement = {};
        return true;
    };
    await widget.removeFile('document');
    assert.deepEqual(calls, [['remove', 'document']]);
});

test('refused removal preserves the document and focus', async () => {
    const {widget, calls} = fixture({accepted: false});
    await widget.removeFile('document');
    assert.deepEqual(calls, []);
});
