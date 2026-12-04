let activeGrid;
let destroyGrid;

function initializeCardOrder() {
    const grid = document.getElementById('es-monitoring-grid') || document.getElementById('es-admin-charts-grid');
    if (grid === activeGrid) return;
    destroyGrid?.();
    activeGrid = grid;
    if (grid) {
        destroyGrid = initializeGrid(grid);
    } else {
        destroyGrid = undefined;
    }
}

function initializeGrid(grid) {
    const storageKey = `esup-signature:card-order:${location.pathname}:${grid.id}`;
    const cards = new Map(Array.from(grid.children, card => [card.id, card]));
    try {
        const order = JSON.parse(localStorage.getItem(storageKey));
        if (Array.isArray(order)) {
            const restored = new Set();
            for (const item of order) {
                let id = item;
                if (item && typeof item === 'object') {
                    id = item.id;
                }
                const card = cards.get(id);
                if (card) {
                    if (typeof item.wide === 'boolean') {
                        card.toggleAttribute('data-card-wide', item.wide);
                    }
                    restored.add(card);
                }
            }
            grid.append(...new Set([...restored, ...cards.values()]));
        }
    } catch {
        // The default order remains available when browser storage is unavailable.
    }

    let selected;
    function clearSelection() {
        if (selected) {
            selected.handle.setAttribute('aria-pressed', 'false');
            selected.handle.classList.remove('active');
            selected = undefined;
        }
    }

    function move(card, target) {
        if (!target || card === target) return;
        if (card.compareDocumentPosition(target) & Node.DOCUMENT_POSITION_FOLLOWING) {
            target.after(card);
        } else {
            target.before(card);
        }
        saveLayout();
    }

    function saveLayout() {
        const layout = Array.from(grid.children, card => ({
            id: card.id,
            wide: card.hasAttribute('data-card-wide')
        }));
        try {
            localStorage.setItem(storageKey, JSON.stringify(layout));
        } catch {
            // The cards can still be moved when browser storage is unavailable.
        }
    }

    for (const card of cards.values()) {
        const heading = card.querySelector('h2');
        const handle = document.createElement('button');
        handle.type = 'button';
        handle.className = 'es-card-drag-handle btn btn-outline-secondary btn-sm';
        handle.title = grid.dataset.reorderLabel;
        handle.setAttribute('aria-label', `${heading.textContent.trim()}. ${handle.title}`);
        handle.setAttribute('aria-pressed', 'false');
        handle.setAttribute('aria-keyshortcuts', 'ArrowUp ArrowDown');
        handle.innerHTML = '<i class="fi fi-rr-grip-vertical" aria-hidden="true"></i>';
        const resizeButton = document.createElement('button');
        resizeButton.type = 'button';
        resizeButton.className = 'es-card-resize btn btn-outline-secondary btn-sm d-none d-xl-inline-block';
        function updateResizeButton() {
            if (card.hasAttribute('data-card-wide')) {
                resizeButton.title = grid.dataset.narrowLabel;
                resizeButton.innerHTML = '<i class="fi fi-rr-compress" aria-hidden="true"></i>';
            } else {
                resizeButton.title = grid.dataset.widenLabel;
                resizeButton.innerHTML = '<i class="fi fi-rr-expand" aria-hidden="true"></i>';
            }
            resizeButton.setAttribute('aria-label', `${heading.textContent.trim()}. ${resizeButton.title}`);
        }
        updateResizeButton();
        resizeButton.addEventListener('click', () => {
            card.toggleAttribute('data-card-wide');
            updateResizeButton();
            saveLayout();
        });
        let header;
        const exportButton = card.querySelector('button[id$="-export"]');
        if (exportButton) {
            header = heading.parentElement;
        } else {
            header = document.createElement('div');
            header.id = `${card.id}-header`;
            heading.before(header);
        }
        header.className = 'd-flex align-items-start justify-content-between gap-2 mb-2';
        const controls = document.createElement('div');
        controls.id = `${card.id}-controls`;
        controls.className = 'd-flex flex-shrink-0 gap-2 ms-auto';
        if (exportButton) {
            exportButton.classList.remove('ms-auto');
            controls.append(exportButton);
        }
        controls.append(handle, resizeButton);
        heading.classList.remove('mb-2', 'mb-3');
        heading.classList.add('mb-0');
        header.append(heading, controls);

        handle.addEventListener('click', () => {
            if (selected) {
                move(selected.card, card);
                clearSelection();
            } else {
                selected = {card, handle};
                handle.setAttribute('aria-pressed', 'true');
                handle.classList.add('active');
            }
            handle.focus();
        });
        handle.addEventListener('keydown', event => {
            if (event.key === 'Escape') {
                clearSelection();
            } else if (event.key === 'ArrowUp' || event.key === 'ArrowDown') {
                event.preventDefault();
                clearSelection();
                let target = card.previousElementSibling;
                if (event.key === 'ArrowDown') {
                    target = card.nextElementSibling;
                }
                move(card, target);
                handle.focus();
            }
        });
    }

    let animation = 180;
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
        animation = 0;
    }
    // One-pixel rows let each card occupy only its own height plus the gutter.
    const gutter = parseFloat(getComputedStyle(grid).rowGap);
    const rowSpanProperty = '--es-card-grid-rows';
    const pendingRowSpans = new Map();
    let layoutFrame;

    const resizeObserver = new ResizeObserver(entries => {
        for (const {target, borderBoxSize} of entries) {
            const height = borderBoxSize[0].blockSize;
            pendingRowSpans.set(target, String(Math.max(1, Math.ceil(height + gutter))));
        }
        if (layoutFrame === undefined) {
            layoutFrame = requestAnimationFrame(() => {
                layoutFrame = undefined;
                for (const [card, rowSpan] of pendingRowSpans) {
                    if (card.style.getPropertyValue(rowSpanProperty) !== rowSpan) {
                        card.style.setProperty(rowSpanProperty, rowSpan);
                    }
                }
                pendingRowSpans.clear();
            });
        }
    });
    const initialHeights = Array.from(cards.values(), card => [card, card.offsetHeight]);
    for (const [card, height] of initialHeights) {
        card.style.setProperty(rowSpanProperty, Math.max(1, Math.ceil(height + gutter)));
        resizeObserver.observe(card, {box: 'border-box'});
    }
    grid.classList.add('es-card-grid-staggered');

    const sortable = window.Sortable.create(grid, {
        handle: '.es-card-drag-handle',
        animation,
        ghostClass: 'opacity-50',
        fallbackOnBody: true,
        forceFallback: true,
        fallbackTolerance: 4,
        onStart: clearSelection,
        onUpdate: saveLayout
    });
    return () => {
        resizeObserver.disconnect();
        if (layoutFrame !== undefined) {
            cancelAnimationFrame(layoutFrame);
        }
        sortable.destroy();
    };
}

initializeCardOrder();
document.addEventListener('htmx:after:swap', initializeCardOrder);
