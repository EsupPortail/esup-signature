import {disposeTooltips} from "./Tooltips.js?version=@resource.version@";
import htmx from '/vendor/htmx.org/dist/htmx.esm.js?version=@resource.version@';

Object.assign(htmx.config, {
    includeIndicatorCSS: false,
    history: false,
    mode: 'same-origin',
    noSwap: [204, 304, '4xx', '5xx'],
    defaultSettleDelay: 0
});

document.addEventListener('htmx:config:request', event => {
    const {request} = event.detail.ctx;
    request.headers.Accept = 'text/html';
    request.headers['X-Requested-With'] = 'XMLHttpRequest';
    // hx:post supplies CSRF through the Spring dialect; also cover client-created controls.
    const header = document.querySelector('meta[name="_csrf_header"]')?.content;
    const token = document.querySelector('meta[name="_csrf"]')?.content;
    if (header && token && !request.headers[header]) request.headers[header] = token;
});

document.addEventListener('htmx:before:response', event => {
    const ctx = event.detail.ctx;
    const response = ctx.response.raw;
    if (response.redirected) {
        ctx.error = new Error(globalThis.esupMessage?.('htmx.error.redirect') ?? 'htmx.error.redirect');
        event.preventDefault();
        window.location.assign(response.url);
    } else if (response.ok && response.status !== 204 && !response.headers.get('Content-Type')?.includes('text/html')) {
        ctx.error = new Error(globalThis.esupMessage?.('htmx.error.invalidResponse') ?? 'htmx.error.invalidResponse');
        event.preventDefault();
    }
});

document.addEventListener('htmx:error', event => {
    if (event.detail.ctx) event.detail.ctx.error = event.detail.error;
});

document.addEventListener('htmx:before:swap', event => {
    for (const task of event.detail.tasks) {
        const {fragment, target, swapSpec} = task;
        // All fragment behaviour is supplied by external modules, including on HTMX 4.
        fragment?.querySelectorAll('script').forEach(script => script.remove());
        if (!['innerHTML', 'outerHTML', 'delete'].includes(swapSpec.style) || !target) continue;
        disposeTooltips(target, swapSpec.style !== 'innerHTML');
        const removedElements = Array.from(target.querySelectorAll('select, input, .es-esup-filepond'));
        if (swapSpec.style !== 'innerHTML') removedElements.push(target);
        for (const element of removedElements) {
            if (element.tagName === 'SELECT') (element.slimSelect ?? element.slim)?.destroy();
            const filesInput = element.filesInputFilePond;
            if (filesInput != null) {
                filesInput.destroy();
                // FilePond restores its native input; the pending swap must follow it.
                if (element === target) task.target = filesInput.input;
            }
        }
    }
});

export {htmx};
