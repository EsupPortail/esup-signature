import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/HomeUi.js', import.meta.url), 'utf8');

test('home pagination groups details, filters, clamps and adapts to available panel height', () => {
    function element(dataset = {}) {
        const classes = new Set();
        return {dataset, classList: {toggle(name, enabled) {
            if (enabled) classes.add(name);
            else classes.delete(name);
        }, contains: name => classes.has(name)}};
    }
    const rows = [];
    for (let index = 0; index < 12; index += 1) {
        for (const kind of ['primary', 'secondary']) {
            rows.push(element({documentRow: kind, status: 'to-sign', documentName: `Document ${index}`}));
        }
    }
    const elements = new Map();
    for (const id of ['pagination', 'previous', 'next', 'page', 'empty-state', 'table-wrapper']) {
        elements.set(`es-id-documents-${id}`, element());
    }
    elements.set('es-id-search-filter', {value: ''});
    elements.set('es-id-to-sign-list', {querySelectorAll: () => rows});
    const context = vm.createContext({document: {getElementById: id => elements.get(id)}, esupMessage: key => key});
    const classSource = source.slice(source.indexOf('export class HomeUi'), source.indexOf("\ndocument.addEventListener('htmx:config"));
    vm.runInContext(classSource.replace('export class', 'class') + '\nglobalThis.home = Object.create(HomeUi.prototype);', context);
    const home = context.home;
    home.activeDocumentFilter = 'to-sign';
    home.applyDocumentFilters();
    assert.equal(rows.filter(row => !row.classList.contains('d-none')).length, 10);
    assert.equal(elements.get('es-id-documents-previous').disabled, true);
    home.documentPage = 3;
    home.applyDocumentFilters();
    assert.equal(rows.filter(row => !row.classList.contains('d-none')).length, 4);
    assert.equal(elements.get('es-id-documents-page').textContent, '3 / 3');
    assert.equal(elements.get('es-id-documents-next').disabled, true);
    rows.splice(12);
    home.applyDocumentFilters();
    assert.equal(home.documentPage, 2);
    elements.get('es-id-search-filter').value = 'Document 0';
    home.applyDocumentFilters();
    assert.equal(home.documentPage, 1);
    assert.equal(rows.filter(row => !row.classList.contains('d-none')).length, 2);
    assert.equal(elements.get('es-id-documents-pagination').classList.contains('d-none'), true);
    home.activeDocumentFilter = 'sent';
    home.applyDocumentFilters();
    assert.equal(rows.filter(row => !row.classList.contains('d-none')).length, 0);
    assert.equal(elements.get('es-id-documents-empty-state').classList.contains('d-none'), false);

    // A real panel replaces the five-item fallback used by fragments without layout.
    let panelBottom = 420;
    elements.set('es-id-to-sign-div', {style: {}, getBoundingClientRect: () => ({top: 100, bottom: panelBottom})});
    elements.set('es-id-documents-table-body', {
        previousElementSibling: {getBoundingClientRect: () => ({bottom: 200})}
    });
    context.window = {innerHeight: 900, scrollY: 0, getComputedStyle: () => ({paddingBottom: '16px', borderBottomWidth: '1px'})};
    rows.forEach(row => { row.getBoundingClientRect = () => ({height: 40}); });
    home.activeDocumentFilter = 'all';
    elements.get('es-id-search-filter').value = '';
    home.applyDocumentFilters();
    assert.equal(rows.filter(row => !row.classList.contains('d-none')).length, 10);
    assert.equal(elements.get('es-id-documents-page').textContent, '1 / 2');
    panelBottom = 500;
    home.applyDocumentFilters();
    assert.equal(rows.filter(row => !row.classList.contains('d-none')).length, 12);
    assert.equal(elements.get('es-id-documents-page').textContent, '1 / 1');
    panelBottom = 230;
    home.applyDocumentFilters();
    assert.equal(rows.filter(row => !row.classList.contains('d-none')).length, 2);
    assert.equal(elements.get('es-id-documents-page').textContent, '1 / 6');

    // Panel capacity must remain independent of the viewport and footer height.
    panelBottom = 722.875;
    context.window.innerHeight = 454;
    elements.set('es-id-footer', {
        firstElementChild: {getBoundingClientRect: () => ({height: 294.4})}
    });
    home.applyDocumentFilters();
    assert.equal(rows.filter(row => !row.classList.contains('d-none')).length, 12);
    context.window.innerHeight = 900;
    elements.delete('es-id-footer');
    home.applyDocumentFilters();
    assert.equal(rows.filter(row => !row.classList.contains('d-none')).length, 12);

    // One tall document must not reduce the capacity of every other page.
    panelBottom = 420;
    rows[0].getBoundingClientRect = () => ({height: 160});
    home.documentPage = 2;
    home.applyDocumentFilters();
    assert.equal(rows.filter(row => !row.classList.contains('d-none')).length, 8);

    // A sent dossier already present in to-sign is shown once in All.
    rows[0].dataset.esSignBookId = '42';
    rows[2].dataset.esSignBookId = '42';
    rows[2].dataset.status = 'sent';
    elements.set('es-id-home-badge-all', {});
    home.documentPage = 1;
    home.applyDocumentFilters();
    assert.equal(elements.get('es-id-home-badge-all').textContent, '5');
    assert.equal(rows[0].classList.contains('d-none'), false);
    assert.equal(rows[2].classList.contains('d-none'), true);
    assert.equal(rows[3].classList.contains('d-none'), true);
    home.activeDocumentFilter = 'sent';
    home.applyDocumentFilters();
    assert.equal(rows[2].classList.contains('d-none'), false);
    assert.equal(rows[3].classList.contains('d-none'), false);

});
