import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';
import {SignPlacementController} from './helpers/signature-modules.mjs';
import {nativeElement} from './helpers/native-element.mjs';
import {SignSpaceManager} from '../../main/resources/static/js/modules/ui/signrequests/SignSpaceManager.js';

const source = readFileSync(new URL('../../main/resources/static/js/modules/ui/signrequests/SignWorkspaceController.js', import.meta.url), 'utf8');
const context = vm.createContext({});
vm.runInContext(source.slice(source.indexOf('export class ')).replace('export class ', 'class ')
    + '\nglobalThis.SignWorkspaceController = SignWorkspaceController;', context);
const {SignWorkspaceController} = context;

test('fitting a signature overcomes scale rounding and allows validation', () => {
    const cross = nativeElement({id: 'es-id-cross_0'});
    const slot = nativeElement({id: 'es-id-sign-space_0'});
    for (const [name, value] of Object.entries({
        'data-es-pos-page': 1, 'data-es-pos-x': 10, 'data-es-pos-y': 20,
        'data-es-sign-width': 207, 'data-es-sign-height': 107
    })) slot.setAttribute(name, value);
    const paramsSource = readFileSync(new URL('../../main/resources/static/js/prototypes/SignRequestParams.js', import.meta.url), 'utf8');
    const start = paramsSource.indexOf('    fitToSignSpace(');
    const end = paramsSource.indexOf('\n    resize(ui)', start);
    const FittedPlacement = vm.runInNewContext('(class {' + paramsSource.slice(start, end) + '})');
    const signature = Object.assign(new FittedPlacement(), {
        cross, isSign: true, signImageNumber: 0,
        originalWidth: 1000, originalHeight: 500, extraWidth: 0, extraHeight: 0,
        signWidth: 1000, signHeight: 500, signScale: 1,
        updateScale(scale) { this.currentScale = scale; },
        isInsideCurrentPage: () => true
    });
    const placement = {
        currentSignRequestParamses: [{ready: false}],
        signRequestParamses: new Map([[0, signature]]),
        getActiveSigns: SignPlacementController.prototype.getActiveSigns,
        findUnfilledSignatureSlot: SignPlacementController.prototype.findUnfilledSignatureSlot
    };
    const manager = new SignSpaceManager(null, {
        getSignPlacementController: () => placement,
        getPdfViewer: () => ({scale: 1})
    });
    manager.renderSignSpaceContent = () => {};
    const previousWindow = globalThis.window;
    globalThis.window = {};
    try {
        assert.equal(manager.applySignRequestParamsToSignSpace(slot, signature), true);
        assert.ok(signature.signWidth <= 205);
        assert.ok(signature.signHeight <= 105);
        assert.equal(signature.ready, true);
        assert.equal(placement.currentSignRequestParamses[0].ready, true);
        const workspace = Object.assign(Object.create(SignWorkspaceController.prototype), {
            signPlacementController: placement,
            currentSignRequestParamses: placement.currentSignRequestParamses
        });
        assert.equal(workspace.checkSignsPositions(), null);
        placement.currentSignRequestParamses[0].ready = false;
        assert.equal(workspace.checkSignsPositions(), 0);
    } finally {
        if (previousWindow === undefined) {
            delete globalThis.window;
        } else {
            globalThis.window = previousWindow;
        }
    }
});
