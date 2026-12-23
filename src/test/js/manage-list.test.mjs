import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';

test('management filters combine type, name and tags and can be cleared', () => {
    const control = () => ({value: '', addEventListener(event, callback) { this[event] = callback; }});
    const type = control();
    const name = control();
    const tags = control();
    tags.selectedOptions = [];
    const row = (form, title, labels) => ({
        dataset: {form}, cells: [{}, {textContent: title}, {textContent: labels, querySelectorAll() { return labels.split(' ').map(tagId => ({dataset: {tagId}})); }}],
        classList: {toggle(key, hidden) { this.hidden = hidden; }}
    });
    const rows = [row('true', 'Inscription', 'RH'), row('false', 'Convention', 'RH'), row('true', 'Convention', 'Finance')];
    const elements = {'es-manage-table': {tBodies: [{rows}]}, 'es-manage-type-filter': type,
        'es-manage-name-filter': name, 'es-manage-tags-filter': tags};
    vm.runInNewContext(readFileSync('src/main/resources/static/js/modules/bootstrap/ManageListBootstrap.js', 'utf8'), {
        document: {getElementById: id => elements[id]}
    });
    const visible = () => rows.filter(item => !item.classList.hidden);
    type.value = 'form';
    type.change();
    assert.deepEqual(visible(), [rows[0], rows[2]]);
    name.value = ' convention ';
    name.input();
    assert.deepEqual(visible(), [rows[2]]);
    tags.selectedOptions = [{value: 'RH'}];
    tags.change();
    assert.deepEqual(visible(), []);
    type.value = 'workflow';
    type.change();
    assert.deepEqual(visible(), [rows[1]]);
    tags.selectedOptions = [{value: 'RH'}, {value: 'Finance'}];
    tags.change();
    assert.deepEqual(visible(), []);
    type.value = '';
    name.value = '';
    tags.selectedOptions = [];
    tags.change();
    assert.equal(visible().length, 3);
});

test('management columns sort ascending and descending using the shared sorter', () => {
    const template = readFileSync('src/main/resources/templates/user/manage/list.html', 'utf8');
    const rows = ['Zulu', 'Alpha'].map(text => ({cells: [0, 1, 2].map(() => ({dataset: {}, textContent: text, querySelector() { return null; }}))}));
    const tbody = {rows, appendChild(row) { rows.splice(rows.indexOf(row), 1); rows.push(row); }};
    const buttons = [0, 1, 2].map(index => ({dataset: {tableId: 'es-manage-table', colIndex: String(index)},
        addEventListener(event, callback) { this[event] = callback; },
        closest() { return {setAttribute() {}}; }, querySelector() { return {}; }}));
    assert.match(template, /id="es-manage-sort-name" data-default-sort="asc"/);
    buttons[1].dataset.defaultSort = 'asc';
    const table = {tBodies: [tbody], querySelectorAll() { return buttons; }};
    vm.runInNewContext(readFileSync('src/main/resources/static/js/modules/bootstrap/AdminListBootstrap.js', 'utf8'), {
        Intl, document: {documentElement: {lang: 'fr'}, getElementById() { return table; },
            querySelectorAll(selector) { if (selector === '.js-sort-column') { return buttons; } return []; }}
    });
    assert.equal(rows[0].cells[1].textContent, 'Alpha');
    assert.equal(buttons[1].dataset.direction, 'asc');
    buttons[1].click();
    assert.equal(rows[0].cells[1].textContent, 'Zulu');
    for (const [index, key] of ['type', 'name', 'tags'].entries()) {
        assert.match(template, new RegExp(`id="es-manage-sort-${key}"[^>]+data-col-index="${index}"`));
        buttons[index].click();
        assert.equal(rows[0].cells[index].textContent, 'Alpha');
        buttons[index].click();
        assert.equal(rows[0].cells[index].textContent, 'Zulu');
    }
});


test('management filters sit in their column headers and tags use the shared dropdown', () => {
    const template = readFileSync('src/main/resources/templates/user/manage/list.html', 'utf8');
    assert.doesNotMatch(template, /id="es-manage-filters"/);
    for (const key of ['type', 'name', 'tags']) {
        assert.match(template, new RegExp(`<th[^>]*>[^]*?id="es-manage-sort-${key}"[^]*?id="es-manage-${key}-filter"[^]*?</th>`));
    }
    assert.match(template, /id="es-manage-tags-filter" class="es-slim-select-tags" multiple/);
});
