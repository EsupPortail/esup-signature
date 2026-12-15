import assert from 'node:assert/strict';
import test from 'node:test';
import {getSignStepLabel} from '../../main/resources/static/js/modules/ui/signrequests/SignStepLabel.js';

for (const [label, expected] of [['Pour l’étape 2 : Validation direction', 'Pour l’étape 2 : Validation direction'], ['  ', 'Pour l’étape 2'], [null, 'Pour l’étape 2'], ['Avis <externe>', 'Avis <externe>']]) {
    test(`resolves step label ${JSON.stringify(label)} without changing its number`, () => {
        const previousDocument = globalThis.document;
        globalThis.document = {getElementById(id) {
            assert.equal(id, 'es-sign-step-labels');
            return {querySelector(selector) {
                assert.equal(selector, '[data-es-step-number="2"]');
                return {textContent: label};
            }};
        }};
        try {
            assert.equal(getSignStepLabel('2', 'Pour l’étape {0}'), expected);
        } finally {
            globalThis.document = previousDocument;
        }
    });
}

test('pages without step labels use the translated numbered fallback', () => {
    const previousDocument = globalThis.document;
    globalThis.document = {getElementById: () => null};
    try {
        assert.equal(getSignStepLabel(3, 'Step {0}'), 'Step 3');
        assert.equal(getSignStepLabel(null, 'Step {0}'), '');
    } finally {
        globalThis.document = previousDocument;
    }
});
