const tooltipSelector = ".rounded-circle[title], .btn[title], #es-id-new-scroll[title], [data-ui-tooltip='true'][title], [data-bs-toggle='tooltip'][title]";
const tooltips = new Map();
let initialized = false;

function disposeTooltip(element) {
    const tooltip = tooltips.get(element);
    if (!tooltip) {
        return;
    }
    // Bootstrap restores its original title. Preserve any title changed meanwhile.
    const title = element.getAttribute('title');
    tooltips.delete(element);
    tooltip.dispose();
    if (title === null) {
        element.removeAttribute('title');
    } else if (title !== '') {
        element.setAttribute('title', title);
    }
}

export function disposeTooltips(container, includeContainer = true) {
    for (const element of tooltips.keys()) {
        if ((includeContainer && element === container) || (element !== container && container.contains(element))) {
            disposeTooltip(element);
        }
    }
}

export function initTooltips() {
    if (initialized) {
        return;
    }
    initialized = true;

    function open(event) {
        const element = event.target.closest?.(tooltipSelector);
        if (!element || tooltips.has(element) || element.disabled
                || element.dataset.bsToggle === 'dropdown'
                || element.dataset.uiTooltip === 'false' || !element.getAttribute('title')
                || document.documentElement.hasAttribute('data-es-high-contrast')) {
            return;
        }
        if (event.type === 'mouseover' && element.contains(event.relatedTarget)) {
            return;
        }
        const tooltip = new bootstrap.Tooltip(element, {
            trigger: 'manual',
            animation: false,
            container: 'body',
            customClass: 'pe-none',
            html: false
        });
        tooltips.set(element, tooltip);
        // Keep an empty title so a later removeAttribute('title') remains observable.
        element.setAttribute('title', '');
        tooltip.show();
    }

    function close(event) {
        for (const element of tooltips.keys()) {
            if (element.contains(event.target) && !element.contains(event.relatedTarget)) {
                disposeTooltip(element);
            }
        }
    }

    document.addEventListener('mouseover', open);
    document.addEventListener('focusin', open);
    document.addEventListener('mouseout', close);
    document.addEventListener('focusout', close);
    document.addEventListener('click', () => disposeTooltips(document), true);
    document.addEventListener('keydown', event => {
        if (event.key === 'Escape') {
            disposeTooltips(document);
        }
    }, true);
    for (const eventName of ['hide.bs.modal', 'hide.bs.collapse', 'hide.bs.offcanvas']) {
        document.addEventListener(eventName, event => disposeTooltips(event.target));
    }

    // Covers panels hidden without Bootstrap and removals outside HTMX as well.
    const observer = new MutationObserver(() => {
        for (const element of tooltips.keys()) {
            if (!element.isConnected || element.getClientRects().length === 0
                    || getComputedStyle(element).visibility === 'hidden' || element.disabled
                    || element.dataset.uiTooltip === 'false' || element.getAttribute('title') !== ''
                    || document.documentElement.hasAttribute('data-es-high-contrast')) {
                disposeTooltip(element);
            }
        }
    });
    observer.observe(document.documentElement, {
        subtree: true,
        childList: true,
        attributes: true,
        attributeFilter: ['class', 'style', 'hidden', 'disabled', 'title', 'data-ui-tooltip', 'data-es-high-contrast']
    });
}
