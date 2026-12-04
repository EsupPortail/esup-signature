import assert from 'node:assert/strict';
import test from 'node:test';

import {readFileSync} from 'node:fs';
import vm from 'node:vm';
import {setStyles} from '../../main/resources/static/js/modules/utils/DomGeometry.js';
import {nativeElement} from './helpers/native-element.mjs';
import {SignPlacementController} from './helpers/signature-modules.mjs';
import {EventFactory} from '../../main/resources/static/js/modules/utils/EventFactory.js';
import {SignSpaceManager} from '../../main/resources/static/js/modules/ui/signrequests/SignSpaceManager.js';

import {SignWorkspaceController} from './helpers/signature-modules.mjs';

for (const currentSignType of ['hiddenVisa', 'visa', 'signature']) {
    test(`initializes and refreshes sign spots during ${currentSignType}`, () => {
        const calls = [];
        const workspace = Object.assign(Object.create(SignWorkspaceController.prototype), {
            currentSignType,
            first: true,
            status: 'pending',
            pdfViewer: {pageNum: 1, pdfDiv: nativeElement()},
            commentManager: {refresh() {}},
            initFormAction() {},
            initSignFields: () => calls.push('init'),
            refreshSignFields: () => calls.push('refresh')
        });

        workspace.refreshAfterPageChange();
        assert.equal(workspace.first, false);
        workspace.refreshAfterPageChange();
        assert.deepEqual(calls, ['init', 'refresh']);
    });
}

test('a manager can display next-step spots without a current signature placement', () => {
    const spot = {id: 12, stepNumber: 2};
    const manager = new SignSpaceManager(null, {
        isManager: () => true,
        isSignable: () => false,
        getStatus: () => 'pending',
        getCurrentStepNumber: () => 1,
        getCurrentSignRequestParamses: () => [],
        getSpots: () => [spot]
    });

    assert.deepEqual(manager.getSignSpotDisplays(), [
        {signParams: spot, displayMode: SignSpaceManager.DISPLAY_MODE_EDITABLE}
    ]);
});

for (const isManager of [false, true]) {
    for (const status of ['draft', 'pending', 'completed', 'exported', 'refused', 'expired', 'deleted', 'uploading', null, undefined]) {
        test(`sign spots require draft or pending status (${status}, manager=${isManager})`, () => {
            const spot = {id: 12, stepNumber: 2};
            const manager = new SignSpaceManager(null, {
                isManager: () => isManager,
                isSignable: () => true,
                getStatus: () => status,
                getCurrentSignRequestParamses: () => [spot],
                getSpots: () => [spot]
            });

            assert.equal(manager.canDisplaySignSpots(), status === 'draft' || status === 'pending');
            if (status !== 'draft' && status !== 'pending') {
                assert.deepEqual(manager.getSignSpotDisplays(), []);
            }
        });
    }

    test(`past-step spots are hidden, current and future spots remain visible (manager=${isManager})`, () => {
        const manager = new SignSpaceManager(null, {
            isManager: () => isManager,
            getCurrentStepNumber: () => 2,
            findSpotIdForSignParams: params => params.id
        });

        assert.equal(manager.shouldHideSpotSignSpace({id: 11, stepNumber: '1'}), true);
        assert.equal(manager.shouldHideSpotSignSpace({id: 12, stepNumber: '2'}), false);
        assert.equal(manager.shouldHideSpotSignSpace({id: 13, stepNumber: '3'}), false);
    });
}

for (const [isSignable, spotId, expectedId, clearsSlot] of [
    [true, 12, 'es-id-sign-space_2', true],
    [false, 12, 'es-id-sign-space_spot_12', false],
    [false, null, 'es-id-sign-space_readonly_2', false]
]) {
    test(`leaving ${expectedId} only clears the matching usable slot`, () => {
        const slots = [{ready: true}, {ready: true}, {ready: true}];
        const placement = {currentSignRequestParamses: slots, signRequestParamses: new Map()};
        const manager = new SignSpaceManager(null, {
            findSpotIdForSignParams: () => spotId
        });
        const id = manager.getSignSpaceId({}, 2, isSignable);
        assert.equal(id, expectedId);
        const slot = nativeElement({id});
        slot.dataset.locked = 'es-id-cross_7';
        slot.classList.add('es-sign-field-dropped');
        const paramsSource = readFileSync(new URL('../../main/resources/static/js/prototypes/SignRequestParams.js', import.meta.url), 'utf8');
        const start = paramsSource.indexOf('    #resetSignSpace(');
        const end = paramsSource.indexOf('\n    #deleteSign()', start);
        const DetachedPlacement = vm.runInNewContext('(class extends EventFactory {' + paramsSource.slice(start, end) + '})', {EventFactory, setStyles, cloneTemplate: id => {
            assert.equal(id, 'es-id-sign-space-own-template');
            return nativeElement();
        }});
        const signature = Object.assign(new DetachedPlacement(), {
            signSpace: slot, cross: nativeElement(), ready: true, dropped: true,
            refreshVisualState() {}
        });
        const controller = Object.assign(new EventFactory(), {
            currentSignRequestParamses: slots,
            scheduleDraftSave() {}, syncAddSignButtonState() {},
            refreshSteps() {}
        });
        SignPlacementController.prototype.bindSignRequestParamsEvents.call(controller, signature, 7, 0, false);
        signature.detachFromCurrentSignSpace();
        assert.deepEqual(slots.map(value => value.ready), [true, true, !clearsSlot]);
        assert.equal(signature.ready, false);
        assert.equal(signature.dropped, false);
        assert.equal(signature.signSpace, null);
        assert.equal(slot.dataset.locked, undefined);
        assert.equal(slot.classList.contains('es-sign-field-dropped'), false);
        assert.equal(slot.style.pointerEvents, 'auto');
    });
}
