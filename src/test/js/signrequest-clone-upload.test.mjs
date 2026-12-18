import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';
import {nativeElement} from './helpers/native-element.mjs';

const source = readFileSync(new URL('../../main/resources/static/js/modules/signrequests/SignRequestRefusalModal.js', import.meta.url), 'utf8');

for (const existingInitially of [false, true]) {
    test(`clone initializes only when the upload block is displayed (existing=${existingInitially})`, () => {
        const modal = nativeElement();
        const input = nativeElement();
        const upload = nativeElement();
        const existing = nativeElement();
        const radio = nativeElement({checked: existingInitially});
        const elements = new Map([
            ['es-id-clone-modal', modal], ['es-id-multipart-files1', input],
            ['es-id-upload-block', upload], ['es-id-existing-block', existing],
            ['es-id-doc-source-existing', radio]
        ]);
        const creations = [];
        vm.runInNewContext(source.replace(/^import .*;\n/, ''), {
            document: {
                getElementById: id => elements.get(id),
                querySelectorAll: () => [radio],
                querySelector: () => ({getAttribute: () => '5000000'})
            },
            FilesInput: class {constructor(...args) {creations.push(args);}}
        });
        radio.dispatchEvent(new Event('change'));
        assert.equal(creations.length, 0);
        modal.classList.add('show');
        modal.dispatchEvent(new Event('shown.bs.modal'));
        assert.equal(creations.length, Number(!existingInitially));
        radio.checked = true;
        radio.dispatchEvent(new Event('change'));
        assert.equal(upload.style.display, 'none');
        assert.equal(input.required, false);
        radio.checked = false;
        radio.dispatchEvent(new Event('change'));
        assert.equal(creations.length, 1);
        assert.equal(creations[0][0], input);
        assert.equal(creations[0][1], 5000000);
        assert.equal(upload.style.display, '');
        assert.equal(input.required, true);
        modal.classList.remove('show');
        modal.dispatchEvent(new Event('hidden.bs.modal'));
        modal.classList.add('show');
        modal.dispatchEvent(new Event('shown.bs.modal'));
        assert.equal(creations.length, 1);
    });
}
