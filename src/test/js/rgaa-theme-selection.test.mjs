import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/RgaaUi.js', import.meta.url), 'utf8')
    .replace(/^import .*;\s*/m, '').replace('export function ', 'function ');

function fixture() {
    let writes = 0;
    let submissions = 0;
    function text(initial, property = 'textContent') {
        let value = initial;
        return Object.defineProperty({}, property, {
            get: () => value,
            set: next => { value = next; writes++; }
        });
    }
    const option = Object.assign(text('Title'), {
        value: '8.5', dataset: {label: 'Title', status: 'pending'}
    });
    const criteria = [option];
    const whole = Object.assign(text('All'), {dataset: {label: 'All'}});
    const group = Object.assign(text('Theme', 'label'), {
        dataset: {label: 'Theme'},
        querySelectorAll: () => criteria, querySelector: () => whole
    });
    const badge = {dataset: {rgaaStatus: 'pending'}};
    const listeners = {change: [], blur: []};
    const themes = {
        value: '8', dataset: {pending: '🟠 ', nonconform: '🔴 ', conform: '🟢 '},
        form: {requestSubmit: () => { submissions++; }},
        addEventListener: (name, callback) => listeners[name].push(callback),
        querySelectorAll: selector => {
            if (selector === 'optgroup') return [group];
            return criteria;
        }
    };
    const modeListeners = [];
    const mode = {form: themes.form, addEventListener: (name, callback) => modeListeners.push(callback)};
    const document = {
        activeElement: null,
        addEventListener() {},
        getElementById: id => {
            if (id === 'es-rgaa-theme') return themes;
            if (id === 'es-rgaa-audit-only') return mode;
            if (id === 'es-rgaa-criterion-status-8-5') return badge;
            return null;
        },
        querySelector: () => null, querySelectorAll: () => []
    };
    let creations = 0;
    const createSlimSelect = ({select, settings, events}) => {
        creations++;
        select.slim = {settings: {...settings, isOpen: false}, events,
            render: {content: {main: {style: {setProperty() {}}}}, main: {main: {style: {}}}}};
        return select.slim;
    };
    const context = vm.createContext({document, createSlimSelect});
    vm.runInContext(source, context);
    const init = () => context.initRgaaPages();
    return {document, themes, badge, option, group, whole, criteria, listeners, init, modeListeners,
        creations: () => creations, writes: () => writes, submissions: () => submissions};
}

test('background refreshes do not rewrite unchanged native options or duplicate listeners', () => {
    const page = fixture();
    page.init();
    const writes = page.writes();
    for (let index = 0; index < 10; index++) page.init();
    assert.equal(page.writes(), writes);
    assert.equal(page.listeners.change.length, 1);
    assert.equal(page.listeners.blur.length, 1);
});

test('badge updates wait until the user leaves the theme selector', () => {
    const page = fixture();
    page.init();
    page.document.activeElement = page.themes;
    page.badge.dataset.rgaaStatus = 'nonconform';
    const writes = page.writes();
    page.init();
    assert.equal(page.writes(), writes);
    assert.equal(page.option.textContent, '🟠 Title');
    page.document.activeElement = null;
    page.listeners.blur[0]();
    assert.equal(page.option.textContent, '🔴 Title');
    assert.equal(page.group.label, '🔴 Theme');
    assert.equal(page.submissions(), 0);
});

test('only a different selected value submits the filter, once', () => {
    const page = fixture();
    page.init();
    page.listeners.change[0]();
    assert.equal(page.submissions(), 0);
    page.themes.value = '8.5';
    page.listeners.change[0]();
    page.init();
    page.listeners.change[0]();
    assert.equal(page.submissions(), 1);
    page.themes.value = '8';
    page.listeners.change[0]();
    assert.equal(page.submissions(), 2);
});


test('SlimSelect stays stable while open and uses viewport positioning', () => {
    const page = fixture();
    page.init();
    assert.equal(page.creations(), 1);
    assert.equal(page.themes.slim.settings.contentPosition, 'fixed');
    assert.equal(page.themes.slim.settings.openPosition, 'auto');
    page.themes.slim.settings.isOpen = true;
    page.badge.dataset.rgaaStatus = 'nonconform';
    const writes = page.writes();
    for (let index = 0; index < 10; index++) page.init();
    assert.equal(page.writes(), writes);
    assert.equal(page.creations(), 1);
    assert.equal(page.submissions(), 0);
    page.themes.slim.settings.isOpen = false;
    page.themes.slim.events.afterClose();
    assert.equal(page.option.textContent, '🔴 Title');
});


test('audit-only switch submits once even after repeated initialization', () => {
    const page = fixture();
    page.init();
    page.init();
    assert.equal(page.modeListeners.length, 1);
    page.modeListeners[0]();
    assert.equal(page.submissions(), 1);
});

test('conform criteria and themes use green markers and keep inapplicable criteria neutral', () => {
    const page = fixture();
    page.badge.dataset.rgaaStatus = 'conform';
    page.criteria.push({value: '8.6', dataset: {label: 'Other', status: 'inapplicable'}, textContent: 'Other'});
    page.init();
    assert.equal(page.option.textContent, '🟢 Title');
    assert.equal(page.group.label, '🟢 Theme');
    assert.equal(page.whole.textContent, '🟢 All');
    assert.equal(page.criteria[1].textContent, 'Other');
    page.badge.dataset.rgaaStatus = 'inapplicable';
    page.init();
    assert.equal(page.group.label, 'Theme');
    assert.equal(page.whole.textContent, 'All');
});

test('one nonconform criterion makes the theme red even with conform and pending criteria', () => {
    const page = fixture();
    page.badge.dataset.rgaaStatus = 'conform';
    const other = {value: '8.6', dataset: {label: 'Other', status: 'pending'}, textContent: 'Other'};
    page.criteria.push(other);
    page.init();
    assert.equal(page.group.label, '🟠 Theme');
    assert.equal(page.whole.textContent, '🟠 All');
    page.criteria.push({value: '8.7', dataset: {label: 'Failure', status: 'nonconform'}, textContent: 'Failure'});
    page.init();
    assert.equal(page.group.label, '🔴 Theme');
    assert.equal(page.whole.textContent, '🔴 All');
    assert.equal(page.option.textContent, '🟢 Title');
    assert.equal(other.textContent, '🟠 Other');
});
