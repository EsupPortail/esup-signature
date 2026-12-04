let initialized = false;

function refreshEditor(form) {
    const rows = document.getElementById('es-personal-properties-rows');
    document.getElementById('es-personal-properties-empty')?.classList.toggle('d-none', rows?.querySelector('tr') != null);
    form.dispatchEvent(new Event('input', {bubbles: true}));
}

export function initPersonalProperties() {
    if (initialized) return;
    initialized = true;
    document.addEventListener('click', event => {
        const button = event.target.closest('[data-remove-personal-property-row], [data-clear-personal-property-value]');
        if (!button) return;
        const row = button.closest('tr');
        const form = button.closest('form');
        const value = row.querySelector('[data-personal-property-value]');
        if (button.hasAttribute('data-clear-personal-property-value')) {
            value.value = '';
            value.dispatchEvent(new Event('input', {bubbles: true}));
            value.focus();
            return;
        }
        if (value) {
            // An empty submitted value removes the saved custom entry through the existing backend contract.
            const deleted = document.createElement('input');
            deleted.type = 'hidden';
            deleted.name = value.name;
            deleted.value = '';
            document.getElementById('es-personal-properties-deleted').append(deleted);
        }
        row.remove();
        refreshEditor(form);
        document.getElementById('es-personal-property-add').focus();
    });
    document.addEventListener('htmx:after:swap', event => {
        const target = event.detail.ctx?.target;
        if (target?.id !== 'es-personal-properties-rows') return;
        refreshEditor(target.closest('form'));
        target.lastElementChild?.querySelector('[data-new-personal-property-label]')?.focus();
    });
}
