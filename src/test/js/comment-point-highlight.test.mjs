import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';
import {nativeElement} from './helpers/native-element.mjs';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/signrequests/CommentManager.js', import.meta.url), 'utf8');

test('annotation highlights its current comment on hover and keyboard focus and preserves click navigation', () => {
    const comments = new Map([['1', nativeElement()], ['2', nativeElement()]]);
    const message = nativeElement({dataset: {commentId: '1', pageNumber: '1', posX: '10', posY: '20'},
        querySelector: () => ({textContent: 'Annotation'})});
    const panel = nativeElement({querySelectorAll: () => [message]});
    const pdf = nativeElement();
    const elements = new Map([['es-id-message-panel', panel], ['es-id-pdf', pdf]]);
    let hovered = false;
    let focused = false;
    let opened;
    const document = {
        getElementById(id) {
            if (id.startsWith('es-message-comment-')) return comments.get(id.slice('es-message-comment-'.length));
            return elements.get(id);
        },
        createElement: () => nativeElement({matches: () => hovered || focused}),
        dispatchEvent: event => { opened = event.detail.id; }
    };
    const CommentManager = vm.runInNewContext(source.replace(/^import .*;$/gm, '').replace('export class', 'class') + '\nCommentManager', {
        document, bringDocumentOverlayToFront() {}, CustomEvent: class { constructor(type, options) { this.detail = options.detail; } }
    });
    const manager = new CommentManager({}, {getPdfViewer: () => ({scale: 1})});
    manager.getPageOffsets = () => ({top: 0, left: 0});
    manager.refresh();
    const point = pdf.children[0];
    hovered = true;
    point.dispatchEvent(new Event('mouseenter'));
    assert.equal(comments.get('1').classList.contains('bg-success-subtle'), true);
    assert.equal(comments.get('2').classList.contains('bg-success-subtle'), false);
    focused = true;
    point.dispatchEvent(new Event('focus'));
    hovered = false;
    point.dispatchEvent(new Event('mouseleave'));
    assert.equal(comments.get('1').classList.contains('bg-success-subtle'), true);
    focused = false;
    point.dispatchEvent(new Event('blur'));
    assert.equal(comments.get('1').classList.contains('bg-success-subtle'), false);
    comments.set('1', nativeElement());
    hovered = true;
    point.dispatchEvent(new Event('mouseenter'));
    assert.equal(comments.get('1').classList.contains('bg-success-subtle'), true);
    point.dispatchEvent(new Event('click'));
    assert.equal(opened, '1');
});
