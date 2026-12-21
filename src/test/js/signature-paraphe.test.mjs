import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import test from 'node:test';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/modules/signrequests/SignRequestSignImage.js', import.meta.url), 'utf8');
const start = source.indexOf('function buildSignatureThumbnails(');
const end = source.indexOf('function renderModalSignatures(', start);

function render(firstname, name, selected = null) {
    const thumbnails = [];
    const selections = [];
    function element() {
        const classes = new Set();
        return {dataset: {}, children: [], events: {}, classes,
            classList: {add: value => classes.add(value), remove: value => classes.delete(value),
                toggle(value, enabled) { if (enabled) classes.add(value); else classes.delete(value); }},
            append(child) {this.children.push(child);},
            get lastElementChild() {return this.children.at(-1);},
            get firstElementChild() {return this.children[0];},
            addEventListener(event, callback) {this.events[event] = callback;},
            setAttribute() {}, remove() {this.removed = true;}};
    }
    const items = element();
    const carousel = element();
    carousel.querySelectorAll = () => [];
    carousel.querySelector = () => items;
    const context = {
        currentUserSignatureState: {firstname, name, signImages: []},
        selectedExistingSignImageNumber: selected,
        selectExistingSignature: value => selections.push(value),
        modalSignaturesContainer: {dataset: {}},
        document: {createElement: element},
        cloneTemplate(id) {
            if (id === 'es-id-signature-carousel-template') return {querySelector: () => carousel};
            const image = element();
            const label = element();
            const choice = element();
            label.parentElement = choice;
            const input = element();
            const button = element();
            const nodes = {'img': image, 'label': label, '.sign-with-image-btn': label, 'input': input, '.delete-sign-btn': button};
            const thumbnail = {querySelector: selector => nodes[selector], image, input, choice};
            thumbnails.push(thumbnail);
            return thumbnail;
        }
    };
    vm.runInNewContext(source.slice(start, end) + '\nbuildSignatureThumbnails([42], 0);', context);
    return {thumbnails, selections};
}

for (const [firstname, name] of [[null, null], ['', 'Dupont'], ['Alice', ''], ['  ', 'Dupont'], ['Alice', '  ']]) {
    test(`omits initials for incomplete identity ${JSON.stringify([firstname, name])}`, () => {
        const {thumbnails, selections} = render(firstname, name, 999997);
        assert.deepEqual(thumbnails.map(item => item.input.value), [999998, 0]);
        assert.deepEqual(selections, [null]);
    });
}
test('shows initials only after successful image loading', () => {
    const {thumbnails} = render('Alice', 'Dupont');
    const initials = thumbnails.find(item => item.input.value === 999997);
    assert.ok(initials.choice.classes.has('d-none'));
    initials.image.events.load();
    assert.equal(initials.choice.classes.has('d-none'), false);
});
test('removes failed initials and clears their selection', () => {
    const {thumbnails, selections} = render('Alice', 'Dupont', 999997);
    const initials = thumbnails.find(item => item.input.value === 999997);
    initials.image.events.error();
    assert.equal(initials.choice.removed, true);
    assert.deepEqual(selections, [null]);
});
