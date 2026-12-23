import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';
import {nativeElement} from './helpers/native-element.mjs';

const source = readFileSync(new URL('../../main/resources/static/js/prototypes/SignRequestParams.js', import.meta.url), 'utf8');
const start = source.indexOf('    #initSpot() {');
const end = source.indexOf('\n    #updateSpotFontSize(', start);
const method = source.slice(start, end).replaceAll('this.#', 'this.').replaceAll('self.#', 'self.').replace('#initSpot', 'initSpot');

for (const hasSaveButton of [true, false]) {
    test(`spot initialization completes with a native save button (present=${hasSaveButton})`, () => {
        const saveButton = nativeElement();
        const abortController = new AbortController();
        let savedEvent = null;
        let refreshed = false;
        let centeredPage = null;
        const initialize = vm.runInNewContext('({' + method + '}).initSpot', {
            console: {log() {}},
            document: {querySelector: selector => {
                if (selector === '#es-id-save-spot-button' && hasSaveButton) return saveButton;
                return null;
            }},
            cloneTemplate: () => ({firstElementChild: {}}),
            setStyles() {}
        });
        const placement = {
            abortController,
            signPageNumber: 3,
            centerOnCurrentViewport() { centeredPage = this.signPageNumber; },
            cross: nativeElement({prepend() {}}),
            tools: {remove() {}},
            createCross() {}, madeCrossDraggable() {}, madeCrossResizable() {},
            createTools() {}, updateSize() {}, toggleMinimalTools() {}, updateSpotFontSize() {},
            refreshPageAttributeFromRect() {
                assert.equal(centeredPage, 3);
                this.signPageNumber = 1;
            }, updatePlacementState() { refreshed = true; },
            saveSpot(event) { savedEvent = event; }
        };

        initialize.call(placement);
        assert.equal(centeredPage, 3);
        assert.equal(refreshed, true);
        const event = new Event('click');
        saveButton.dispatchEvent(event);
        if (hasSaveButton) {
            assert.equal(savedEvent, event);
        } else {
            assert.equal(savedEvent, null);
        }
        savedEvent = null;
        abortController.abort();
        saveButton.dispatchEvent(new Event('click'));
        assert.equal(savedEvent, null);
    });
}
