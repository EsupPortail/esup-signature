import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';
import {nativeElement} from './helpers/native-element.mjs';

const read = path => readFileSync(new URL('../../main/resources/' + path, import.meta.url), 'utf8');

test('add-doc initializes FilePond only once after opening and clears it on every close', () => {
    const input = nativeElement();
    const modal = nativeElement();
    let clears = 0;
    let creations = 0;
    let argumentsReceived;
    const context = vm.createContext({document: {
        getElementById: id => new Map([['es-id-send-sign-file-input', input], ['es-id-add-doc', modal]]).get(id),
        querySelector: () => ({content: '5000000'})
    }, FilesInput: class {
        constructor(...args) {
            creations++;
            argumentsReceived = args;
            this.adapter = {clear() { clears++; }};
        }
    }});
    vm.runInContext(read('static/js/modules/signrequests/SignRequestAddDoc.js').replace(/^import .*;\n/, ''), context);
    assert.equal(creations, 0);
    modal.dispatchEvent(new Event('show.bs.modal'));
    modal.dispatchEvent(new Event('hidden.bs.modal'));
    assert.equal(creations, 0);
    assert.equal(clears, 0);
    modal.dispatchEvent(new Event('shown.bs.modal'));
    assert.equal(creations, 1);
    assert.equal(argumentsReceived[0], input);
    assert.equal(argumentsReceived[1], 5000000);
    modal.dispatchEvent(new Event('hidden.bs.modal'));
    assert.equal(clears, 1);
    modal.dispatchEvent(new Event('shown.bs.modal'));
    assert.equal(creations, 1);
    modal.dispatchEvent(new Event('hidden.bs.modal'));
    assert.equal(clears, 2);
});

test('add-doc keeps native multipart submission and shared ZIP handling', () => {
    const source = read('static/js/modules/utils/FilesInput-FilePond.js');
    const context = vm.createContext({EventFactory: class {}});
    vm.runInContext(source.slice(source.indexOf('export default class')).replace('export default class', 'class')
        + '\nglobalThis.adapter = Object.create(FilePondFilesInputAdapter.prototype);'
        + '\nglobalThis.filesInput = Object.create(FilesInputFilePond.prototype);', context);
    for (const [action, expected] of [['/user/signbooks/add-docs/12?csrf=token', true], ['/user/signrequests/clone/12', true], ['/user/wizard', false]]) {
        context.adapter.filesInput = {form: {getAttribute: () => action}};
        assert.equal(context.adapter.usesNativeMultipartSubmit(), expected);
    }
    const container = nativeElement();
    const checkbox = nativeElement();
    context.filesInput.form = {querySelector: selector => {
        if (selector === '[data-es-unzip-option-container]') return container;
        return checkbox;
    }};
    let files = [{name: 'documents.ZIP', type: 'application/zip'}];
    context.filesInput.adapter = {getNativeFiles: () => files};
    context.filesInput.updateZipOptionVisibility();
    assert.equal(checkbox.checked, true);
    assert.equal(container.classList.contains('d-none'), false);
    files = [];
    context.filesInput.updateZipOptionVisibility();
    assert.equal(checkbox.checked, false);
    assert.equal(container.classList.contains('d-none'), true);
    const template = read('templates/user/signrequests/includes/modals/add-doc.html');
    assert.match(template, /id="es-id-unzip-option-container" data-es-unzip-option-container/);
    assert.match(template, /id="es-id-unzip-option" data-es-unzip-option/);
});
