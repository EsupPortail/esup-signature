(() => {
    const storageKey = 'es-accessibility-contrast';
    const attribute = 'data-es-high-contrast';
    const switchId = 'es-id-accessibility-contrast-switch';

    function apply(enabled) {
        document.documentElement.toggleAttribute(attribute, enabled);
        const control = document.getElementById(switchId);
        if (control) {
            control.checked = enabled;
        }
        document.querySelectorAll('#es-id-pdf canvas[role="presentation"]').forEach(canvas => {
            if (enabled) {
                canvas.setAttribute('aria-hidden', 'true');
            } else {
                canvas.removeAttribute('aria-hidden');
            }
        });
    }

    // Loaded synchronously in the head so the saved display applies before paint.
    try {
        apply(window.localStorage.getItem(storageKey) === 'true');
    } catch (error) {
        apply(false);
    }

    document.addEventListener('DOMContentLoaded', () => {
        apply(document.documentElement.hasAttribute(attribute));
    });

    document.addEventListener('change', event => {
        if (event.target.id !== switchId) {
            return;
        }
        const enabled = event.target.checked;
        apply(enabled);
        try {
            window.localStorage.setItem(storageKey, String(enabled));
        } catch (error) {
            // The switch remains usable when browser storage is unavailable.
        }
    });

    window.addEventListener('storage', event => {
        if (event.key === storageKey || event.key === null) {
            apply(event.newValue === 'true');
        }
    });
})();
