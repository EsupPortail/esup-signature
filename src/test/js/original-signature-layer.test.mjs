import test from 'node:test';
import assert from 'node:assert/strict';
import {PdfLayerController} from '../../main/resources/static/js/modules/utils/pdf/PdfLayerController.js';

function controller(pages) {
    return new PdfLayerController({
        numPages: pages.length,
        pdfDoc: {getPage: async number => ({getAnnotations: async () => pages[number - 1]})}
    });
}

function metadata(proofId, layerId) {
    return JSON.stringify({type: 'Signature calligraphique', control: 'https://signature.example/control',
        proof_id: proofId, layer_id: layerId});
}

test('finds the original signature layer by UUID across pages, ignoring other signatures', async () => {
    const layers = controller([
        [{contents: metadata('other-proof', 'layer_1')}],
        [{contentsObj: {str: metadata('original-proof', 'layer_12')}}]
    ]);
    assert.equal(await layers.findSignatureLayer('original-proof'), 'layer_12');
});

test('does not select an unrelated layer when the UUID cannot be found', async () => {
    const layers = controller([[{contents: 'An ordinary annotation'},
        {contents: metadata('other-proof', 'layer_12')}]]);
    assert.equal(await layers.findSignatureLayer('missing-proof'), null);
});

test('handles a viewer whose document has not yet loaded', async () => {
    assert.equal(await new PdfLayerController({pdfDoc: null}).findSignatureLayer('proof'), null);
});

const alice = 'layer_12_recipients_1_action_aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa';
const bob = 'layer_12_recipients_2-3_action_bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb';
const actionLayers = [{name: alice}, {name: bob}, {name: 'layer_20'}];

test('groups all actions of a step and isolates the targeted recipients', () => {
    const layers = controller([]);
    assert.deepEqual(layers.resolveLayerNames(1, 'layer_12', actionLayers), [alice, bob]);
    assert.deepEqual(layers.resolveLayerNames(1, 'layer_12', actionLayers, 1), [alice]);
    assert.deepEqual(layers.resolveLayerNames(1, 'layer_12', actionLayers, 3), [bob]);
    assert.deepEqual(layers.resolveLayerNames(1, 'layer_12', actionLayers, 4), []);
    assert.deepEqual(layers.resolveLayerNames(null, alice, actionLayers), [alice]);
});

test('falls back to the shared layer for every recipient of an old request', () => {
    const layers = controller([]);
    const legacy = [{name: 'layer_12'}];
    assert.deepEqual(layers.resolveLayerNames(1, 'layer_12', legacy, 1), ['layer_12']);
    assert.deepEqual(layers.resolveLayerNames(1, 'layer_12', legacy, 2), ['layer_12']);
});

test('step visibility includes every action through the selected step and solo includes only that step', async () => {
    const groups = new Map([
        ['earlier', {name: 'layer_5'}], ['alice', {name: alice}], ['bob', {name: bob}],
        ['later', {name: 'layer_20'}]
    ]);
    const visibility = new Map();
    groups.setVisibility = (id, visible) => visibility.set(id, visible);
    const layers = new PdfLayerController({pdfDoc: {getOptionalContentConfig: async () => groups}});
    layers.updateLayerButtonsState = () => {};
    await layers.showLayerByStep(2, false, 'layer_12');
    assert.deepEqual([...visibility.values()], [true, true, true, false]);
    await layers.showLayerByStep(2, true, 'layer_12');
    assert.deepEqual([...visibility.values()], [false, true, true, false]);
});
