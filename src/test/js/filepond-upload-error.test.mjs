import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';
import {nativeElement} from './helpers/native-element.mjs';

const source = readFileSync(new URL('../../main/resources/static/js/modules/utils/FilesInput-FilePond.js', import.meta.url), 'utf8');

function createAdapter() {
    const elements = [];
    const events = [];
    const requests = [];
    const prompts = [];
    const context = vm.createContext({
        esupMessage: (key, fallback) => ({
            'filepond.error.upload': 'Erreur durant le transfert',
            'filepond.password.title': 'Déverrouiller le PDF : {0}',
            'filepond.password.explanation': 'Saisissez le mot de passe pour importer le PDF sans protection.',
            'filepond.password.unlock': 'Déverrouiller',
            'common.action.cancel': 'Annuler'
        }[key] ?? fallback),
        window: {alert: () => assert.fail('Upload errors must appear inline')},
        esupDialog: {
            alert: () => assert.fail('Upload errors must appear inline'),
            prompt: options => {
                const input = nativeElement();
                const dialog = nativeElement({querySelector: () => input,
                    dismiss() { this.dispatchEvent(new Event('hidden.bs.modal')); }});
                prompts.push({...options, callback(value) {
                    const result = options.callback(value);
                    if (result !== false && value !== null) dialog.dispatchEvent(new Event('hidden.bs.modal'));
                    return result;
                }});
                return dialog;
            }
        },
        document: {createElement: () => ({
            textContent: '',
            setAttribute(name, value) {this[name] = value;},
            get innerHTML() {
                return this.textContent.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;');
            }
        })},
        CustomEvent: class extends Event {
            constructor(type, options) { super(type, options); this.detail = options.detail; }
        },
        setTimeout, clearTimeout,
        FormData: class {
            constructor() {this.values = new Map();}
            append(name, value) {this.values.set(name, value);}
        },
        XMLHttpRequest: class extends EventTarget {
            constructor() {super(); this.upload = new EventTarget(); requests.push(this);}
            open() {}
            setRequestHeader() {}
            send(body) {this.body = body;}
            abort() {this.aborted = true;}
        }
    });
    vm.runInContext(source.slice(source.indexOf('class FilePondFilesInputAdapter'))
        + '\nglobalThis.Adapter = FilePondFilesInputAdapter;', context);
    const input = nativeElement({id: 'multipartFiles'});
    input.addEventListener('fileuploaderror', event => events.push({name: event.type, args: event.detail}));
    const adapter = new context.Adapter({
        input,
        csrf: {headerName: 'X-CSRF-TOKEN', token: 'test'},
        changeUploadUrl: () => '/ws-secure/global/add-docs/6421'
    });
    adapter.processingStatus = nativeElement({firstElementChild: nativeElement()});
    adapter.pond = {element: {insertAdjacentElement: (position, element) => {
        assert.equal(position, 'afterend');
        elements.push(element);
    }}};
    return {adapter, elements, events, requests, prompts};
}

test('HTTP 400 displays the server message once and restores the upload controls', () => {
    const {adapter, elements, events, requests} = createAdapter();
    adapter.locked = true;
    const message = 'PDF <locked.pdf> & protected';
    adapter.processFile('multipartFiles', {name: 'locked.pdf'},
        () => assert.fail('Failed upload must not succeed'),
        error => adapter.notifyUploadError(adapter.getUploadErrorMessage(error)), () => {}, () => {});
    requests[0].status = 400;
    requests[0].responseText = message;
    requests[0].onload();
    adapter.notifyUploadError(message);

    assert.equal(elements.length, 1);
    assert.equal(elements[0].textContent, message);
    assert.equal(elements[0].innerHTML, 'PDF &lt;locked.pdf&gt; &amp; protected');
    assert.equal(elements[0].id, 'es-id-filepond-upload-error-multipartFiles');
    assert.equal(elements[0].role, 'alert');
    assert.ok(elements[0].className.includes('alert-danger'));
    assert.equal(elements[0].hidden, false);
    assert.equal(events.length, 1);
    assert.equal(events[0].name, 'fileuploaderror');
    assert.equal(events[0].args[0], message);
    assert.equal(adapter.locked, false);
});

test('password challenge retries the same file and reports an incorrect password before success', () => {
    const {adapter, requests, prompts} = createAdapter();
    const file = {name: '<locked>.pdf'};
    let result;
    adapter.rememberActiveUploadDocuments = () => {};
    adapter.processFile('multipartFiles', file, response => {result = response;},
        () => assert.fail('Password challenge must allow a retry'), () => {}, () => {});
    const reject = (index, message) => {
        requests[index].status = 400;
        requests[index].responseText = JSON.stringify({code: 'PDF_PASSWORD_REQUIRED', message});
        requests[index].onload();
    };
    reject(0, 'Password required');
    assert.equal(prompts[0].inputType, 'password');
    assert.equal(prompts[0].title, 'Déverrouiller le PDF : &lt;locked&gt;.pdf');
    assert.equal(prompts[0].callback(''), false);
    assert.equal(requests.length, 1);
    prompts[0].callback('wrong');
    assert.equal(requests[1].body.values.get('pdfPassword'), 'wrong');
    assert.equal(requests[1].body.values.get('multipartFiles'), file);
    reject(1, 'Incorrect password');
    assert.ok(prompts[1].message.startsWith('Incorrect password'));
    prompts[1].callback('correct');
    requests[2].status = 200;
    requests[2].responseText = '[]';
    requests[2].onload();
    assert.equal(result, '[]');
});

test('cancelling the password dialog aborts the upload without a retry', () => {
    const {adapter, requests, prompts} = createAdapter();
    let aborts = 0;
    adapter.rememberAbortedUpload = () => {};
    adapter.handleUploadAbort = () => {};
    const upload = adapter.processFile('multipartFiles', {name: 'locked.pdf'},
        () => assert.fail('Cancelled upload must not succeed'), () => assert.fail('Must abort'),
        () => {}, () => {aborts++;});
    requests[0].status = 400;
    requests[0].responseText = JSON.stringify({code: 'PDF_PASSWORD_REQUIRED', message: 'Password required'});
    requests[0].onload();
    prompts[0].callback(null);
    prompts[0].callback('too late');
    upload.abort();
    assert.equal(requests.length, 1);
    assert.equal(aborts, 1);
});

test('network failures display the localized fallback inline', () => {
    const {adapter, elements, requests} = createAdapter();
    adapter.processFile('multipartFiles', {name: 'test.pdf'}, () => assert.fail('Must not succeed'),
        error => adapter.notifyUploadError(adapter.getUploadErrorMessage(error)), () => {}, () => {});
    requests[0].onerror();
    assert.equal(elements[0].textContent, 'Erreur durant le transfert');
});

test('retry hides the previous error and reuses the same alert on failure', () => {
    const {adapter, elements} = createAdapter();
    adapter.notifyUploadError('First failure');
    adapter.rememberActiveUpload = () => {};
    adapter.handleProcessStart({});
    assert.equal(elements[0].hidden, true);
    adapter.notifyUploadError('Second failure');
    assert.equal(elements.length, 1);
    assert.equal(elements[0].textContent, 'Second failure');
    assert.equal(elements[0].hidden, false);
});

for (const fails of [false, true]) {
    test(`validated upload freezes controls through order synchronization and restores them (failure=${fails})`, async () => {
        const {adapter} = createAdapter();
        let completeUpload;
        let completeOrder;
        const uploading = new Promise(resolve => {completeUpload = resolve;});
        const ordering = new Promise((resolve, reject) => {completeOrder = {resolve, reject};});
        adapter.cleanupAbortedUploads = async () => {};
        adapter.getFilesToProcess = () => [{}];
        adapter.pond.processFiles = () => uploading;
        adapter.synchronizeDocumentOrder = () => ordering;
        adapter.triggerBatchUploadSuccess = () => {};
        const result = adapter.upload();
        assert.equal(adapter.pond.element.inert, true);
        await new Promise(resolve => setImmediate(resolve));
        completeUpload([]);
        await new Promise(resolve => setImmediate(resolve));
        assert.equal(adapter.pond.element.inert, true);
        if (fails) {
            completeOrder.reject(new Error('reorder failed'));
        } else {
            completeOrder.resolve();
        }
        await result;
        assert.equal(adapter.pond.element.inert, false);
        assert.equal(adapter.locked, false);
    });
}
