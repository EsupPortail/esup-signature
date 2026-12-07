let initialized = false;

export function initMobileNavigation() {
    if (initialized) {
        return;
    }
    initialized = true;

    const menuMedia = window.matchMedia('(max-width: 991.98px)');
    const panelMedia = window.matchMedia('(max-width: 575.98px)');
    const leftEdgeMargin = 8;
    const rightEdgeMargin = 24;
    const swipeStartWidth = 24;
    const panelIds = ['es-id-navbar-toggle', 'es-id-sidebar', 'es-id-sign-buttons', 'es-id-float-buttons'];
    let gesture = null;

    function restoreStyles(state) {
        state.panel.style.translate = state.translate;
        state.panel.classList.remove('es-mobile-panel-dragging', 'es-mobile-panel-settling');
        if (state.backdrop != null) {
            state.backdrop.style.opacity = state.opacity;
            state.backdrop.classList.remove('es-mobile-panel-dragging', 'es-mobile-panel-settling');
        }
        window.clearTimeout(state.timer);
    }

    function finish(state, open) {
        if (gesture !== state) {
            return;
        }
        // Bootstrap can still be completing its zero-duration opening transition.
        if (state.panel.classList.contains('showing')) {
            state.panel.addEventListener('shown.bs.offcanvas', () => finish(state, open), {once: true});
            return;
        }
        gesture = null;
        if (!open) {
            state.panel.classList.remove('es-mobile-panel-settling');
            state.panel.classList.add('es-mobile-panel-dragging');
            if (state.backdrop != null) {
                state.backdrop.classList.replace('es-mobile-panel-settling', 'es-mobile-panel-dragging');
            }
            state.panel.addEventListener('hidden.bs.offcanvas', () => {
                restoreStyles(state);
                // Bootstrap restores the trigger after click-opened panels; a swipe close leaves it unfocused.
                const activeElement = document.activeElement;
                if (activeElement instanceof HTMLElement && activeElement.dataset.bsTarget === '#' + state.panel.id) {
                    activeElement.blur();
                }
            }, {once: true});
            bootstrap.Offcanvas.getOrCreateInstance(state.panel).hide();
        } else {
            restoreStyles(state);
        }
    }

    function paint(state, offset) {
        let x = 0;
        let y = 0;
        if (state.axis === 'x') {
            x = -state.sign * offset;
        } else {
            y = -offset;
        }
        state.panel.style.translate = `${x}px ${y}px`;
        if (state.backdrop != null) {
            state.backdrop.style.opacity = String(state.backdropOpacity * (1 - offset / state.extent));
        }
    }

    function settle(state, open) {
        if (!state.dragging) {
            gesture = null;
            return;
        }
        state.settling = true;
        state.panel.classList.replace('es-mobile-panel-dragging', 'es-mobile-panel-settling');
        if (state.backdrop != null) {
            state.backdrop.classList.replace('es-mobile-panel-dragging', 'es-mobile-panel-settling');
        }
        let offset = state.extent;
        if (open) {
            offset = 0;
        }
        paint(state, offset);
        state.timer = window.setTimeout(() => finish(state, open), 220);
    }

    function start(event) {
        if (gesture != null || event.touches.length !== 1 || document.querySelector('.modal.show') != null) {
            return;
        }
        const target = event.target;
        const touch = event.touches[0];
        if (touch.clientX < leftEdgeMargin || touch.clientX > window.innerWidth - rightEdgeMargin) {
            return;
        }
        let panel = null;
        let opening = false;
        let trigger = null;
        let axis = 'x';
        let sign = 1;
        for (const id of panelIds) {
            const candidate = document.getElementById(id);
            if (candidate != null && candidate.classList.contains('show')) {
                panel = candidate;
                break;
            }
        }
        if (panel != null) {
            const backdrop = panel.parentElement.querySelector(':scope > .offcanvas-backdrop.show');
            if (!panel.contains(target) && target !== backdrop) {
                return;
            }
            if (panel.id === 'es-id-navbar-toggle') {
                if (!menuMedia.matches) {
                    return;
                }
                axis = 'y';
            } else if (!panelMedia.matches) {
                return;
            }
            if (panel.classList.contains('offcanvas-end')) {
                sign = -1;
            }
        } else {
            if (!panelMedia.matches || document.querySelector('.offcanvas-backdrop') != null) {
                return;
            }
            let buttonId = null;
            if (touch.clientX <= leftEdgeMargin + swipeStartWidth) {
                buttonId = 'es-id-navbar-circuit-toggle';
            } else if (touch.clientX >= window.innerWidth - rightEdgeMargin - swipeStartWidth) {
                buttonId = 'es-id-sign-buttons-mobile-toggle';
                sign = -1;
            }
            let button = document.getElementById(buttonId);
            if (buttonId === 'es-id-navbar-circuit-toggle' && (button == null || button.getClientRects().length === 0)) {
                button = document.getElementById('es-settings-menu-toggle')
                    || document.getElementById('es-id-document-circuit-toggle-ws-tabs-mobile');
            }
            if (buttonId === 'es-id-sign-buttons-mobile-toggle' && (button == null || button.getClientRects().length === 0)) {
                button = document.getElementById('es-settings-actions-toggle');
            }
            if (button == null || (buttonId !== 'es-id-navbar-circuit-toggle' && button.getClientRects().length === 0)) {
                return;
            }
            trigger = button;
            panel = document.querySelector(button.dataset.bsTarget);
            opening = true;
        }
        if (panel == null || target.closest('.konvajs-content, canvas, input, textarea, select, [contenteditable="true"]') != null
            || (!opening && target.closest('#es-id-pdf') != null)) {
            return;
        }
        // Keep scrolling inside an open panel available; its header and backdrop remain draggable.
        if (!opening && panel.contains(target) && target.closest('.offcanvas-header') == null) {
            let scrollable = target;
            while (scrollable != null && scrollable !== panel) {
                const style = window.getComputedStyle(scrollable);
                if (scrollable.scrollHeight > scrollable.clientHeight + 1 && /auto|scroll/.test(style.overflowY)) {
                    return;
                }
                scrollable = scrollable.parentElement;
            }
        }
        gesture = {panel, trigger, opening, axis, sign, x: touch.clientX, y: touch.clientY,
            time: event.timeStamp, distance: 0, dragging: false, settling: false,
            translate: panel.style.translate, backdrop: null};
    }

    function move(event) {
        const state = gesture;
        if (state == null || state.settling) {
            return;
        }
        if (event.touches.length !== 1) {
            settle(state, !state.opening);
            return;
        }
        const touch = event.touches[0];
        let delta = touch.clientX - state.x;
        let perpendicular = touch.clientY - state.y;
        if (state.axis === 'y') {
            delta = touch.clientY - state.y;
            perpendicular = touch.clientX - state.x;
        }
        let distance = -state.sign * delta;
        if (state.opening) {
            distance = state.sign * delta;
        }
        if (!state.dragging) {
            if (Math.max(Math.abs(delta), Math.abs(perpendicular)) < 8) {
                return;
            }
            if (Math.abs(perpendicular) >= Math.abs(delta) || distance <= 0) {
                gesture = null;
                return;
            }
            state.dragging = true;
            state.panel.classList.add('es-mobile-panel-dragging');
            if (state.opening) {
                bootstrap.Offcanvas.getOrCreateInstance(state.panel).show(state.trigger);
            }
            const rect = state.panel.getBoundingClientRect();
            state.extent = rect.width;
            if (state.axis === 'y') {
                state.extent = rect.height;
            }
            if (state.extent <= 0 || !Number.isFinite(state.extent)) {
                finish(state, !state.opening);
                return;
            }
            state.backdrop = state.panel.parentElement.querySelector(':scope > .offcanvas-backdrop.show');
            if (state.backdrop != null) {
                state.opacity = state.backdrop.style.opacity;
                state.backdrop.classList.add('es-mobile-panel-dragging');
                state.backdropOpacity = Number.parseFloat(window.getComputedStyle(state.backdrop).opacity);
            }
        }
        if (event.cancelable) {
            event.preventDefault();
        }
        state.distance = Math.max(0, Math.min(state.extent, distance));
        let offset = state.distance;
        if (state.opening) {
            offset = state.extent - state.distance;
        }
        paint(state, offset);
    }

    function end(event) {
        const state = gesture;
        if (state == null || state.settling) {
            return;
        }
        if (state.dragging && event.cancelable) {
            event.preventDefault();
        }
        const elapsed = Math.max(1, event.timeStamp - state.time);
        const crossedThreshold = event.type !== 'touchcancel' && (state.distance >= state.extent * 0.35
            || (state.distance >= 24 && state.distance / elapsed >= 0.5));
        let open = crossedThreshold;
        if (!state.opening) {
            open = !crossedThreshold;
        }
        settle(state, open);
    }

    function cancel() {
        if (gesture != null) {
            const state = gesture;
            if (state.dragging) {
                finish(state, !state.opening);
            } else {
                gesture = null;
            }
        }
    }

    document.addEventListener('touchstart', start, {capture: true, passive: true});
    document.addEventListener('touchmove', move, {capture: true, passive: false});
    document.addEventListener('touchend', end, {capture: true, passive: false});
    document.addEventListener('touchcancel', end, {capture: true, passive: false});
    document.addEventListener('hide.bs.offcanvas', event => {
        if (gesture != null && gesture.panel === event.target) {
            const state = gesture;
            gesture = null;
            restoreStyles(state);
        }
    });
    document.addEventListener('htmx:beforeSwap', cancel);
    menuMedia.addEventListener('change', cancel);
    panelMedia.addEventListener('change', cancel);
    window.addEventListener('blur', cancel);
}
