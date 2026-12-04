const overlayScrollbars = window.OverlayScrollbarsGlobal?.OverlayScrollbars;
const scrollbars = {theme: 'es-scrollbar'};
const scrollableValues = new Set(['auto', 'scroll']);
const excludedElements = 'select, textarea, iframe, canvas, .os-scrollbar, .os-size-observer, .os-trinsic-observer';

function useNativeOverlayGutter() {
    const probe = document.createElement('div');
    probe.style.cssText = 'position:absolute;visibility:hidden;width:100px;height:1px;overflow:scroll';
    document.body.append(probe);
    document.documentElement.classList.toggle('es-overlay-scrollbars', probe.clientWidth === probe.offsetWidth);
    probe.remove();
}

function initializeScrollbars() {
    const {body, documentElement} = document;
    const rootScrollbar = overlayScrollbars({target: body, elements: {viewport: body}}, {scrollbars});
    if (!overlayScrollbars.valid(rootScrollbar)) {
        useNativeOverlayGutter();
        return;
    }

    documentElement.classList.add('es-overlay-scrollbars');
    const updatePageOverflow = () => {
        const {overflowX, overflowY} = getComputedStyle(body);
        const overflow = {x: 'scroll', y: 'scroll'};
        if (overflowX === 'hidden' || overflowX === 'clip' || body.classList.contains('modal-open')) {
            overflow.x = 'hidden';
        }
        if (overflowY === 'hidden' || overflowY === 'clip' || body.classList.contains('modal-open')) {
            overflow.y = 'hidden';
        }
        rootScrollbar.options({overflow});
    };
    updatePageOverflow();
    new MutationObserver(updatePageOverflow).observe(body, {attributes: true, attributeFilter: ['class', 'style']});

    const internalScrollbars = new Map();
    const pending = new Set();
    let frame = 0;

    function initializeViewport(viewport) {
        if (!(viewport instanceof HTMLElement) || viewport === body || overlayScrollbars(viewport)
            || viewport.closest(excludedElements)) {
            return;
        }
        const style = getComputedStyle(viewport);
        const horizontal = scrollableValues.has(style.overflowX);
        const vertical = scrollableValues.has(style.overflowY);
        if (!horizontal && !vertical) {
            return;
        }

        const overflow = {x: 'hidden', y: 'hidden'};
        if (horizontal) {
            overflow.x = 'scroll';
        }
        if (vertical) {
            overflow.y = 'scroll';
        }
        const instance = overlayScrollbars({target: viewport, elements: {viewport}}, {overflow, scrollbars});
        if (overlayScrollbars.valid(instance)) {
            internalScrollbars.set(viewport, instance);
        }
    }

    function flush() {
        frame = 0;
        for (const [viewport, instance] of internalScrollbars) {
            if (!viewport.isConnected) {
                instance.destroy();
                internalScrollbars.delete(viewport);
            }
        }
        for (const region of pending) {
            if (region.isConnected) {
                initializeViewport(region);
                region.querySelectorAll('*').forEach(initializeViewport);
            }
        }
        pending.clear();
    }

    function schedule() {
        if (!frame) {
            frame = requestAnimationFrame(flush);
        }
    }

    pending.add(body);
    flush();
    new MutationObserver(records => {
        for (const record of records) {
            if (record.target instanceof HTMLElement && !record.target.closest(excludedElements)) {
                if (record.type === 'attributes') {
                    if (!overlayScrollbars(record.target)) {
                        pending.add(record.target);
                    }
                } else {
                    for (const node of record.addedNodes) {
                        if (node instanceof HTMLElement && !node.matches(excludedElements)) {
                            pending.add(node);
                        }
                    }
                }
            }
        }
        schedule();
    }).observe(body, {subtree: true, childList: true, attributes: true, attributeFilter: ['class', 'style', 'hidden']});
    window.addEventListener('resize', () => {
        updatePageOverflow();
        pending.add(body);
        schedule();
    });
}

if (overlayScrollbars) {
    initializeScrollbars();
} else {
    useNativeOverlayGutter();
}
