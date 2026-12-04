import test from 'node:test';
import assert from 'node:assert/strict';
import {PdfLayerController} from '../../main/resources/static/js/modules/utils/pdf/PdfLayerController.js';

const issuer = 'https://signature.example/esup';
const control = `${issuer}/public/control/token`;
const metadata = {type: 'Signature calligraphique', issuer, control, proof_id: 'proof',
    layer_id: 'layer_12', email: 'signer@example.org'};

test('only intercepts control links belonging to this instance, including legacy metadata', () => {
    const controller = new PdfLayerController({});
    assert.equal(controller.isLocalSignature(metadata, control, `${issuer}/`), true);
    assert.equal(controller.isLocalSignature({...metadata, issuer: undefined}, control, issuer), true);
    assert.equal(controller.isLocalSignature(metadata, 'https://external.example/public/control/token', issuer), false);
    assert.equal(controller.isLocalSignature({...metadata, issuer: 'https://external.example'}, control, issuer), false);
    assert.equal(controller.isLocalSignature(metadata, 'https://signature.example/other/public/control/token', issuer), false);
    assert.equal(controller.isLocalSignature(metadata, `${issuer}/user/profile`, issuer), false);
    assert.equal(controller.isLocalSignature(metadata, control, ''), false);
    assert.equal(controller.isLocalSignature(metadata, 'invalid-url', issuer), false);
});

test('uses DTO content, prevents navigation, highlights the correct step and disposes the popup', t => {
    const events = new Map();
    const removed = [];
    const link = {href: control, addEventListener: (name, listener) => events.set(name, listener),
        removeAttribute: name => removed.push(name), setAttribute() {}};
    const section = {dataset: {}, querySelector: () => link};
    const classes = new Set(['bg-light']);
    const recipient = layer => ({dataset: {recipientEmail: metadata.email},
        closest: () => ({dataset: {layerId: layer}}),
        parentNode: {classList: {toggle: (name, active) => active ? classes.add(name) : classes.delete(name)}},
        classList: {toggle: (name, active) => active ? classes.add(name) : classes.delete(name)}});
    const matching = recipient('layer_12');
    const other = recipient('layer_13');
    other.classList.toggle = () => assert.fail('Unrelated step must not be highlighted');
    const content = {querySelectorAll: () => []};
    const card = {dataset: {signatureId: 'proof'}, querySelector: () => ({cloneNode: () => content})};
    let shown = 0;
    let disposed = false;
    const originalDocument = globalThis.document;
    const originalBootstrap = globalThis.bootstrap;
    t.after(() => {
        if (originalDocument === undefined) delete globalThis.document;
        else globalThis.document = originalDocument;
        if (originalBootstrap === undefined) delete globalThis.bootstrap;
        else globalThis.bootstrap = originalBootstrap;
    });
    globalThis.document = {body: {dataset: {esupSignatureIssuer: issuer}},
        querySelectorAll: selector => selector === '.recipient-name, .es-recipient-status' ? [matching, other] : [card]};
    globalThis.bootstrap = {Popover: class {
        constructor(anchor, options) {
            assert.equal(anchor, link);
            assert.equal(options.content, content);
            assert.ok(removed.includes('title'), 'PDF.js control URL must not become the popup header');
            assert.ok(removed.includes('data-bs-original-title'));
        }
        show() { shown++; }
        hide() {}
        dispose() { disposed = true; }
    }};
    const controller = new PdfLayerController({});
    controller.setupLocalSignatureLink(section, {contentsObj: {str: JSON.stringify(metadata)}});
    assert.ok(removed.includes('href'));
    let prevented = false;
    events.get('click')({preventDefault: () => { prevented = true; }, stopImmediatePropagation() {}});
    assert.equal(prevented, true);
    assert.equal(shown, 1);
    events.get('shown.bs.popover')();
    assert.ok(classes.has('bg-primary-subtle'));
    assert.ok(!classes.has('bg-light'));
    events.get('hidden.bs.popover')();
    assert.ok(classes.has('bg-light'));
    assert.ok(!classes.has('bg-primary-subtle'));
    controller.disposeLocalAnnotationInteractions({querySelectorAll: () => [section]});
    assert.equal(disposed, true);
});

test('other local annotations highlight their recipient without relying on PDF.js popups', t => {
    const originalDocument = globalThis.document;
    t.after(() => {
        if (originalDocument === undefined) delete globalThis.document;
        else globalThis.document = originalDocument;
    });
    const classes = new Set(['bg-light']);
    const recipient = {dataset: {recipientEmail: metadata.email},
        closest: () => ({dataset: {layerId: 'layer_12'}}),
        parentNode: {classList: {toggle: (name, active) => active ? classes.add(name) : classes.delete(name)}},
        classList: {toggle: (name, active) => active ? classes.add(name) : classes.delete(name)}};
    globalThis.document = {body: {dataset: {esupSignatureIssuer: issuer}},
        querySelectorAll: () => [recipient]};
    const controller = new PdfLayerController({});
    const events = new Map();
    const section = {dataset: {}, addEventListener: (name, listener) => {
        assert.equal(events.has(name), false, 'No duplicate listeners on a layer refresh');
        events.set(name, listener);
    }};
    const annotation = {contentsObj: {str: JSON.stringify({...metadata, layer_id: 'sign_12_signer'})}};
    controller.setupLocalAnnotationHighlight(section, annotation);
    controller.setupLocalAnnotationHighlight(section, annotation);
    events.get('mouseenter')();
    assert.ok(classes.has('bg-primary-subtle'));
    events.get('mouseleave')();
    assert.ok(classes.has('bg-light'));
    assert.ok(!classes.has('bg-primary-subtle'));
    events.get('focusin')();
    assert.ok(classes.has('bg-primary-subtle'));
    const signatureHighlight = controller.createRecipientHighlight(metadata);
    signatureHighlight(true);
    signatureHighlight(true);
    signatureHighlight(false);
    assert.ok(classes.has('bg-primary-subtle'), 'Closing a signature popup must preserve annotation hover');
    controller.disposeLocalAnnotationInteractions({querySelectorAll: () => [section]});
    assert.ok(classes.has('bg-light'));
    assert.ok(!classes.has('bg-primary-subtle'));
    const foreignSection = {dataset: {}, addEventListener: () => assert.fail('Foreign annotation')};
    controller.setupLocalAnnotationHighlight(foreignSection, {
        contents: JSON.stringify({...metadata, issuer: 'https://external.example'})
    });
    assert.equal(foreignSection.dataset.esLocalAnnotation, undefined);
});
