let initialized = false;

export function initMobileNavigation() {
    if (initialized) {
        return;
    }
    initialized = true;

    const menuMedia = window.matchMedia('(max-width: 991.98px)');
    const panelMedia = window.matchMedia('(max-width: 575.98px)');
    const gestures = new Map();
    let backdropGesture = null;

    function createSwipe(element, direction, handler) {
        const touchAction = element.style.touchAction;
        const manager = new Hammer.Manager(element, {
            inputClass: Hammer.TouchInput,
            cssProps: {},
            touchAction: 'pan-y'
        });
        if (direction === Hammer.DIRECTION_VERTICAL) {
            manager.set({touchAction: 'pan-x'});
        }
        manager.add(new Hammer.Swipe({direction, pointers: 1, threshold: 40, velocity: 0.3}));
        manager.on('swipe', event => {
            if (event.srcEvent.cancelable) {
                event.srcEvent.preventDefault();
            }
            handler(event);
        });
        return () => {
            manager.destroy();
            element.style.touchAction = touchAction;
        };
    }

    function refreshPanels() {
        for (const [element, destroyGesture] of gestures) {
            if (!panelMedia.matches || !element.isConnected) {
                destroyGesture();
                gestures.delete(element);
            }
        }
        if (!panelMedia.matches) {
            return;
        }
        for (const [id, direction] of [
            ['es-id-navbar-circuit-toggle', Hammer.DIRECTION_LEFT],
            ['es-id-sign-buttons-mobile-toggle', Hammer.DIRECTION_RIGHT]
        ]) {
            const button = document.getElementById(id);
            if (button == null || gestures.has(button)) {
                continue;
            }
            const destroyGesture = createSwipe(button, Hammer.DIRECTION_HORIZONTAL, event => {
                const target = document.querySelector(button.dataset.bsTarget);
                if (target != null && event.offsetDirection === direction && panelMedia.matches && button.getClientRects().length > 0
                    && document.querySelector('.offcanvas-backdrop, .modal.show') == null) {
                    bootstrap.Offcanvas.getOrCreateInstance(target).show(button);
                }
            });
            gestures.set(button, destroyGesture);
        }
    }

    function clearBackdropGesture() {
        if (backdropGesture != null) {
            backdropGesture();
            backdropGesture = null;
        }
    }

    document.addEventListener('shown.bs.offcanvas', event => {
        if (event.target.id !== 'es-id-navbar-toggle' || !menuMedia.matches) {
            return;
        }
        clearBackdropGesture();
        const menu = event.target;
        const backdrop = menu.parentElement.querySelector(':scope > .offcanvas-backdrop.show');
        if (backdrop != null) {
            backdropGesture = createSwipe(backdrop, Hammer.DIRECTION_VERTICAL, swipe => {
                if (swipe.offsetDirection === Hammer.DIRECTION_UP && menuMedia.matches) {
                    bootstrap.Offcanvas.getOrCreateInstance(menu).hide();
                }
            });
        }
    });
    document.addEventListener('hidden.bs.offcanvas', event => {
        if (event.target.id === 'es-id-navbar-toggle') {
            clearBackdropGesture();
        }
    });
    menuMedia.addEventListener('change', clearBackdropGesture);
    panelMedia.addEventListener('change', refreshPanels);
    document.addEventListener('htmx:afterSwap', refreshPanels);
    refreshPanels();
}
