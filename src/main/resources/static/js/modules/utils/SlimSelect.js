// Keep shared translations and the existing dropdown presentation consistent.
export function createSlimSelect(config) {
    let select = config.select;
    if (typeof select === 'string') {
        select = document.querySelector(select);
    }
    let label = select.getAttribute('aria-label');
    if (!label && select.hasAttribute('aria-labelledby')) {
        label = select.getAttribute('aria-labelledby').split(/\s+/)
            .map(id => document.getElementById(id)?.textContent.trim()).filter(Boolean).join(' ');
    }
    if (!label && select.labels.length > 0) {
        label = Array.from(select.labels, element => element.textContent.trim()).join(' ');
    }
    if (!label) {
        label = select.dataset.placeholder || globalThis.esupMessage('slimSelect.placeholder');
    }
    let restoreFocusAfterClose = false;
    const slim = new SlimSelect({
        ...config,
        settings: {
            modal: 'off',
            focusSearch: true,
            ariaLabel: label,
            placeholderText: globalThis.esupMessage('slimSelect.placeholder'),
            searchPlaceholder: globalThis.esupMessage('common.search.placeholder'),
            searchText: globalThis.esupMessage('common.search.noResult'),
            searchingText: globalThis.esupMessage('selectUser.searching'),
            resultsText: globalThis.esupMessage('slimSelect.results'),
            removeText: globalThis.esupMessage('common.action.delete'),
            deselectText: globalThis.esupMessage('slimSelect.clear'),
            maxValuesMessage: globalThis.esupMessage('slimSelect.selectedCount'),
            addableText: globalThis.esupMessage('selectUser.addExternal'),
            selectAllText: globalThis.esupMessage('slimSelect.selectAll'),
            unselectAllText: globalThis.esupMessage('slimSelect.unselectAll'),
            ...config.settings
        },
        events: {
            ...config.events,
            beforeClose: context => {
                restoreFocusAfterClose = context.source === 'select' || context.source === 'escape';
                return config.events?.beforeClose?.(context);
            }
        }
    });
    // Configured callbacks are debounced by SlimSelect. Restore focus at modal teardown
    // so a pending callback cannot consume the focus request for a later close.
    const afterClose = slim.events.afterClose;
    slim.events.afterClose = () => {
        const control = slim.render.main.main;
        const activeElement = document.activeElement;
        if (restoreFocusAfterClose && !slim.settings.isOpen && !slim.settings.disabled
            && control.isConnected && (activeElement === document.body
                || slim.render.content.main.contains(activeElement))) {
            control.focus({preventScroll: true});
        }
        restoreFocusAfterClose = false;
        afterClose?.();
    };
    // SlimSelect uses document coordinates even when contentLocation is a positioned overlay.
    const setContentPosition = slim.render.setContentPosition.bind(slim.render);
    slim.render.setContentPosition = () => {
        setContentPosition();
        const content = slim.render.content.main;
        const parent = content.offsetParent;
        if (slim.settings.contentPosition === 'absolute' && parent != null
            && parent !== document.body && parent !== document.documentElement) {
            const bounds = parent.getBoundingClientRect();
            content.style.top = `${parseFloat(content.style.top) - bounds.top - window.scrollY + parent.scrollTop - parent.clientTop}px`;
            content.style.left = `${parseFloat(content.style.left) - bounds.left - window.scrollX + parent.scrollLeft - parent.clientLeft}px`;
        }
    };
    // SlimSelect otherwise appends an English suffix to the list's name.
    slim.render.content.list.setAttribute('aria-label', slim.settings.ariaLabel);
    slim.render.content.main.setAttribute('role', 'region');
    slim.render.content.main.setAttribute('aria-label', slim.settings.ariaLabel);
    const hideDecorativeIcons = () => {
        for (const root of [slim.render.main.main, slim.render.content.main]) {
            root.querySelectorAll('svg.ss-arrow, .ss-deselect svg, .ss-value-delete svg, .ss-addable svg').forEach(svg => {
                svg.setAttribute('aria-hidden', 'true');
                svg.setAttribute('focusable', 'false');
            });
        }
    };
    for (const method of ['renderValues', 'renderOptions']) {
        const render = slim.render[method].bind(slim.render);
        slim.render[method] = (...args) => {
            render(...args);
            hideDecorativeIcons();
        };
    }
    hideDecorativeIcons();
    return slim;
}

export function initOtpMethods(select) {
    if (select.slim) return;
    createSlimSelect({
        select,
        cssClasses: {main: 'flex-grow-1 w-auto mw-100'},
        settings: {
            contentLocation: select.closest('.modal, .offcanvas') ?? select.parentElement,
            showSearch: false,
            closeOnSelect: false
        }
    });
}

// Multiple values still use plain text in v4. Reapply our avatars/badges even
// when a search rebuilds values without changing the selection (no afterChange).
export function decorateSlimSelectValues(slim, decorate) {
    const renderValues = slim.render.renderValues.bind(slim.render);
    slim.render.renderValues = () => {
        renderValues();
        decorate();
    };
    decorate();
}
