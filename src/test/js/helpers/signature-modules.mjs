import {register} from 'node:module';

register('./htmx-boundary-loader.mjs', import.meta.url);

const previousWindow = globalThis.window;
globalThis.window = {requestAnimationFrame: callback => callback()};
let modules;
try {
    modules = await Promise.all([
        import('../../../main/resources/static/js/modules/ui/signrequests/SignPlacementController.js'),
        import('../../../main/resources/static/js/modules/ui/signrequests/SignWorkspaceController.js'),
        import('../../../main/resources/static/js/prototypes/SignRequestParams.js')
    ]);
} finally {
    if (previousWindow === undefined) delete globalThis.window;
    else globalThis.window = previousWindow;
}
export const {SignPlacementController} = modules[0];
export const {SignWorkspaceController} = modules[1];
export const {SignRequestParams} = modules[2];
