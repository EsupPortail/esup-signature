import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import {layoutTextAnnotation, textAnnotationDisplay, reconcileTextAnnotationInput} from '../../main/resources/static/js/modules/ui/signrequests/TextAnnotationLayout.js';

const fixtures = JSON.parse(readFileSync(new URL('../resources/pdf/text-annotation-layout.json', import.meta.url)));
for (const fixture of fixtures) {
    test(fixture.name, () => {
        const layout = layoutTextAnnotation(fixture.text, fixture.fontSize, fixture.width);
        assert.deepEqual(layout.lines, fixture.lines);
        assert.equal(layout.height, Math.ceil(fixture.lines.length * fixture.fontSize * 1.2 + 2));
        const display = textAnnotationDisplay(layout);
        assert.equal(display.offsets.length, display.value.length + 1);
        assert.deepEqual(reconcileTextAnnotationInput(layout.text, display, display.value, 0, 0),
            {text: layout.text, selectionStart: 0, selectionEnd: 0});
    });
}

test('narrowing and widening preserve the original manual breaks', () => {
    const text = 'alpha beta gamma\nNext';
    const narrow = layoutTextAnnotation(text, 16, 85);
    assert.ok(narrow.lines.length > 2);
    assert.deepEqual(layoutTextAnnotation(narrow.text, 16, 200).lines, ['alpha beta gamma', 'Next']);
});

test('editing across an automatic break changes only the source characters', () => {
    const layout = layoutTextAnnotation('WWWW', 16, 33);
    const previous = textAnnotationDisplay(layout);
    assert.equal(previous.value, 'WW\nWW');
    assert.deepEqual(reconcileTextAnnotationInput(layout.text, previous, 'WW\nXWW', 4, 4),
        {text: 'WWXWW', selectionStart: 3, selectionEnd: 3});
    assert.deepEqual(reconcileTextAnnotationInput(layout.text, previous, 'WQW', 2, 2),
        {text: 'WQW', selectionStart: 2, selectionEnd: 2});
});

test('manual return at an automatic break is retained in the source', () => {
    const layout = layoutTextAnnotation('WWWW', 16, 33);
    const display = textAnnotationDisplay(layout);
    assert.equal(reconcileTextAnnotationInput(layout.text, display, 'WW\n\nWW', 4, 4).text, 'WW\nWW');
});

test('wrapping keeps every source character across widths and font sizes', () => {
    for (const fixture of fixtures) {
        for (const width of [40, 85, 160, 240]) {
            for (const fontSize of [10, 16, 24]) {
                const layout = layoutTextAnnotation(fixture.text, fontSize, width);
                assert.equal(layout.lines.join(''), layout.text.replaceAll('\n', ''));
                assert.equal(textAnnotationDisplay(layout).offsets.at(-1), layout.text.length);
            }
        }
    }
});

test('unsupported glyphs and widths smaller than a glyph are refused', () => {
    assert.throws(() => layoutTextAnnotation('😀', 16, 160), RangeError);
    assert.throws(() => layoutTextAnnotation('W', 16, 3), RangeError);
});
