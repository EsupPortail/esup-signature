import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/signbooks/ListSignBooksUi.js', import.meta.url), 'utf8');
const classSource = source.slice(source.indexOf('export class ListSignBooksUi'), source.indexOf("\ndocument.addEventListener('htmx:config"));

test('initial infinite loading starts even before HTMX processes the page', () => {
    const button = {};
    const processed = new WeakSet();
    let requests = 0;
    const context = vm.createContext({
        document: {getElementById: () => button},
        htmx: {
            process(element) { processed.add(element); },
            trigger(element, event) {
                assert.equal(event, 'es-next-page');
                assert.equal(element.esListSignBooksUi, context.list);
                if (processed.has(element)) requests++;
            }
        }
    });
    vm.runInContext(classSource.replace('export class', 'class')
        + '\nglobalThis.list = Object.create(ListSignBooksUi.prototype);', context);
    context.list.detectEndDiv();
    assert.equal(requests, 1);
    context.list.isLoadingPage = true;
    context.list.addToPage();
    assert.equal(requests, 1);
});
